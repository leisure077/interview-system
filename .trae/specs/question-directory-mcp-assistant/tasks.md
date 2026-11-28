# 题目大全改造 + 题库 AI 助手与 MCP 端点 - 实施计划

> 依赖顺序：先做不依赖他人的后端能力（筛选/MCP/工具/权限），再做前端页面与 AI 侧边栏，最后联调验证。前端可在后端接口就绪后并行开发，但需以后端契约为准。

## Task 1: 后端配置化「做题类型/岗位」映射 + 查询筛选 + 选项接口
- **Status**: `completed`
- **Completion Evidence**:
  - `GET /api/question/filters` 返回 15 个 types + 9 个 jobs（含 deprecated 的 other），不含 tags 字段（TR-1.1）。
  - `/api/question/search/page/vo`：无筛选 1654；`typeKey=algorithm` 222；`typeKey=java&jobKey=algorithm` 9（交集）；`typeKey=nope` 1654（不生效）（TR-1.2）。
  - 多选（2026-11-28）：新增 `typeKeys` / `jobKeys`，同维度并集、跨维度 AND；实测 `typeKeys=["algorithm"]` 222，`typeKeys=["algorithm","java"]` 454（并集），`typeKeys=["algorithm"]&jobKeys=["algorithm"]` 198（交集）。
  - `QuestionFilterService.getAllowedTags()` 从同一配置派生并集（TR-1.4）；映射全部在 `application.yml` 的 `question.filter.*`，改配置即改行为（TR-1.3）。
  - 后端 `mvnw compile` 通过。
- **Priority**: high
- **Depends On**: None
- **Description**:
  - 新建 `QuestionFilterProperties`（`@ConfigurationProperties(prefix = "question.filter")`）：`List<FilterOption> types`、`List<FilterOption> jobs`，`FilterOption { String key; String label; List<String> tags; }`。默认值写在 `application.yml` 的 `question.filter.*`（可被 Nacos 覆盖），**不硬编码在 Java 中**。
  - 提供 `QuestionFilterService`：`List<FilterOption> getTypes()/getJobs()`、`resolveTypeTags(typeKey)`、`resolveJobTags(jobKey)`（key 不存在返回空）、`getAllowedTags()`（所有 option 的 tags 并集，供 FR-14⑤ 白名单派生使用，单一映射源）。
  - `QuestionQueryRequest` 新增 `typeKey: String` 与 `jobKey: String`（前端只传 key，不传裸 tags）。
  - `QuestionServiceImpl.getQueryWrapper`：`getQueryWrapper` 内部通过 `QuestionFilterService` 把 `typeKey`/`jobKey` 解析为 tag 列表；每个 tag 组用嵌套 OR（`tags like "\"tag\""` 任一命中）；type 组与 job 组之间 AND；与现有 `tags`（AND）、`searchText` 共存。
  - 新增 `GET /api/question/filters`（`QuestionController`）返回 `{ types:[{key,label}], jobs:[{key,label}] }`（只暴露 key/label，tags 留在服务端）。
  - 前端 `typings.d.ts` 的 `QuestionQueryRequest` 补 `typeKey`/`jobKey`，并新增 filters 返回类型。
- **Acceptance Criteria Addressed**: AC-1, AC-2, FR-16
- **Test Requirements**:
  - `rule` TR-1.1: `GET /api/question/filters` 返回非空 types/jobs，key/label 命名与确认版映射一致；响应不含 tags 字段。证据：curl 输出。
  - `rule` TR-1.2: 传 `typeKey=<算法题>` 返回题目 `tags` 均命中该 option 的 tags 并集之一（OR）；传 `typeKey`+`jobKey` 时结果为两组命中集合的交集（AND）。证据：脚本调用 `/api/question/search/page/vo`。
  - `rule` TR-1.3: 修改 `application.yml` 中某 option 的 tags 后重启，筛选结果随之变化（证明来自配置而非硬编码）。证据：改配置前后对比。
  - `rule` TR-1.4: `QuestionFilterService.getAllowedTags()` 返回的集合 = 配置中所有 option tags 的并集。证据：单测。
