# 真实模型全链路验证 — qwen-flash（阿里云百炼）

> 时间：2026-11-25 20:36 ｜ provider=gemini 兼容模式复用，base-url 指向百炼 compatible-mode
> 模型：qwen-flash ｜ AI_PROMPT_VERSION 升至 v2（隔离旧 mock 缓存）

## 1. 登录：code=0

## 2. 题目 AI 讲解（真实模型，非模板）
- 接口：`GET /api/question/ai/explain?questionId=52`
- provider=gemini, modelCode=qwen-flash
- content 长度：771 字
- 真实输出前 400 字：
```markdown
### 一句话结论  
JWT 适合无状态、高可扩展的分布式系统，但需结合 Refresh Token 和严格的安全策略应对签发后无法失效与客户端存储风险。

### 要点展开  
1. **适用场景**：微服务架构中跨域认证（如前后端分离、多子系统），尤其当服务节点频繁扩缩容时，JWT 的无状态特性显著优于依赖共享存储的 Session。  
2. **容易踩的坑**：若将敏感信息（如用户角色、权限）直接放入 JWT payload，即使签名防篡改，也存在“信息泄露”风险——攻击者可通过 Base64 反解查看内容，应避免存放机密数据。  
3. **刷新机制设计**：使用 Refresh Token 时，必须确保其为一次性或短生命周期，并在服务器端维护黑名单或有效令牌列表，否则可能被重放攻击（Replay Attack）。  
4. **存储安全**：禁止将 JWT 存入 `local
```

## 3. Agent 陪练会话：sessionId=bb20c69b54ae4eaf874757885378b5eb

## 4. SSE 流式对话（真实模型）
- HTTP/耗时：200 1.648084
- 事件统计：{"meta": 1, "step": 1, "delta": 14, "done": 1}
- 工具步骤：{"content": "一句话结论：Session 和 JWT 都是实现用户登录态的方案，但机制和适用场景不同。\n\n引导与要点：\n- 先思考“登录态”是
- 真实模型回答（前 500 字）：
```markdown
一句话结论：Session 和 JWT 都是实现用户登录态的方案，但机制和适用场景不同。

引导与要点：
- 先思考“登录态”是什么？它需要解决的核心问题是什么？（例如：如何让服务器记住用户已登录？）
- Session 的工作流程是怎样的？它的状态存储在哪里？依赖什么机制维持？
- JWT 是什么？它如何做到“无状态”？它的数据结构包含哪些部分？
- 两者在安全性、扩展性、性能、跨域支持等方面各有什么优势和劣势？
- 可以从“服务器是否需要保存状态”这个角度切入对比。

下一步提示：  
你可以先尝试用自己的话描述一下“什么是 Session”，它是怎么工作的？比如：用户登录后，服务器做了什么？浏览器又保存了什么？下一次请求时发生了什么？
```

## 5. 结算：{"sessionId": "bb20c69b54ae4eaf874757885378b5eb", "review": "本次陪练共 1 轮对话，提示级别 L1，累计消耗 832 tokens。"}
## 6. 配额（真实 token 计量）：{"dailyTurns": 200, "usedTurns": "5", "remainingTurns": "195", "dailyTokens": "200000", "usedTokens": "2504", "remainingTokens": "197496"}

## 7. 落库核对的 provider 字段
- 新会话 provider/modelCode 见第 4 节 SSE meta；此轮全部为真实模型调用
