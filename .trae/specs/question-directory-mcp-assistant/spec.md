# 题目大全改造 + 题库 AI 助手与 MCP 端点 - 产品需求文档

## Overview
- **Summary**: 改造「题目大全」页（`/questions`）：新增「做题类型」「岗位」两个筛选维度，修复列设置取消勾选后表格变空的问题，重做页面头部布局消除标题与搜索之间的空缺；在页面右侧新增「墨师」AI 助手侧边栏，通过对话为用户推荐适合的题库并以可点击卡片展示；后端新增「题库推荐」Agent 会话类型与题库工具集，并实现一个符合 MCP（JSON-RPC 2.0 over HTTP+SSE）协议的端点，把题库工具（列表/创建/详情）对外开放，同时放开登录用户自建题库的权限。
- **Purpose**: 让用户从「题目大全」就能快速按题型/岗位定位题目，并由 AI 助手引导选择或自建合适的题库开始练习，形成「筛题 → 选库 → 练习」的闭环；MCP 端点使平台题库能力可被外部 MCP 客户端接入。
- **Target Users**: 登录用户（刷题者）；外部 MCP 客户端（AI Agent 开发者，可选接入）。

## Goals
- 题目大全支持「做题类型」「岗位」筛选，筛选结果准确、可与现有「标签」筛选组合。
- 列设置不再能把表格清空，至少保留「标题」列。
- 页面头部布局紧凑美观，标题与搜索区之间无明显空缺。
- 右侧 AI 助手能通过对话推荐题库，结果渲染为可点击的题库卡片，一键进入题库。
- AI 助手能帮登录用户创建题库，并返回可点击入口。
- 后端提供标准 MCP 端点（initialize / tools/list / tools/call），外部客户端可调用题库工具。
- 登录用户可自建题库（当前仅管理员），且只能管理自己的题库。

## Non-Goals
- 不做 Spring Boot 3 迁移 / 不引入官方 MCP Java SDK（与 SB 2.7 javax 不兼容）；MCP 端点手写轻量协议层。
- 不新增「类型」「岗位」数据库字段、不做数据回填；两维度基于现有 `question.tags` 派生映射。
- 不做题库内题目的增删改（AI 只创建空题库壳 + 推荐已有题库）。
- 不做 MCP 的 resources / prompts 能力，只做 tools（list/call）。
- 不改变现有解题 AI / 面试 AI 的会话与行为。