- **Notes**: 不动 DB 表结构；映射草案仍需先经用户确认后再写入 yml（见 Task 3 确认门，实际落盘位置在 Task 1 的 yml）。

## Task 2: 后端修复 ProTable 列空 + 新增「标题」列不可隐藏（前端侧）
- **Status**: `blocked`
- **Blocked By**: 浏览器会话不可用（所有 browser 工具返回「Browser operation belongs to an inactive execution round」），无法截图走查列设置交互。
- **Unblock Condition**: 浏览器会话恢复后，按 TR-2.1/2.2 打开列设置实测。
- **Notes**: 代码已实现——标题列 `disable: true`（不再出现在列设置，无法取消），`columnsState` 持久化默认显示 title/tags；`tsc --noEmit`、`next lint` 通过。
- **Priority**: high
- **Depends On**: None
- **Description**:
  - 在 `QuestionTable` 的列配置中，给「标题」列设置不可隐藏（`disable: true`，对应 columnSetting 禁用取消）。
  - 配置 `columnsState` 的 `defaultValue` 与 `persistenceKey`，确保重置与刷新后默认展示「标题」「标签」，且标题列无法被取消。
- **Acceptance Criteria Addressed**: AC-3
- **Test Requirements**:
  - `rule` TR-2.1: 打开列设置，「标题」勾选框为禁用态不可取消；取消「标签」后表格仍展示标题列且有数据。证据：浏览器截图。
  - `rule` TR-2.2: 点击列设置「重置」后恢复默认展示。证据：浏览器操作。
- **Notes**: 纯前端，后端无改动。

## Task 3: 前端「做题类型/岗位」下拉（消费后端 filters 接口）+ 映射草案确认
- **Status**: `blocked`
- **Blocked By**: 浏览器会话不可用，无法截图验证下拉选项与请求体（TR-3.1~3.3）。
- **Unblock Condition**: 浏览器会话恢复后走查页面下拉与网络请求。
- **Notes**: TR-3.0 已满足——映射草案已输出并经用户确认「先检查 tag 分布、保留兼容映射」，随后按确认结果落盘到 `application.yml`，覆盖率 1643/1654（99.3%），剩余 11 题由 `other`（deprecated）承接。前端已改为从 `/api/question/filters` 读取选项、提交 `typeKey`/`jobKey`。
- **Priority**: high
- **Depends On**: Task 1（filters 接口就绪）
- **Description**:
  - **映射草案确认门（必须先做、未确认不落盘）**：基于 DB 真实 tag 分布生成 `types` / `jobs` 映射草案（key/label/tags），打印成可读清单输出到对话，请用户确认选项清单与归类；**获得确认前不得写入 `application.yml`**。确认后由 Task 1 的配置承载（单一映射源），前端不再维护第二份列表。
  - 新建 `src/libs/questionFilters.ts`：`getQuestionFiltersUsingGet()`（调 `/api/question/filters`）。
  - 在 `QuestionTable` 的 `columns` 中新增两个 ProTable 搜索列「做题类型」「岗位」（`valueType: 'select'`，选项来自 filters 接口，`hideInTable: true`）；提交时把选中值作为 `typeKey`/`jobKey` 传给后端。
  - 保留原「标签」筛选（`tags` 字段不变）。
- **Acceptance Criteria Addressed**: AC-1, AC-2, FR-16
- **Test Requirements**:
  - `rule` TR-3.0: 映射草案已打印并经用户确认（有确认记录），`application.yml` 内容与确认版本一致。证据：对话记录 + yml 内容。
  - `rule` TR-3.1: 页面搜索区出现「做题类型」「岗位」两个下拉，选项与 filters 接口一致且非空。证据：浏览器截图。
  - `rule` TR-3.2: 选择「算法题」查询，请求体含 `typeKey` 且结果非空。证据：网络请求面板。
  - `rule` TR-3.3: 同时选题型+岗位，请求体同时含 `typeKey` 与 `jobKey`。证据：网络请求面板。
