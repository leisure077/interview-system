package com.leisure.mianshiya.mcp;

import cn.dev33.satoken.stp.StpUtil;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.leisure.mianshiya.agent.AgentSessionType;
import com.leisure.mianshiya.agent.Tool;
import com.leisure.mianshiya.agent.ToolContext;
import com.leisure.mianshiya.agent.ToolRegistry;
import com.leisure.mianshiya.agent.ToolResult;
import com.leisure.mianshiya.ai.ToolDef;
import com.leisure.mianshiya.common.ErrorCode;
import com.leisure.mianshiya.exception.ThrowUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MCP 端点（JSON-RPC 2.0 over HTTP + SSE，手写实现，不依赖要求 SB3 的官方 SDK）。
 * <p>
 * 传输沿用 MCP 的 HTTP+SSE 方式：
 * <ul>
 *   <li>{@code GET /mcp/sse}：建立事件流，先下发 {@code endpoint} 事件告知 POST 地址；</li>
 *   <li>{@code POST /mcp/message?sessionId=xxx}：收请求，处理后通过对应 SSE 回写 JSON-RPC 响应。</li>
 * </ul>
 * 鉴权双轨：站内 Sa-Token 登录态（cookie / mianshiya 头）或
 * {@code Authorization: Bearer <key>}（白名单见 {@link McpProperties}）。
 * 只暴露 BANK 会话可见的工具（题库列表 / 详情 / 建库），复用 ToolRegistry，不另写一套实现。
 */
@RestController
@RequestMapping("/mcp")
@Slf4j
public class McpController {

    private static final String PROTOCOL_VERSION = "2024-11-05";

    private static final String SERVER_NAME = "mianshiya-mcp";

    private static final String SERVER_VERSION = "1.0.0";

    private static final String SSE_ENDPOINT = "/api/mcp/message?sessionId=";

    /**
     * SSE 会话：sessionId → 事件流 + 鉴权后的用户。
     * userId 在 SSE 建连时确定，POST 时以本次请求的鉴权为准，缺省回落到建连用户。
     */
    private final Map<String, McpSession> sessions = new ConcurrentHashMap<>();

    @Resource
    private ToolRegistry toolRegistry;

    @Resource
    private McpProperties mcpProperties;

    @GetMapping(value = "/sse", produces = "text/event-stream;charset=UTF-8")
    public SseEmitter sse(HttpServletRequest request) {
        Long userId = resolveUserId(request);
        ThrowUtils.throwIf(userId == null, ErrorCode.NOT_LOGIN_ERROR, "MCP 需要站内登录态或有效 API Key");
        String sessionId = UUID.randomUUID().toString().replace("-", "");
        SseEmitter emitter = new SseEmitter(0L);
        McpSession session = new McpSession(emitter);
        sessions.put(sessionId, session);
        emitter.onCompletion(() -> sessions.remove(sessionId));
        emitter.onTimeout(() -> {
            sessions.remove(sessionId);
            emitter.complete();
        });
        emitter.onError(e -> sessions.remove(sessionId));
        sendEvent(session, "endpoint", SSE_ENDPOINT + sessionId);
        return emitter;
    }

    @PostMapping("/message")
    public ResponseEntity<Map<String, Object>> message(@RequestParam("sessionId") String sessionId,
                                                       @RequestBody(required = false) String body,
                                                       HttpServletRequest request) {
        McpSession session = sessions.get(sessionId);
        if (session == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(errorResponse(null, -32000, "MCP 会话不存在或已断开"));
        }
        JSONObject rpc;
        try {
            rpc = JSON.parseObject(body);
        } catch (Exception e) {
            rpc = null;
        }
        if (rpc == null || StringUtils.isBlank(rpc.getString("method"))) {
            return accepted(session, errorResponse(null, -32600, "Invalid Request"));
        }
        Object id = rpc.get("id");
        Long userId = resolveUserId(request);
        if (userId == null) {
            // 鉴权失败：不执行工具，但仍通过 SSE 回一个标准 JSON-RPC 错误
            return accepted(session, errorResponse(id, -32001, "Unauthorized：需要站内登录态或 Bearer API Key"));
        }
        String method = rpc.getString("method");
        JSONObject params = rpc.getJSONObject("params");

        // 通知类消息没有 id，不需要回响应
        if ("notifications/initialized".equals(method) || "notifications/cancelled".equals(method)) {
            return ResponseEntity.accepted().build();
        }
        try {
            Object result;
            switch (method) {
                case "initialize":
                    result = initializeResult();
                    break;
                case "ping":
                    result = Collections.emptyMap();
                    break;
                case "tools/list":
                    result = toolsListResult();
                    break;
                case "tools/call":
                    result = toolsCallResult(sessionId, userId, params);
                    break;
                default:
                    return accepted(session, errorResponse(id, -32601, "Method not found: " + method));
            }
            return accepted(session, successResponse(id, result));
        } catch (Exception e) {
            log.warn("MCP 请求处理失败：method={}，{}", method, e.getMessage());
            return accepted(session, errorResponse(id, -32603, "Internal error: " + e.getMessage()));
        }
    }

