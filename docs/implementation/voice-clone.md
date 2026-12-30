# 09 授权音色复刻

2026-12-29 检查角色试听链路，阿里云合成服务已识别 CosyVoice 克隆音色的模型前缀，火山合成原先固定选择普通 TTS 资源。本次增加管理员脚本 `scripts/voice_clone.py` 创建和查询音色，并在 VolcengineTtsService 中为预付费 S_ 槽位选择复刻资源。没有新增网页录音入口。

## 录音和授权

请仅用本人或明确授权用于复刻和云端处理的录音。准备单人、单声道、16 bit PCM WAV，最多 10 MB，并核对供应商当前时长、采样率等要求。先在供应商控制台核实账号、计费和配额。创建时必须显式传入 `--authorized`，将向对应厂商上传录音，可能产生费用。状态查询不会上传录音。不要在仓库中存放密钥和录音。请求超时后先查询控制台，避免重复训练。

## 阿里云百炼

按 [音色复刻 HTTP 接口](https://help.aliyun.com/zh/model-studio/voice-clone-design-http-api) 在北京地域业务空间创建 CosyVoice v3 Flash 音色。通过安全环境注入 DASHSCOPE_WORKSPACE 和 DASHSCOPE_API_KEY，前者为业务空间 ID，后者为同地域密钥。创建时名称为最多 10 位字母或数字，查询时用返回的完整 voiceName。

```bash
python3 scripts/voice_clone.py aliyun create demo01 --wav authorized.wav --authorized
python3 scripts/voice_clone.py aliyun status cosyvoice-v3-flash-demo01-实际编号
```

状态 OK 后使用同一业务空间的 aliyun 合成配置。

## 火山引擎

按 [V3 声音复刻训练接口](https://docs.volcengine.com/docs/doubao-voice/sound-replica-api-v3?lang=zh) 配置 VOLCENGINE_API_KEY。仅支持已购买的 S_ 预付费音色槽位。请换成实际槽位并确认允许更新，该操作可能消耗训练次数并替换已有音色。

```bash
python3 scripts/voice_clone.py volcengine create S_Test01 --wav authorized.wav --authorized
python3 scripts/voice_clone.py volcengine status S_Test01
```

状态 2 或 4 时可在同一账号的 volcengine 配置中使用。合成时按 [火山模型列表](https://docs.volcengine.com/docs/doubao-voice/model-list?lang=zh) 选择 seed-icl-2.0，原有普通音色仍使用 seed-tts-2.0。

## 试听及验收

凭已登录用户的角色创建或更新权限，调用项目已有的 `GET /api/role/testVoice`。传 provider、该账号有权使用的配置编号 ttsId、上一步得到的 voiceName 和试听文本 message，参数值需 URL 编码。试听会调用云端合成并消耗额度。确认音频后，将相同 ttsId 和 voiceName 写入角色配置。

- Python 3.11，执行 `python3 -B -m unittest discover -s scripts -p 'test_voice_clone.py'`，3 项通过。覆盖授权、损坏样本、两家请求体与查询、异常音色槽位。使用内存静音样本并模拟 HTTP，未上传音频、未调用计费接口。
- JDK 21，使用 JUnit Console 执行 VolcengineVoiceResourceTest，1 项通过。可用 `mvn -pl xiaozhi-ai -am -Dtest=VolcengineVoiceResourceTest -Dsurefire.failIfNoSpecifiedTests=false test` 复跑。
- 仍需真实授权录音、可用账号和额度完成云端训练及试听验收。