- **Notes**: 前端不硬编码映射；选项 100% 来自后端配置，避免两处不一致。
  - 体验修正（2026-11-28）：关闭 ProTable 内建搜索表单（`search={false}`），改为自定义检索区——搜索/做题类型/岗位/标签 四个输入 2×2 两排，标签与「重置 / 查询」同排紧凑排列，去掉「展开 / 收起」；提交走 `queryRef` + `reload(true)`，列设置（含标题列 disable）仍由 ProTable toolbar 提供。`tsc --noEmit`、`next lint` 通过，SSR 输出含 `question-filter-grid`。
  - 体验修正 2（2026-11-28）：表格改为组件内直接调接口（`loadData` + `dataSource` + 分页 onChange），不再依赖 ProTable 的 `request`；做题类型/岗位/标签选中即筛选，搜索框回车或「查询」提交；`columnsState.persistenceKey` 升到 `questions-table-columns-v2`，清掉历史「隐藏标题列」的本地偏好；工具栏三个图标用绝对定位并入表头右侧（不再单独占一行）。
  - 体验修正 3（2026-11-28）：「做题类型」改名「题型」；题型/岗位改多选气泡（后端新增 `typeKeys`/`jobKeys`，同维度并集、跨维度 AND）；新增 `GET /api/question/tags`（全部标签去重按频率降序，实测 2420 个），标签下拉可选可搜索可手输，不再显示「暂无数据」。
  - 体验修正 4（2026-11-28）：标签筛选改为气泡多选面板（`virtual={false}` + 换行），为避免 2400+ 选项一次性渲染，气泡候选取频率前 300 个；输入时按已加载候选过滤，候选外标签仍可直接输入回车创建。
  - 体验修正 5（2026-11-28）：标签筛选语义由 AND 改为 OR（命中任一选中标签即算命中）；DB 与 ES 两条查询路径同步改为并集，实测 `tags=["Java"]` 97 条、`tags=["Java","并发"]` 178 条（并集）。

## Task 4: 后端放开登录用户自建题库权限 + 归属校验 + 配置化防滥用
- **Status**: `completed`
- **Completion Evidence**:
  - 普通用户 user3 连续建库成功 5 次（TR-4.1）；第 6 次返回 50001「操作过于频繁」限流（TR-4.4）。
  - user1 已有 21 个题库，建库被 50001「题库数量已达上限」拒绝（TR-4.4）。
  - 空标题返回 40000（TR-4.4）；user3 删除 user1 的题库返回 40101 无权限（TR-4.2）。
  - `logs/bank-audit.log` 记录 CREATE/DELETE 的 userId/bankId/时间（TR-4.5）。
  - 阈值只在 `QuestionBankGuardProperties` 初始值与 `application.yml`（`question.bank.guard.*`），Guard 业务代码无硬编码数字（TR-4.6）。
  - 管理员能力未改动（`update` 仍 `@SaCheckRole(ADMIN)`）。
- **Priority**: high
- **Depends On**: None
- **Description**:
  - `QuestionBankController.add`：把 `@SaCheckRole(ADMIN)` 改为 `@SaCheckLogin`，创建时 `userId` 取当前登录用户。
  - `edit`/`delete`/`update`：增加归属校验——题库创建者本人或管理员可操作，否则抛无权限异常。
  - 确认 `listMyQuestionBankVoByPage`（我的题库）可用，供 AI 建库后回查。
  - **防滥用校验（FR-14 + FR-15 配置化）**：新建 `QuestionBankGuardProperties`（`@ConfigurationProperties(prefix = "question.bank.guard")`），默认值写在 `application.yml`：`max-per-user: 20`、`create-per-minute: 5`、`title-max-length: 60`、`description-max-length: 1024`，**Java 中不硬编码**。在 `QuestionBankService.add` 中执行——①`count(userId) >= max-per-user` 拒绝；②每分钟建库次数超 `create-per-minute` 拒绝（内存滑动窗口或 Redis 计数器）；③`title` 非空且 ≤ title-max-length、`description` ≤ description-max-length，非法抛参数异常；④审计日志：每次建库/删库写 `logs/bank-audit.log`（userId/operation/time/bankId），DB 表留作下期。
