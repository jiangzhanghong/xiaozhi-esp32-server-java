# 管理组执行记录

对应计划 04、20、21、22、23。网页端修改位于 `web/src`，后端涉及 `xiaozhi-service` 的消息聚合与设备诊断、`xiaozhi-server` 的接口和页面所需字段。

## 04 用户卡片界面

- `DashboardView.vue` 将设备区默认改为卡片视图，可通过右上角开关切回表格；卡片数据仍取当前登录用户的分页设备列表。
- `DeviceStatusCard.vue` 展示设备名、设备号、角色、版本与在线状态；提供“检查连接”和“发送播报”操作。检查调用 `GET /api/device/{deviceId}/diagnosis`，按结果提示未绑定角色、待机、离线、对话服务未登记、未启用设备令牌或独立密钥、正常；发送播报仅对拥有 `system:device:api:update`、有角色绑定的 MAC 设备显示，诊断确认缺少独立密钥后隐藏，调用 `POST /api/device/{deviceId}/notifications`（文本最多 300 字）。
- 归属与诊断细节见 `communication.md` 03 与本文 23；前端测试 `src/components/device/__tests__/DeviceStatusCard.test.ts` 2 项通过，验证状态提示和播报请求。未在真实浏览器登录多用户环境验收卡片切换、移动端布局和权限隐藏效果。

## 20 按日期查看 Token、时延与活跃设备

- `V95__message_usage.sql` 为 `sys_message` 增加 `totalTokens`、`firstTokenMs` 与 `(userId, createTime)` 索引；写入链路见 `voice-streaming.md`（设备对话 `DialogueTurnConverter`、网页 `WebChatConvert`）。
- `MessageMapper.dailyUsage` 只统计启用状态的 `NORMAL` 消息，按日期聚合总消息数、设备来源去重的活跃设备数、Token 合计与平均首字时延；不把网页消息算作设备。`MessageServiceImpl.weeklyUsage` 补足最近 7 天缺失日期为 0，缺失的 Token/时延保留 `null` 而不是伪造 0。
- `MessageController` 新增 `GET /api/message/usage`，权限为 `system:role:memory:chat:api:list` 或 `system:chat`，网页 `WeeklyUsage.vue` 以卡片展示七天数据，`DashboardView` 在具备权限时渲染。
- 验证：`MessageServiceImplTest` 33 项、`MessageControllerTest` 2 项、网页 `WeeklyUsage.test.ts` 1 项通过；在隔离 MySQL 空库执行 `FlywayMigrationGuardTest` 应用 V1～V96 全部 42 个迁移（含 V95）及 DO 字段校验通过，`UsageDatabaseTest` 1 项配置 `XIAOZHI_USAGE_TEST_URL` 后通过（修正了按日查询的 ORDER BY 列别名问题），`FirmwareDatabaseTest`、`ChatKnowledgeDatabaseTest` 各 1 项同时通过。

## 21 聊天量可视化

- `WeeklyUsage.vue` 按天展示消息数、进度条、活跃设备数、Token 与平均首字时延；空数据仍按 7 天渲染，0 值正常显示，缺失 Token/时延用 `—`，峰值至少按 1 归一化避免除零，请求失败显示错误提示。
- 验证：`WeeklyUsage.test.ts` 通过（区分缺失值与上报的 0）；`npm run test:run` 全量 35 个文件 254 项通过。未执行 `web/e2e/chat-knowledge.spec.ts` 等 Playwright 用例，也未用真实浏览器截图确认移动端和暗色主题。

## 22 运维指标采集

- `MessageController` 新增 `GET /api/message/metrics`（`text/plain;version=0.0.4`），只输出当前用户的当日聚合指标：消息数、活跃设备数，以及非空时的 Token 数和平均首字秒数；不包含对话正文、附件、设备凭据或用户标识。与用量接口使用同一组权限。
- `UsageMcpController` 的 `weekly_usage` 工具见 `tools.md`，同样只返回聚合统计。
- 验证：`MessageControllerTest` 2 项通过（含缺失指标省略、无正文）。未接入真实 Prometheus 抓取与告警，接口需登录令牌，且统计仅为单用户口径而非全局进程指标；外部采集器认证方式需按部署环境配置。

## 23 设备接入自检

- `DeviceAppService.diagnose` 先校验设备存在且属于当前用户，再返回设备状态、角色是否有效绑定、是否有可用对话服务登记、是否需要设备令牌；`DeviceController` 将其暴露为 `GET /api/device/{deviceId}/diagnosis`（`system:device:api:list`，归属检查禁用管理员绕过）。
- `DeviceStatusCard.vue` 将返回状态转换为可操作提示（如补绑角色、检查供电/网络/OTA、唤醒待机设备、检查对话服务与 Redis 登记、启用设备令牌）。
- 验证：`DeviceAppServiceTest` 30 项通过，其中包含越权访问诊断前即拒绝、诊断字段断言；`DeviceStatusCard.test.ts` 2 项通过。当前诊断依据数据库在线状态和对话服务登记列表，不直接向设备发 WebSocket/MCP 探测；“在线”状态是否及时由既有连接/断连状态更新需要真实设备验证。
