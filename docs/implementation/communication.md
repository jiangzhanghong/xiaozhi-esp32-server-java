# 通信组执行记录

2026-12-29 14:21（北京时间）核查 14928ef6。管理服务和对话服务独立运行，设备已有用户字段、WebSocket 会话和单句语音合成入口。使用共享 MySQL 排队，Redis 处理房间内选举，MQTT 只传唤醒指令，避免提醒正文经过代理。对应计划 01、03、06、15。

## 01 MQTT 保活与唤醒

改动：`xiaozhi-dialogue/pom.xml` 增加 Paho MQTT 客户端依赖，`MqttWakePublisher` 只在配置了 `xiaozhi.mqtt.broker` 时启用，另支持 `xiaozhi.mqtt.username`、`xiaozhi.mqtt.password`。连接间隔 30 秒保活，连接超时 5 秒；启动和掉线后由定时任务每 15 秒重试建连。只向 `xiaozhi/{deviceId}/wake` 发布 QoS 1 消息 `{"type":"wake","id":<播报编号>}`，不携带提醒正文。

运维需在 dialogue 进程配置 MQTT 代理，并让设备固件订阅对应主题、收到后按原协议建立 WebSocket 会话。设备不在线时才由 `DeviceNotificationDispatcher` 尝试唤醒，同一播报只唤醒一次（`sys_device_notification.wakeAt` 原子写入）；若另一实例已登记该设备则不重复发送。

## 03 主动消息推送

改动：`V93__device_notification.sql`、`DeviceNotification`、`DeviceNotificationMapper`、`DeviceNotificationService`、`DeviceNotificationController`、`DeviceNotificationDispatcher`，网页端 `DeviceStatusCard.vue`、`services/device.ts` 与 `DashboardView.vue`。对应接口：

- `POST /api/device/{deviceId}/notifications`：归属设备且已绑定角色、已启用设备令牌鉴权时排队，正文 1～300 字，`dueAt` 为空表示立即。
- `GET /api/device/{deviceId}/notifications`：查询本人该设备仍待播的记录。
- `DELETE /api/device/{deviceId}/notifications/{id}`：取消待播，返回是否删除到记录。
- `GET /api/device/{deviceId}/diagnosis`：返回设备状态、角色绑定、对话服务是否登记、是否要求设备令牌，供本人检查。

归属检查沿用 `@CheckOwner`、权限 `system:device:api:update` / `system:device:api:list`，管理员不可绕过设备归属。主动推送和提醒要求 server 与 dialogue 配置相同的 `XIAOZHI_DEVICE_AUTH_SECRET`，且目标 MAC 不在 `allowed-devices` 白名单内；否则写入和派发都会拒绝。在线会话需已完成 hello、音频通道打开、处于空闲且非告别态、播放器无内容，才原子删除排队记录并调用当前 Persona 朗读；不写入对话历史、不经过模型。离线时按上文唤醒一次；超过到期时间 5 分钟的记录由定时任务清理。

## 06 同一空间多设备就近应答

改动：`WakeElection.java`、`MessageHandler.java`、`ListenMessage.java`。设备在 `listen/detect` 中额外上报 `wakeRoom`（最长 64 字）和 `distanceCm`（1～10000）时才参与选举；不满足或未上报时保持原有单机唤醒流程。选举键为 `xiaozhi:wake:{userId}:{room}`，Redis Lua 在 1200 毫秒窗口内保留最小距离候选，首台设备结束 200 毫秒等待后冻结结果，只有获胜设备的唤醒词进入 `DialogueService`，落败设备丢弃本轮唤醒音频。未上报房间或距离的固件不受影响。

限制：候选人需在首台设备约 200 毫秒等待期内到达；更晚到达的设备一律让出本轮。需要设备固件上报这两个扩展字段，现有固件无法自动获得距离。

## 15 语音提醒与闹钟

改动：`ReminderFunction.java`（全局工具 `schedule_reminder`），复用主动消息队列与派发器。模型只在用户明确要求时调用，参数为本地日期时间 `yyyy-MM-ddTHH:mm:ss` 和播报文本；工具从当前设备会话取已绑定设备的用户与设备号，不能由模型参数指定用户。只支持一次性提醒，不支持重复闹钟；时间不明确时由工具说明询问。

到点后走 03 的同一派发链路，删除成功的实例才朗读，因此多实例竞争或重试时只触发一次。设备忙时在到期后 5 分钟窗口内等待空闲；窗口过后视为错过并清理。时间按服务端时区解释。

## 验证留痕

2026-12-29 全量后端测试（JDK 21，Maven 3.9.11）通过，命令：

```bash
mvn test
```

- `MqttWakePublisherTest` 1 项、`WakeElectionTest` 1 项、`DeviceNotificationDispatcherTest` 5 项、`MessageHandlerTest` 6 项通过；覆盖主题与载荷格式、最小距离选举、归属/鉴权/空闲门禁、原子占用和提醒参数校验。`ScreenshotControllerTest` 等既有协议与架构测试同时通过。
- 隔离 MySQL 空库执行 `FlywayMigrationGuardTest` 通过，V1～V96 共 42 个迁移（含 V93）应用成功且 DO 字段覆盖校验通过。`V93` 尚无独立数据库用例，设备端到端行为仍待实机验证。
- 未连接真实 MQTT 代理、ESP32 设备或伪造唤醒上报的固件；保活/重连时序、真实主题兼容性、录音门禁与端到端只触发一次仍需实机和网络中断演练验收。`MqttWakePublisherTest` 只验证主题和消息内容，不证明 Paho 连接行为。