- **Acceptance Criteria Addressed**: AC-6（建库前置）, AC-9, AC-10, FR-15
- **Test Requirements**:
  - `rule` TR-4.1: 普通登录用户调用 add 成功返回 id；DB 新记录 userId = 该用户。证据：脚本 + DB 查询。
  - `rule` TR-4.2: 普通用户删除他人题库失败（无权限）。证据：脚本返回错误码。
  - `rule` TR-4.3: 管理员仍可建库/删任意库（不回归）。证据：脚本。
  - `rule` TR-4.4: 同一用户建库到第 21 个被拒且不新增记录；1 分钟内第 6 次建库被限流拒绝；title 为空被拒。证据：脚本调用结果。
  - `rule` TR-4.5: 成功建库后 `logs/bank-audit.log` 出现含 userId/bankId 的审计记录。证据：日志文件内容。
  - `rule` TR-4.6: grep 确认阈值只出现在 `QuestionBankGuardProperties` 的配置项初始值与 `application.yml` 中，业务逻辑（Guard 校验代码）无硬编码数字；改 yml 数值后行为随之变化。证据：grep 结果 + 改配置前后对比。
- **Notes**: 不破坏现有管理员能力；阈值全部走配置，改数值只改 yml。

## Task 5: 后端新增 BANK 会话类型 + 题库工具集
- **Status**: `completed`
- **Completion Evidence**:
  - `POST /api/agent/session {type:"BANK"}` 返回 `{"code":0,"data":{"id":"4e60030f..."}}`；`INTERVIEW` 仍被拒（保持原有创建入口不变）（TR-5.1）。
  - `BankToolTest`：`listToolDefs(BANK)` 含 list_question_banks / get_question_bank / create_question_bank 且不含 echo；`listToolDefs(SOLVE)` 不含 create/list_question_banks（TR-5.2）。
  - `BankToolTest`：create 工具委托 `QuestionBankCreator` 并返回 `/bank/{id}`；Creator 抛「题库数量已达上限」时工具返回 `isError`（TR-5.3）。
  - `QuestionContentGuardTest` 4 个用例通过；白名单来自 `QuestionFilterService.getAllowedTags()`，生产代码无调用点（TR-5.4）。
  - MCP `tools/call(create_question_bank)` 实际建库成功（id 2126590658218659842），走 Creator 触发 Guard（TR-5.3 端到端）。
- **Priority**: high
- **Depends On**: Task 4（建库工具依赖放开权限）
- **Description**:
  - `AgentSessionType` 新增 `BANK`。
  - `AgentCreateRequest`/`AgentController` 放开 `type=BANK` 创建（校验白名单）。
  - `AgentPromptFactory` 新增 BANK 分支系统提示词：墨师作为题库推荐官，目标是帮用户找/建题库并引导练习，可用工具为题库类；规定输出格式（推荐时调 list_question_banks，建库时调 create_question_bank，最终给出可点击入口）。
  - 新增 `Tool` 实现（`@Component`，`supportedTypes` 含 BANK，也对 MCP 可见）：
    - `ListQuestionBanksTool`：入参 keyword/tags，调 `QuestionBankService` 分页/模糊查，返回精简题库列表（id/title/description/题目数/url）。
    - `GetQuestionBankTool`：入参 id，返回题库详情。
    - `CreateQuestionBankTool`：入参 title/description，调 add 接口（带当前用户），返回新题库 id/url。
  - `ToolRegistry` 对 BANK 过滤出上述工具；CHAT 等不暴露建库工具（避免误调用）。
  - **预留校验（FR-14 ⑤，本期不接入调用链）**：新建 `QuestionContentGuard` 组件，**注入 `QuestionFilterService`，白名单通过 `getAllowedTags()` 派生（不另维护列表）**，提供 `validateQuestionTags(tags)` / `validateContent(text)` 函数并写好单测；但因本期不做加题，暂不在任何工具/接口中调用，仅确保可编译、单测通过，留待下期 `createQuestion` 启用。
  - `CreateQuestionBankTool` 建库必须走 Task 4 的 Service 层（触发数量上限/限流/字段校验/审计），不得绕过。
