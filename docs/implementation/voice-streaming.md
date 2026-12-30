# 流式语音与极速响应记录

对应计划 02、10。改动位置主要在 `xiaozhi-ai` 的 TTS 层、`xiaozhi-dialogue` 的合成与播放层，以及用量采集链路。

## 02 双向流式合成

- `StreamingTtsService` 在原有 `TtsService` 上增加 `streamPcm(text, output)`，按顺序输出 16 kHz 单声道 PCM16 分块。
- 火山 `VolcengineTtsService`：解析 HTTP Chunked 响应时每收到一帧 base64 音频就回调，不再等整句结束；`textToSpeech` 复用流式实现并落 WAV。复刻音色仍按 `S_` 前缀选择 `seed-icl-2.0` 资源。
- 阿里 `AliyunNlsTtsService`：抽出共享 `synthesize`，文件合成用 WAV、流式合成用 PCM 回调；失败与关闭路径保持原有重试和连接释放。
- 讯飞 `XfyunTtsService`：WebSocket 收到音频块即回调，结束状态或超时收尾；取消时在 `finally` 关闭 WebSocket。
- `StreamingSynthesizer`：把流式分块直接交给播放器；分块边界落在半个 PCM16 样本时留到下一块拼齐，避免后续样本错位；`sink.onCancel(task)` 取消在途合成任务。失败未输出首帧时仍沿用基类兜底音色切换。
- `PersonaFactory` 只在 `xiaozhi.tts.stream-pcm=true` 且角色 TTS 实现 `StreamingTtsService` 时使用流式合成器，默认关闭以保持旧行为。YAML 已列出 `XIAOZHI_TTS_STREAM_PCM` 环境变量说明。启用前应按厂商核对流式参数与 16 kHz PCM 格式。

## 10 极速响应与首音耗时

- `SentenceHelper`：开场第一句遇到中文句末标点且长度至少 3（含标点）即切出，不再等第二句或凑满 8 字；逗号、英文缩写、引号闭合规则不变，后续句子仍走原最小长度。配合流式合成，模型仍在生成后续文本时首句音频即可开始合成。
- `TextChatService` 记录 `firstTokenMs`（开始调用模型到收到首个正文 token）和模型报告的 `totalTokens`；不计文档检索和视觉预处理耗时，不含思考 token。结果通过 `WebChatConvert`、`DialogueTurnConverter` 写入 V95 的 `sys_message.totalTokens`、`firstTokenMs`，并进入 `MessageBO` / `MessageDO`。
- 设备侧 `DialogueTurn.timeToFirstToken` 同样写入 `firstTokenMs`。网页端 `WeeklyUsage.vue` 按日均显示首字时延与 Token。
- “比较相同输入的首音耗时”需要在开启 `stream-pcm` 后使用相同输入分别对真实火山/阿里/讯飞账号测量；本轮没有商业版源码或基准，无法给出对比数值，也未采集端到端 TTS 首帧时刻（当前字段是模型首字耗时）。

## 验证留痕

```bash
mvn test
```

2026-12-29 全量后端测试通过（全量运行未配置数据库环境变量时 3 个数据库用例跳过；随后在隔离 MySQL 空库配置环境变量补跑全部通过，见下）：

- `VolcengineStreamTest` 1 项：分块在终止错误前逐块交付。
- `SynthesizerTest` 5 项：流式首块在输入结束前交付、取消后任务结束、PCM16 奇数分块拼齐。
- `SentenceHelperTest` 4 项：开场短句提前切出及既有分句规则。
- `TextChatAndVisionServiceTest` 5 项、`DialogueTurnConverterTest` 5 项：首字耗时与 Token 写入。
- `WebChatAppServiceTest` 25 项、`MessageServiceImplTest` 33 项、`MessageControllerTest` 2 项：网页用量落库、按日聚合与缺失值语义。
- 隔离 MySQL：`FlywayMigrationGuardTest` 2 项、`UsageDatabaseTest` 1 项、`FirmwareDatabaseTest` 1 项、`ChatKnowledgeDatabaseTest` 1 项通过（V1～V96 共 42 个迁移）。
- 网页端 `npm run test:run` 35 个文件 254 项通过（含 `WeeklyUsage.test.ts`）。

未验证项：阿里云与讯飞真实 WebSocket 流式首包/打断需外部账号和音频；火山真实接口同样未调用。流式打断在 `StreamingSynthesizer` 层以模拟服务验证取消传播，火山阻塞 HTTP 读取在取消后可能到当前分块返回才释放连接（设备侧已取消订阅，不再下发音频），需实机确认资源释放时延。真实模型生成速度与语速下的首音对比未测。
