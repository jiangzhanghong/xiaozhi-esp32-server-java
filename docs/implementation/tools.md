# 工具组执行记录

对应计划 12、13、14。改动集中在 `xiaozhi-ai` 的工具选择/进度注册、`xiaozhi-dialogue` 的 Persona 调用链，以及 `xiaozhi-server` 的只读 MCP 接入点。

## 12 慢工具安抚词

- `ToolCallActivityRegistry.onSlowCall(key, prompt)` 注册本轮提示回调；工具开始执行（`begin`）后若 1500 毫秒仍在执行则触发一次，工具结束（`end`）或回调释放（`dispose`）时取消定时器。每轮最多提示一次，回调在锁外执行。
- `Persona.chatStream` 在存在可用工具且注入了注册表时注册回调：仅当仍是当前轮、阶段为 `GENERATING` 且播放器已排空时调用 `say("请稍等，我正在处理。")`；`chatFlux.doFinally` 释放监听。完成、报错、打断都会释放。安抚词走单句入口，不接管本轮回复历史。
- 验证：`ToolSelectionTest` 2 项（含只对持续中的调用触发一次、取消后不触发）、`PersonaInterruptTest` 18 项（含慢工具触发并打断后不再触发），全量 `mvn test` 通过。未用真实慢 MCP 工具在设备上核对提示时机与播报是否打断正在播放的提示。

## 13 MCP SSE 接入点

- `UsageMcpController` 提供 `POST /api/mcp`，无状态 JSON-RPC 2.0，响应为 `text/event-stream` 的 `event: message` / `data:` 帧（Streamable HTTP 的 SSE 响应形式）。支持 `initialize`、`ping`、`tools/list`、`tools/call`，通知（无 `id`）返回 202。
- 鉴权沿用 Sa-Token 权限 `system:role:memory:chat:api:list` 或 `system:chat`；拒绝带 `Origin` 的浏览器请求，避免跨站借用 Cookie。只暴露 `weekly_usage` 只读工具（无参数，内部固定使用当前登录账号），不暴露设备工具、对话内容或凭据；`tools/call` 传入额外参数会被拒绝。
- 验证：`UsageMcpControllerTest` 1 项通过，覆盖 Origin 拒绝、列举、非法参数与当前用户隔离。未用真实 MCP 客户端实连，未实现旧版 `GET /sse` 握手或会话恢复；客户端需能发送 `Authorization` 并支持 POST 返回 SSE。

## 14 大量工具筛选

- `ToolSelection.select(allowed, question)`：候选集保持不变（仍来自会话已授权的 `ToolsSessionHolder`），不超过 64 个时原样返回；超过时按工具名（权重 3）与描述和本轮问题的分词重合度评分，同分按名称排序后取前 64 个。中文按连续双字、英文/数字按词切分。
- `Persona.chatStream` 仅在启用函数调用时对实时工具清单调用筛选，不会把未授权工具加入候选，也不放宽角色/设备权限。
- 验证：`ToolSelectionTest` 2 项通过（100 个工具保留最相关 64 个且为原集合子集、小集合原样返回）。未在真实角色配置 64 个以上工具时与模型联调，设备 MCP 大量工具场景未实测；被筛掉的工具模型本轮不可见，是否足够取决于具体工具描述质量。