- **Acceptance Criteria Addressed**: AC-7, AC-6（工具层）, FR-14⑤
- **Test Requirements**:
  - `rule` TR-5.1: 枚举含 BANK；`POST /api/agent/session {type:BANK}` 返回 session id。证据：脚本。
  - `rule` TR-5.2: `ToolRegistry.listToolDefs(BANK)` 含 list_question_banks / create_question_bank / get_question_bank；`listToolDefs(SOLVE)` 不含 create_question_bank（或按需）。证据：单测/日志。
  - `rule` TR-5.3: `CreateQuestionBankTool.execute` 以登录用户身份建库成功，且触发 Task 4 校验（超限被拒同样适用于工具调用）。证据：单测。
  - `rule` TR-5.4: `QuestionContentGuard` 存在且 `validateQuestionTags`/`validateContent` 单测通过；白名单来自 `QuestionFilterService.getAllowedTags()`（grep 确认无第二份硬编码 tag 列表）；grep 确认本期未被任何生产调用点引用（预留状态）。证据：单测输出 + grep。
- **Notes**: 工具返回内容要便于前端渲染卡片（结构化 JSON：id/title/description/questionCount/url）。

## Task 6: 后端实现 MCP 端点（JSON-RPC 2.0 over HTTP+SSE）
- **Status**: `completed`
- **Completion Evidence**:
  - `.scripts/verify_mcp.py` 全链路通过：SSE 建连拿到 endpoint → initialize（serverInfo=mianshiya-mcp）→ tools/list（三个题库工具）→ tools/call(list_question_banks,{keyword:"Java","limit":3}) 返回 6 条题库（TR-6.1）。
  - 无鉴权请求 `GET /api/mcp/sse` 返回 `{"code":40100,"message":"MCP 需要站内登录态或有效 API Key"}`（TR-6.2）。
  - `tools/call(create_question_bank)` 以登录用户建库成功，返回 id 与 `/bank/{id}`（TR-6.3）。
  - 有效 Bearer（`local-dev-mcp-key`，无 cookie）initialize→tools/list→tools/call 全通过；无效 Bearer 建连被拒（TR-6.4）。
- **Priority**: high
- **Depends On**: Task 5（工具集就绪，端点复用 ToolRegistry）
- **Description**:
  - 新建 `mcp` 包：`McpController` 暴露端点（建议 `/api/mcp`），支持：
    - `GET /api/mcp/sse`：建立 SSE 通道（`text/event-stream`），服务端向客户端推消息（含 `endpoint` 事件告知 POST 地址）。
    - `POST /api/mcp/message`：接收客户端 JSON-RPC 请求，处理后通过对应 SSE 会话回写响应。
  - 实现 MCP 协议方法：`initialize`（协商协议版本/能力）、`notifications/initialized`、`tools/list`（从 ToolRegistry 取工具清单，转成 MCP tool 结构含 inputSchema）、`tools/call`（路由到对应 Tool 执行，结果转 MCP content）。
  - 鉴权（NFR-6，双轨）：SSE 与 POST 均需通过鉴权——①站内 Sa-Token 登录态（cookie 或 `satoken` 头）→ 解析 userId；②外部静态 API Key 白名单：`Authorization: Bearer <key>`，白名单从配置 `mcp.api-keys`（逗号分隔或列表）读取，命中后以「API Key 关联的默认用户」或配置的 `mcp.api-key-default-user-id` 作为 userId；未命中任一鉴权返回 JSON-RPC error（code=-32001 Unauthorized），不执行工具。工具执行上下文带 userId，有副作用工具（create）校验归属与 Task 4 限流。
  - 会话管理：轻量 Map 维护 sessionId → SseEmitter；SSE 建立时完成鉴权并下发 `endpoint` 事件指向 POST 地址。
  - 配置：在 `application.yml` 增加 `mcp.api-keys` 与 `mcp.api-key-default-user-id`，提供默认占位值并在文档注明生产需替换。
