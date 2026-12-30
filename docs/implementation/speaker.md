# 声纹识别执行记录

计划编号 11。2026-12-29 14:28（北京时间）从仓库内置 sherpa-onnx 1.12.21 JAR 核对 SpeakerEmbeddingExtractor 接口。目标为本地提取、按用户与设备隔离、对未登记者拒识。不会以识别结果授予权限、读取私有记忆或替代登录。

## 实现与使用

改动：`SpeakerRecognition.java`、`SpeakerProfileStore.java`、`V96__device_speaker.sql`、`SpeakerController.java`、`SpeakerReporter.java`，以及 `DialogueService.java`、`MessageHandler.java`、`ChatSession.java`、`SpeechTurn.java`、`ListenMessage.java` 的会话集成。使用 sherpa-onnx 在 CPU 上提取声纹向量（2～15 秒、16 kHz 单声道 PCM16），向量 L2 归一化后按余弦相似度匹配，默认阈值 0.75，最佳与次佳差距不足 0.05 时也按未知拒识。

配置：

- dialogue 与 server 共享 `xiaozhi.speaker.model` 指向本地声纹模型文件；未配置时功能关闭，接口返回“未配置声纹模型”。可选 `xiaozhi.speaker.threshold` 调整阈值（0～1）。
- 模型文件 SHA-256 写入登记记录，换模型后旧记录不参与匹配；建议先在测试机核对模型格式与提取效果。
- 登记/识别需要设备令牌鉴权已启用（两个服务 `XIAOZHI_DEVICE_AUTH_SECRET` 一致且目标 MAC 不在白名单），否则设备通道不上报识别结果。

接口（需登录，设备更新或列表权限，`@CheckOwner` 检查设备归属）：

|请求|行为|
|---|---|
|`POST /api/device/{deviceId}/speakers?name=别名&consent=true`|请求体为 `application/octet-stream` PCM16，登记/覆盖该用户该设备声纹|
|`POST /api/device/{deviceId}/speakers/identify?consent=true`|请求体为 PCM16，返回 `speaker`，未知人员为空字符串|
|`GET /api/device/{deviceId}/speakers`|列出本人在该设备登记的别名|
|`DELETE /api/device/{deviceId}/speakers?name=别名`|删除一条登记记录|

`consent` 必须为 true 且设备号为 MAC；别名最多 32 字（字母、数字、中文、下划线、横线）。

设备会话：`listen/start` 可携带 `speakerConsent=true`，只对本次开口有效，停止聆听即清除；本轮识别在 STT 之后异步执行，仅向当前设备回传 `{"type":"speaker","name":"..."}`，不写入对话历史、不提供给模型与工具。仅使用 `DeviceBO.userId` 与设备号作为隔离键，不能区分共用设备的发言者，也不能凭声纹授予权限或读取知识库。

## 验证留痕

```bash
mvn test
```

- 2026-12-29 全量后端测试通过（3 个需隔离 MySQL 的用例跳过）：`SpeakerRecognitionTest` 2 项、`SpeakerReporterTest` 1 项、`SpeakerControllerTest` 2 项，以及协议测试全部通过。覆盖阈值/并列模糊拒识、未同意或未鉴权不识别、会话归属与别名/参数校验。
- `V96` 已随隔离 MySQL 空库的 `FlywayMigrationGuardTest` 应用成功（42 个迁移全部通过），但 `SpeakerProfileStore` 的 SQL 归属校验与唯一键行为尚无独立数据库用例，需在隔离库补测。
- 未提供真实 sherpa 声纹模型文件与真实设备录音；登记/识别端到端、噪声/多说话人场景、真实固件发送 `speakerConsent` 和接收 `speaker` 消息均需实机验收。当前没有网页录音或管理界面，仅提供 HTTP 接口。