## Background & Context
- 现状代码：
  - 页面：[page.tsx](file:///C:/Users/16078/Desktop/Javastudy/mianshiya-next-master/mianshiya-next-frontend/src/app/questions/page.tsx) → [QuestionTable/index.tsx](file:///C:/Users/16078/Desktop/Javastudy/mianshiya-next-master/mianshiya-next-frontend/src/components/QuestionTable/index.tsx)（antd `ProTable`，仅 `searchText/title/tags` 三列）。
  - 后端查询：[QuestionQueryRequest.java](file:///C:/Users/16078/Desktop/Javastudy/mianshiya-next-master/mianshiya-next-backend/src/main/java/com/leisure/mianshiya/model/dto/question/QuestionQueryRequest.java) 仅支持 `tags`（AND 语义）；[QuestionServiceImpl.getQueryWrapper](file:///C:/Users/16078/Desktop/Javastudy/mianshiya-next-master/mianshiya-next-backend/src/main/java/com/leisure/mianshiya/service/impl/QuestionServiceImpl.java#L128-L171) 对每个 tag 做 `like`，即多 tag 取 AND。
  - 数据：`question` 表 1661 道，唯一分类维度是 `tags`（JSON 数组，存的全是知识点：Java/并发/Spring/数据结构/测试基础/接口测试…），无独立 type/job 字段；`question_bank` 34 个。
  - Agent 基础设施已存在：[Tool.java](file:///C:/Users/16078/Desktop/Javastudy/mianshiya-next-master/mianshiya-next-backend/src/main/java/com/leisure/mianshiya/agent/Tool.java)（工具契约）、[ToolRegistry.java](file:///C:/Users/16078/Desktop/Javastudy/mianshiya-next-master/mianshiya-next-backend/src/main/java/com/leisure/mianshiya/agent/ToolRegistry.java)（自动收集 `@Component` 工具，按 `supportedTypes()` 过滤）、`AgentLoop`（调模型 + 执行工具 + SSE 推 step）、[AgentSessionType.java](file:///C:/Users/16078/Desktop/Javastudy/mianshiya-next-master/mianshiya-next-backend/src/main/java/com/leisure/mianshiya/agent/AgentSessionType.java)（INTERVIEW/SOLVE/PRACTICE/CHAT）。
  - MCP：仅在 [AI_AGENT_DESIGN.md](file:///C:/Users/16078/Desktop/Javastudy/mianshiya-next-master/docs/AI_AGENT_DESIGN.md) §5 有设计，**未实现**。
  - 建库权限：`QuestionBankController.add` 标 `@SaCheckRole(ADMIN)`，仅管理员可建。
  - 前端可复用：`useAgentChat` / `MessageList` / `Composer` / `ToolCallTimeline`。
- 技术栈：JDK 17、Spring Boot 2.7.2（javax 命名空间）。官方 MCP SDK 要求 SB3/jakarta，故 MCP 端点手写。
- 用户已确认的决策（2026-11-28）：①筛选基于标签派生映射；②真正实现 MCP Server 端点；③放开登录用户自建题库；④推荐结果渲染可点击题库卡片。

## Functional Requirements
- **FR-1（做题类型筛选）**: 题目大全搜索区新增「做题类型」下拉（如 算法题 / 八股文 / 场景设计 / 测试题 / 前端题 等），选中后表格只展示该题型的题目。
- **FR-2（岗位筛选）**: 新增「岗位」下拉（如 Java 后端 / 前端 / 算法 / 测试 / C++ / Go / 运维 等），选中后只展示对应岗位相关题目，可与做题类型、标签筛选组合。
- **FR-3（筛选语义）**: 同一维度内多选取 OR（匹配任一标签即命中）；不同维度之间取 AND（同时满足）。「标签」筛选同为 OR（题目命中任一选中标签即算命中，不要求全部符合）。
- **FR-4（列空保护）**: 列设置中「标题」列不可被取消勾选；取消全部非必须列后表格仍展示标题列，不会出现空表。
- **FR-5（布局）**: 页面头部为一个整体卡片（标题 + 副标题 + 统计），搜索区紧贴其下，消除标题与搜索之间的空缺；主体为左表格 + 右 AI 侧边栏的两栏布局。
- **FR-6（AI 侧边栏）**: 页面右侧常驻「墨师 · 题库推荐」对话面板；未登录显示登录引导。
- **FR-7（AI 推荐题库）**: 用户描述需求后，AI 通过工具检索题库并以可点击卡片展示推荐结果，卡片带「进入题库」按钮跳转 `/bank/{id}`。
- **FR-8（AI 自建题库）**: 用户要求建题库时，AI 调用工具为当前登录用户创建题库（标题 + 描述），返回可点击卡片/链接进入新题库。
- **FR-9（BANK 会话类型）**: 后端新增 `BANK` Agent 会话类型，装配专属系统提示词与题库工具集，对话历史归入「面试 AI」Tab 或可辨识的分组。
- **FR-10（MCP 端点）**: 后端暴露 MCP 端点，支持 `initialize`、`tools/list`、`tools/call`（JSON-RPC 2.0 over HTTP+SSE），工具清单与站内 ToolRegistry 共享。
- **FR-11（MCP 工具集）**: 至少暴露 `list_question_banks`（按关键词/标签检索）、`get_question_bank`（详情）、`create_question_bank`（建库）三个工具。
- **FR-12（建库权限）**: 登录用户可调用 `POST /api/questionBank/add` 创建归自己所有的题库；编辑/删除仅本人或管理员可操作。
- **FR-13（工具复用）**: 站内 BANK 会话与 MCP 端点共用同一批 `Tool` Bean，避免两套实现。
- **FR-14（防滥用校验）**: 放开建库后强制执行以下防护——①每人自建题库数量上限（默认 20）超限拒绝；②AI/MCP 建库调用限流（默认每用户每分钟 5 次）超限返回限流错误；③`title` 非空且长度 ≤ 60、`description` 长度 ≤ 1024，非法拒绝；④每次建库/删库写审计日志（userId、操作、时间、对象 id）；⑤tags 白名单与题干/答案内容安全校验函数本期建好，但因本期不做加题（见 Non-Goals）暂不接入调用链，留待下期 `createQuestion` 启用。
- **FR-15（阈值配置化）**: FR-14 的全部阈值（数量上限 20、每分钟频次 5、title ≤ 60、description ≤ 1024）必须以 `@ConfigurationProperties` 配置项默认值提供（可被 Nacos 覆盖），**不得硬编码**；后续调数值只改配置不改代码。
- **FR-16（单一映射源）**: 「做题类型/岗位」映射表是唯一事实源，统一定义在后端配置中（`question.filter.types` / `question.filter.jobs`，每项含 key/label/tags）；前端通过 `GET /api/question/filters` 拉取选项渲染下拉，提交时只传 `typeKey`/`jobKey`，由后端解析为 tags。FR-14⑤ 的 tags 白名单从该配置派生（全部 option 的 tags 并集），**不单独维护第二份列表**。

## Non-Functional Requirements
- **NFR-1**: 筛选响应速度与现有列表查询同量级（单次查询 < 1s，基于现有索引）。
- **NFR-2**: AI 对话首字延迟沿用现有真流式能力（不劣于现有解题 AI）。
- **NFR-3**: MCP 端点工具调用带登录用户上下文，建库等有副作用操作必须校验归属；未登录调用有副作用工具返回鉴权错误。
- **NFR-4**: 不引入与 SB 2.7 冲突的依赖；后端可编译、现有单测不回归。
- **NFR-5**: 前端 `tsc --noEmit` 与 `next lint` 通过。
- **NFR-6（MCP 鉴权）**: MCP 端点必须同时支持两种鉴权——站内走 Sa-Token 登录态（cookie / `satoken` 头）；外部客户端（WorkBuddy / Claude Desktop 等无站内 cookie 的 Agent）走静态 API Key 白名单（`Authorization: Bearer <key>`），白名单从配置 `mcp.api-keys` 读取。未命中任一鉴权的请求返回 JSON-RPC 鉴权错误，不执行工具。
- **NFR-7（限流与审计可观测）**: 建库限流与审计日志必须落库/落文件，可通过日志或 DB 查询验证超限被拒、操作有记录。

## Constraints
- **Technical**: Spring Boot 2.7.2 / JDK 17 / javax；MCP 手写 JSON-RPC over HTTP+SSE，不升 SB3。
- **Business**: 建库权限放开给登录用户，但必须归属本人；AI 推荐基于现有题库数据，不编造不存在的题库。
- **Dependencies**: 复用现有 `Tool`/`ToolRegistry`/`AgentLoop`/SSE 基建；复用前端 `useAgentChat` 等组件。

## Assumptions
- 「做题类型」「岗位」到 `tags` 的映射由 Agent 先基于当前 DB 真实 tag 分布生成草案并打印输出，**经用户确认选项清单后**写入后端配置（`question.filter.*`）；前端通过 `/api/question/filters` 读取，不在前端再维护一份；未来 tag 变化时只改配置。
- MCP 端点鉴权同时支持站内 Sa-Token 登录态与外部静态 API Key 白名单（Bearer 头）；外部客户端用 Bearer API Key，不依赖站内 cookie。
- 题库卡片的「开始练习」跳转到题库详情页 `/bank/{id}`（该页已存在）。
- 本期 AI/MCP 只创建空题库壳、不往题库灌题；批量加题（`createQuestion`）推到下一期。

## Acceptance Criteria

### AC-1: 做题类型筛选生效
- **Type**: `rule`
- **Given**: 用户在题目大全页
- **When**: 选择「做题类型 = 算法题」并查询
- **Then**: 列表只包含标签命中算法类标签集合（数据结构/B+树/集合/Map/List 等）的题目，且数量 > 0
- **Pass Condition**: 浏览器中选择后查询，URL/请求体包含算法标签集合，结果非空且首条题目标签命中集合
- **Evidence**: 浏览器截图 + 网络请求体

### AC-2: 岗位筛选与组合
- **Type**: `rule`
- **Given**: 用户在题目大全页
- **When**: 选择「岗位 = 测试」并查询，再叠加「做题类型 = 测试题」
- **Then**: 结果为测试岗位相关题目；叠加后取两维度交集（AND）
- **Pass Condition**: 单维结果非空；两维叠加结果是两个结果集的交集
- **Evidence**: 浏览器操作 + 结果比对

### AC-3: 列空保护
- **Type**: `rule`
- **Given**: 用户在题目大全页打开列设置
- **When**: 尝试取消「标题」列
- **Then**: 「标题」列不可取消（禁用态），表格始终至少显示标题列
- **Pass Condition**: 标题列在列设置中为禁用勾选，取消其他列后表格仍有标题列
- **Evidence**: 浏览器截图

### AC-4: 页面布局无空缺
- **Type**: `rubric`
- **Dimension**: 题目大全页头部与主体的视觉紧凑度与协调度
- **Scale**: 1-5
- **Anchors**: 1 = 标题与搜索之间仍有明显空缺/割裂；3 = 头部成一体但主体两栏对齐一般；5 = 头部卡片紧凑完整、左表格右 AI 栏对齐协调、无突兀空缺
- **Pass Threshold**: >= 4
- **Evidence**: 浏览器整页截图

### AC-5: AI 侧边栏推荐并渲染卡片
- **Type**: `rule`
- **Given**: 登录用户在题目大全页
- **When**: 在右侧 AI 面板发送「我想刷 Java 后端的题，推荐几个题库」
- **Then**: AI 流式回复，并展示至少一张可点击题库卡片，卡片「进入题库」可跳转 `/bank/{id}`
- **Pass Condition**: 对话中出现题库卡片组件，点击跳转到对应题库页
- **Evidence**: 浏览器截图 + 跳转后 URL

### AC-6: AI 自建题库
- **Type**: `rule`
- **Given**: 登录用户在题目大全页 AI 面板
- **When**: 发送「帮我建一个叫『我的错题本』的题库」
- **Then**: AI 调用建库工具，返回成功并展示该题库卡片；DB `question_bank` 新增一条 userId=当前用户的记录
- **Pass Condition**: DB 查询到新题库且归属当前用户，前端可点击进入
- **Evidence**: DB 查询结果 + 浏览器截图

### AC-7: BANK 会话类型与工具集
- **Type**: `rule`
- **Given**: 后端启动
- **When**: 检查 AgentSessionType 枚举与 BANK 会话创建
- **Then**: 存在 BANK 类型；`POST /api/agent/session {type:BANK}` 可创建；该会话可用工具含 list_question_banks / create_question_bank
- **Pass Condition**: 接口返回 session id；ToolRegistry 对 BANK 列出上述工具
- **Evidence**: curl/脚本调用结果 + 工具清单

### AC-8: MCP 端点可用
- **Type**: `rule`
- **Given**: 后端启动
- **When**: 外部客户端按 MCP 协议依次调用 initialize → tools/list → tools/call(list_question_banks)
- **Then**: 收到合法 JSON-RPC 响应；tools/list 返回含 list_question_banks/get_question_bank/create_question_bank 的清单；tools/call 返回题库数据
- **Pass Condition**: 三步均返回符合预期的 JSON-RPC 结构
- **Evidence**: 脚本（Node/curl）调用输出

### AC-9: 建库权限放开
- **Type**: `rule`
- **Given**: 普通登录用户（非管理员）
- **When**: 调用 `POST /api/questionBank/add`
- **Then**: 成功创建，返回题库 id；该用户可编辑/删除自己的题库，不能操作他人题库
- **Pass Condition**: 普通用户建库成功；越权操作他人题库返回 403/无权限
- **Evidence**: 脚本调用结果

### AC-10: 建库防滥用校验生效
- **Type**: `rule`
- **Given**: 普通登录用户
- **When**: 同一用户连续建库超过 20 个，或 1 分钟内建库超过 5 次，或 title 为空
- **Then**: 超限/超频次/非法字段请求被拒绝并返回明确错误；每次成功建库在审计日志中有记录（userId/操作/时间/对象 id）
- **Pass Condition**: 超限返回错误且不新增 DB 记录；title 为空被拒；审计日志可查到成功建库记录
- **Evidence**: 脚本调用结果 + 审计日志/DB 查询

### AC-11: MCP 外部客户端 Bearer 鉴权
- **Type**: `rule`
- **Given**: 配置了 `mcp.api-keys` 白名单，外部客户端无站内 cookie
- **When**: 客户端带 `Authorization: Bearer <有效key>` 调用 MCP 端点 initialize → tools/list → tools/call；以及用无效/缺失 key 调用
- **Then**: 有效 key 全链路成功；无效/缺失 key 返回 JSON-RPC 鉴权错误且不执行工具
- **Pass Condition**: 有效 Bearer 调用三步均成功；无效 key 被拒
- **Evidence**: Node 脚本（带/不带 Bearer）输出

## Open Questions（已关闭）
- [x] ~~MCP 端点是否需要对完全外部客户端签发独立 API Key？~~ **已解决**：本期即加静态 API Key 白名单（`mcp.api-keys` 配置，Bearer 头），同时兼容站内 Sa-Token。见 NFR-6。
- [x] ~~映射表是否需要用户确认？~~ **已解决**：Agent 先打印映射草案，经用户确认选项清单后再落盘。见 Assumptions。
- [x] ~~AI 工具集是否含批量加题？~~ **已解决**：本期只建空壳，加题推下期；tags 白名单/内容安全校验本期建好常量与函数但不接入调用链。见 FR-14 与 Non-Goals。