- **Acceptance Criteria Addressed**: AC-8, AC-11, FR-10/11/13, NFR-6
- **Test Requirements**:
  - `rule` TR-6.1: 客户端按序 initialize → tools/list → tools/call(list_question_banks,{keyword:"Java"}) 三步均得到合法 JSON-RPC 响应，tools/list 含三个工具，call 返回题库数组。证据：Node 脚本输出。
  - `rule` TR-6.2: 完全无鉴权（无 cookie、无 Bearer）调用 tools/call(create_question_bank) 返回鉴权错误。证据：脚本输出。
  - `rule` TR-6.3: tools/call(create_question_bank) 以登录用户建库成功，返回新题库 id。证据：脚本 + DB。
  - `rule` TR-6.4: 带有效 Bearer（配置白名单内）的外部客户端（无站内 cookie）完成 initialize → tools/list → tools/call 全链路成功；带无效 Bearer 被拒。证据：Node 脚本（带/不带有效 Bearer）输出。
- **Notes**: 手写协议，不引官方 SDK；只实现 tools 能力，不做 resources/prompts。注意 SSE 与 Sa-Token 在同请求线程的上下文传递（POST 处理时从请求头取登录态/API Key 并解析 userId，再在 emitter 线程需提前取好 userId）。

## Task 7: 前端题目大全页布局重做（头部卡片 + 左表格右 AI 栏）
- **Status**: `blocked`
- **Blocked By**: 浏览器会话不可用（所有 browser 工具返回「Browser operation belongs to an inactive execution round」），无法截图走查 TR-7.1/7.2。
- **Unblock Condition**: 浏览器恢复后按 TR-7.1（宽屏 + 窄屏截图）、TR-7.2（搜索/筛选/分页）实测。
- **Notes**: 代码已实现——`page.tsx` 改为 hero 卡片（QUESTION LIBRARY 标签 / 标题 / 描述 / 统计）+ `grid: minmax(0,1fr) 360px` 两栏（左 QuestionTable、右 BankRecommendPanel）；`questions/index.css` 提供 1200px 折行与 720px 纵向堆叠，hero 与表格间距 14px，无空缺。`tsc --noEmit`、`next lint` 通过；`/questions` SSR 返回 200。
  - 体验修正（2026-11-28）：`/questions` 下不再渲染右下角「开始做题」解题悬浮窗（AiAssistant 在该路径 return null），避免与右侧墨师面板重复。
- **Priority**: high
- **Depends On**: Task 2, Task 3
- **Description**:
  - 重写 `app/questions/page.tsx` 与 `QuestionTable` 外层布局：页面顶部一个 hero 卡片（标题「题目大全」+ 副标题 + 题目/题库数量统计），搜索区作为卡片内或紧贴其下的工具条，消除原标题与搜索间空缺。
  - 主体改两栏：左侧 `QuestionTable`（自适应宽度），右侧固定宽度 AI 侧边栏（新增 `BankRecommendPanel` 组件，见 Task 8）。
  - 新增/调整 `questions/index.css` 与 `QuestionTable/index.css` 使两栏对齐、响应式（窄屏 AI 栏折叠到下方）。
