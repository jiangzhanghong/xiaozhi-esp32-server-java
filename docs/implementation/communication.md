# 通信组执行记录

2026-12-29 14:21（北京时间）核查 14928ef6。管理服务和对话服务独立运行，设备已有用户字段、WebSocket 会话和单句语音合成入口。使用共享 MySQL 排队，Redis 处理房间内选举，MQTT 只传唤醒指令，避免提醒正文经过代理。对应计划 01、03、06、15。

## 01 MQTT 保活与唤醒

改动：`xiaozhi-dialogue/pom.xml` 增加 Paho MQTT 客户端依赖，`MqttWakePublisher` 只在配置了 `xiaozhi.mqtt.broker` 时启用，另支持 `xiaozhi.mqtt.username`、`xiaozhi.mqtt.password`。连接间隔 30 秒保活，连接超时 5 秒；启动和掉线后由定时任务每 15 秒重试建连。只向 `xiaozhi/{deviceId}/wake` 发布 QoS 1 消息 `{"type":"wake","id":<播报编号>}`，不携带提醒正文。

运维需在 dialogue 进程配置 MQTT 代理，并让设备固件订阅对应主题、收到后按原协议建立 WebSocket 会话。设备不在线时才由 `DeviceNotificationDispatcher` 尝试唤醒，收到代理的 PUBACK 后才记录 `wakeAt`。发送失败或未确认时，30 秒后可用相同编号重发。设备端应按编号去重。另一实例已登记该设备时不发送。

## 03 主动消息推送

改动：`V93__device_notification.sql`、`DeviceNotification`、`DeviceNotificationMapper`、`DeviceNotificationService`、`DeviceNotificationController`、`DeviceNotificationDispatcher`，网页端 `DeviceStatusCard.vue`、`services/device.ts` 与 `DashboardView.vue`。对应接口：

- `POST /api/device/{deviceId}/notifications`：归属设备且已绑定角色、已配置独立设备密钥时排队，正文 1～300 字，`dueAt` 为空表示立即。
- `GET /api/device/{deviceId}/notifications`：查询本人该设备仍待播的记录。
- `DELETE /api/device/{deviceId}/notifications/{id}`：取消待播，返回是否删除到记录。
- `GET /api/device/{deviceId}/diagnosis`：返回设备状态、角色绑定、对话服务是否登记、是否要求设备令牌及是否配置独立密钥，供本人检查。

归属检查沿用 `@CheckOwner`、权限 `system:device:api:update` / `system:device:api:list`，管理员不可绕过设备归属。设备在线时，服务只向已验证独立密钥、完成 hello、音频通道打开且处于空闲的设备播报，避开告别和已有播放。播报不写入对话历史，不经过模型。自然播完回到空闲，期间开始的新一轮聆听保持不变。

### 独立设备密钥

1. 为每台设备生成独立的 32 字节随机密钥，例如用 `openssl rand -hex 32`。通过安全渠道把 64 位小写十六进制文本写入设备。固件先支持在 WSS 握手时同时发送现有 Authorization 和 `X-Device-Key` 请求头，后者的值为该文本。禁止通过查询参数发送密钥，代理日志应排除该请求头。
2. 对上述文本按 ASCII 计算 SHA-256，去掉末尾换行，例如 `printf '%s' "$DEVICE_KEY" | sha256sum`。server 和所有 dialogue 实例设置相同的 `XIAOZHI_DEVICE_AUTH_KEY_HASHES`，格式为 `02:ab:cd:11:22:33=<64位摘要>`，多台以逗号分隔。两端还须配置相同的 `XIAOZHI_DEVICE_AUTH_SECRET` 并将目标 MAC 移出免检名单。
3. 先迁移数据库至 V97，再更新全部对话实例。已配置摘要的 MAC 缺少或提供错误密钥时握手会被拒绝。未配置摘要的设备保留原有对话接入方式，无法主动播报、设置提醒或回传声纹结果。匿名 OTA 不下发独立密钥。MAC 统一使用小写冒号格式，包括 MQTT 主题。

V97 为每次播报分配独立占用编号，租约 2 分钟，过期可重新领取。服务端发完音频帧且连接仍打开时删除记录，失败或断线后等 5 秒重试，最多尝试 3 次。到期 5 分钟后停止领取，清理时跳过有效租约。固件未回传播放确认，断线、部分播放或进程异常时可能重播。

## 06 同一空间多设备就近应答

改动：`WakeElection.java`、`MessageHandler.java`、`ListenMessage.java`。设备在 `listen/detect` 中额外上报 `wakeRoom`（最长 64 字）和 `distanceCm`（1～10000）时才参与选举；不满足或未上报时保持原有单机唤醒流程。选举键为 `xiaozhi:wake:{userId}:{room}`，Redis Lua 在 1200 毫秒窗口内保留最小距离候选，首台设备结束 200 毫秒等待后冻结结果，只有获胜设备的唤醒词进入 `DialogueService`，落败设备丢弃本轮唤醒音频。未上报房间或距离的固件不受影响。

限制：候选人需在首台设备约 200 毫秒等待期内到达；更晚到达的设备一律让出本轮。需要设备固件上报这两个扩展字段，现有固件无法自动获得距离。

## 15 语音提醒与闹钟

改动：`ReminderFunction.java`（全局工具 `schedule_reminder`），复用主动消息队列与派发器。模型只在用户明确要求时调用，参数为本地日期时间 `yyyy-MM-ddTHH:mm:ss` 和播报文本；工具从当前设备会话取已绑定设备的用户与设备号，不能由模型参数指定用户。只支持一次性提醒，不支持重复闹钟；时间不明确时由工具说明询问。

到点后走 03 的同一派发链路，同一时刻仅持有有效租约的实例可以领取播报。设备忙时在到期后 5 分钟窗口内等待空闲；窗口过后视为错过并清理。时间按服务端时区解释。

## 验证留痕

2026-12-29 全量后端测试（JDK 21，Maven 3.9.11）通过，命令：

```bash
mvn test
```

- `MqttWakePublisherTest` 1 项、`WakeElectionTest` 1 项、`DeviceNotificationDispatcherTest` 5 项、`MessageHandlerTest` 6 项通过；覆盖主题与载荷格式、最小距离选举、归属/鉴权/空闲门禁、原子占用和提醒参数校验。`ScreenshotControllerTest` 等既有协议与架构测试同时通过。
- 隔离 MySQL 空库执行 `FlywayMigrationGuardTest` 通过，V1～V96 共 42 个迁移（含 V93）应用成功且 DO 字段覆盖校验通过。`V93` 尚无独立数据库用例，设备端到端行为仍待实机验证。
- 未连接真实 MQTT 代理、ESP32 设备或伪造唤醒上报的固件；保活/重连时序、真实主题兼容性、录音门禁与端到端只触发一次仍需实机和网络中断演练验收。`MqttWakePublisherTest` 只验证主题和消息内容，不证明 Paho 连接行为。