    private Map<String, Object> initializeResult() {
        Map<String, Object> capabilities = new LinkedHashMap<>();
        capabilities.put("tools", Collections.emptyMap());
        Map<String, Object> serverInfo = new LinkedHashMap<>();
        serverInfo.put("name", SERVER_NAME);
        serverInfo.put("version", SERVER_VERSION);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("protocolVersion", PROTOCOL_VERSION);
        result.put("capabilities", capabilities);
        result.put("serverInfo", serverInfo);
        return result;
    }

    private Map<String, Object> toolsListResult() {
        List<Map<String, Object>> tools = new ArrayList<>();
        for (ToolDef def : toolRegistry.listToolDefs(AgentSessionType.BANK)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", def.getName());
            item.put("description", def.getDescription());
            item.put("inputSchema", JSON.parseObject(def.getInputSchema()));
            tools.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tools", tools);
        return result;
    }

    private Map<String, Object> toolsCallResult(String sessionId, Long userId, JSONObject params) {
        String name = params == null ? null : params.getString("name");
        JSONObject arguments = params == null ? null : params.getJSONObject("arguments");
        Tool tool = name == null ? null : toolRegistry.get(name);
        if (tool == null || !tool.supportedTypes().contains(AgentSessionType.BANK)) {
            throw new IllegalArgumentException("未知工具：" + name);
        }
        Map<String, Object> args = new LinkedHashMap<>();
        if (arguments != null) {
            args.putAll(arguments);
        }
        ToolResult toolResult = tool.execute(new ToolContext(sessionId, userId,
                arguments == null ? "{}" : arguments.toJSONString(), args, null));
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("type", "text");
        content.put("text", toolResult.isSuccess() ? toolResult.getOutput() : toolResult.getError());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", Collections.singletonList(content));
        result.put("isError", !toolResult.isSuccess());
        return result;
    }

    /**
     * 鉴权：先认站内 Sa-Token 登录态（cookie 或请求头），再认 Bearer API Key 白名单
     */
    private Long resolveUserId(HttpServletRequest request) {
        try {
            if (StpUtil.isLogin()) {
                return StpUtil.getLoginIdAsLong();
            }
        } catch (Exception ignore) {
            // 无 token / token 非法：继续尝试 API Key
        }
        String authorization = request.getHeader("Authorization");
        if (StringUtils.startsWithIgnoreCase(authorization, "Bearer ")) {
            String key = authorization.substring(7).trim();
            if (mcpProperties.isApiKeyAllowed(key)) {
                return mcpProperties.getApiKeyDefaultUserId();
            }
        }
        return null;
    }

    private ResponseEntity<Map<String, Object>> accepted(McpSession session, Map<String, Object> response) {
        sendEvent(session, "message", JSON.toJSONString(response));
        return ResponseEntity.accepted().build();
    }

    private static Map<String, Object> successResponse(Object id, Object result) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        response.put("result", result);
        return response;
    }

    private static Map<String, Object> errorResponse(Object id, int code, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        response.put("error", error);
        return response;
    }

    private static void sendEvent(McpSession session, String event, String data) {
        try {
            session.emitter.send(SseEmitter.event().name(event).data(data));
        } catch (IOException | IllegalStateException e) {
            log.info("MCP SSE 推送失败：{}", e.getMessage());
        }
    }

    /**
     * 一条 SSE 连接：sessionId 在 Map 里，实体只持有事件流
     */
    private static final class McpSession {

        private final SseEmitter emitter;

        private McpSession(SseEmitter emitter) {
            this.emitter = emitter;
        }
    }
}