- **Acceptance Criteria Addressed**: AC-4, AC-5（布局前置）
- **Test Requirements**:
  - `rubric` TR-7.1: 页面头部紧凑无空缺、左表格右 AI 栏对齐；窄屏（<900px）AI 栏折到下方不挤压表格。scale 1-5；anchors 1/3/5；threshold >=4；证据：浏览器整页截图（宽屏+窄屏）。
  - `rule` TR-7.2: 题目列表功能（搜索/筛选/分页）在新布局下不回归。证据：浏览器操作。
- **Notes**: 保持 SSR 首屏数据（page.tsx 服务端取默认列表）不丢。

## Task 8: 前端题库推荐 AI 侧边栏组件
- **Status**: `blocked`
- **Blocked By**: 浏览器会话不可用，无法验证 TR-8.1~8.3；且当前后端以 `AI_PROVIDER=mock` 运行，mock 不会主动调用题库工具，卡片渲染需真实模型或手写工具步骤验证。
- **Unblock Condition**: 浏览器恢复 + 真实模型（或手工注入 TOOL_RESULT 步骤）后走查推荐/建库/未登录三条路径。
- **Notes**: 代码已实现——新增 `components/BankRecommendPanel`：登录态检测（未登录渲染登录引导 /user/login?redirect=/questions）、BANK 会话按 localStorage 复用、复用 useAgentChat/MessageList/Composer、快捷问句；`extractCards` 从 `TOOL_RESULT` 中解析 list(items)/get/create 的 JSON，渲染可点击题库卡片（进入 `/bank/{id}`），解析失败静默降级。`tsc --noEmit`、`next lint` 通过。
  - 体验修正（2026-11-28）：面板打开即渲染（min-height 占位，不建会话、不请求模型）；首条消息才校验/创建 BANK 会话并加载历史，避免「正在接通墨师」长时间loading；正文中的 `/bank/{id}` 与 Markdown 链接在前端清洗为纯文本，入口统一由卡片按钮承担；BANK 提示词同步禁止输出 `/bank/` 路径。空内容的助手消息在 MessageList 中不渲染，消除对话首个空气泡。
- **Priority**: high
- **Depends On**: Task 5（BANK 会话接口就绪）, Task 7（布局容器）
- **Description**:
  - 新建 `components/BankRecommendPanel`：右侧常驻对话面板，复用 `useAgentChat`/`MessageList`/`Composer`，创建 `type=BANK` 会话（会话 id 按用户缓存 localStorage，刷新复用）。
  - 未登录时渲染登录引导（跳转 `/user/login?redirect=/questions`）。
  - 监听 SSE 的 `step`（TOOL_RESULT）：当工具为 `list_question_banks` / `get_question_bank` / `create_question_bank` 时，解析返回的结构化题库数据，在消息流中渲染「题库卡片」（复用或新建 `BankCard` 组件：封面/标题/描述/题目数 + 「进入题库」按钮跳 `/bank/{id}`）。
  - 卡片渲染与普通文本消息共存：工具结果卡片插在该轮 AI 消息处。
  - 对话历史可在「对话历史」页看到（BANK 类型归入面试 AI 分组或新增「题库推荐」标签，按现有 typeMeta 扩展）。
- **Acceptance Criteria Addressed**: AC-5, AC-6
- **Test Requirements**:
  - `rule` TR-8.1: 登录后右侧面板可发消息，AI 流式回复；发送推荐请求后出现可点击题库卡片，点击跳转 `/bank/{id}`。证据：浏览器截图 + 跳转 URL。
  - `rule` TR-8.2: 发送建库请求后，出现新建题库卡片，DB 有对应记录。证据：浏览器 + DB。
  - `rule` TR-8.3: 未登录时面板显示登录引导，不报错。证据：浏览器截图。
- **Notes**: 工具结果解析要容错（字段缺失时降级为文本展示）。

## Task 9: 对话历史页适配 BANK 会话
- **Status**: `blocked`
- **Blocked By**: 浏览器会话不可用，无法截图验证 TR-9.1。
- **Unblock Condition**: 浏览器恢复后创建 BANK 会话，检查「面试 AI」Tab 出现「题库推荐」标签且点击回到 `/questions`。
- **Notes**: 代码已实现——`typeMeta` 增加 BANK（标签「题库推荐」+ BookOutlined + `is-bank` 配色）、`fallbackTitle` 与 `linkOf` 适配（BANK → `/questions`），「面试 AI」Tab 的查询增加 `listAgentSessions(...,"BANK")`，提示文案同步更新。
- **Priority**: medium
- **Depends On**: Task 5
- **Description**:
  - `app/ai/solve/page.tsx` 的 `typeMeta`/`fallbackTitle`/`linkOf` 适配 `BANK` 类型：显示「题库推荐」标签，点击继续跳回 `/questions`（或带 sessionId 恢复面板）。
  - 面试 AI Tab 的列表查询包含 BANK（已含 PRACTICE+INTERVIEW，需加 BANK）。
- **Acceptance Criteria Addressed**: FR-9
- **Test Requirements**:
  - `rule` TR-9.1: 创建一条 BANK 会话后，对话历史「面试 AI」Tab 能看到它，标签正确，点击可回到题目大全页。证据：浏览器操作。
- **Notes**: 低风险小改。

## Task 10: 端到端联调与回归验证
- **Status**: `blocked`
- **Blocked By**: AC-1~AC-5、AC-8（浏览器部分）依赖浏览器会话，当前所有 browser 工具报「inactive execution round」。
- **Completion Evidence**:
  - 后端 `mvnw compile` 通过；Agent 相关单测 42 个全部通过（含新增 QuestionContentGuardTest 4 例、BankToolTest 5 例）（TR-10.1）。
  - 前端 `tsc --noEmit` 与 `next lint` 通过，仅剩历史 warning（TR-10.2）。
  - `.scripts/verify_mcp.py`：站内 cookie 与 Bearer 两条鉴权链路 initialize→tools/list→tools/call 全通过，无效/缺失鉴权被拒（TR-10.3 MCP 部分）。
  - 防滥用（20 上限 / 5 次每分钟 / 空标题 / 越权 / 审计日志）已在 Task 4 脚本实测（TR-10.3 防滥用部分）。
  - 修复一处既有失效单测：`AgentLoopTest.mockProviderEndToEndShouldEchoAndFinalize` 中 EchoTool 默认已不对任何业务会话可见（与实现注释一致），测试改为显式放开 CHAT 后再验证 mock 工具循环，属测试与实现对齐，未改业务代码。
- **Unblock Condition**: 浏览器恢复后补齐 AC-1~AC-5 与对话历史 BANK 的截图走查。
- **Priority**: high
- **Depends On**: Task 1-9 全部完成
- **Description**:
  - 后端 `mvnw compile` 通过；现有 Agent 相关单测不回归。
  - 前端 `tsc --noEmit`、`next lint` 通过。
  - 浏览器走查 AC-1~AC-11 全部通过，截图留证。
  - 用 Node 脚本验证 MCP 端点三步调用（initialize/tools/list/tools/call），分别覆盖站内登录态与外部 Bearer API Key 两种鉴权，并验证防滥用超限拒绝。
- **Acceptance Criteria Addressed**: 全部 AC
- **Test Requirements**:
  - `rule` TR-10.1: 后端编译 + 关键单测（含 `QuestionContentGuard` 预留校验单测）通过。证据：命令输出。
  - `rule` TR-10.2: 前端 tsc/lint 通过。证据：命令输出。
  - `rule` TR-10.3: AC-1~AC-11 逐条浏览器/脚本验证通过，含 MCP 三步调用脚本（带/不带 Bearer）与防滥用超限脚本。证据：截图与脚本输出归档。
- **Notes**: 若 ES/RabbitMQ 未启动，沿用既定环境覆盖启动后端（`SPRING_DATA_ELASTICSEARCH_REPOSITORIES_ENABLED=false` 等）。
