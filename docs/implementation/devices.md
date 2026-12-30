# 设备工作记录

- 2026-12-29，基线 14928ef6。检查 DeviceAppService.handleOta，固件字段固定为 1.0.0 和 OTA 接口地址，已绑定设备会同步版本。检查 DeviceMcpService.callDeviceTool，已有对在线设备发起 MCP 调用的能力。
- 方案为 V94 保存每台设备的发布窗口和回报时间，复用原设备 OTA 请求。固件从运维指定的 HTTPS 源发布。截图使用一次性回传票据。主题工具从已编译资源生成 assets.bin。

## 05 分批升级

运维在 server 配置 `xiaozhi.firmware.base-url=https://固件域名/目录`，留空时不安排升级，设备原有 OTA 流程继续工作。仅部署经设备厂商验证的应用固件，按板型和版本放置，如 `/目录/esp32-demo/2.10.0.bin`。请勿把合并镜像、分区包或私有下载凭据放在此路径。设备 OTA 沿用匿名 MAC 上报，版本回报仅供运维参考。

使用登录态和设备批量更新权限发送 `POST /api/device/firmware`。以下示例时间按服务端时区，提交前换成实际设备、板型、目标版本和时间。一次至多 200 台，必须全部属于本人，板型区分大小写。存在重复、板型不匹配、时间窗重叠或最后一批无可用时间时整批拒绝。

```json
{
  "deviceIds": ["02:22:33:44:55:66", "02:22:33:44:55:67"],
  "board": "esp32-demo",
  "version": "2.10.0",
  "startsAt": "2030-01-01 01:00:00",
  "endsAt": "2030-01-01 02:00:00",
  "batchSize": 1,
  "intervalMinutes": 15
}
```

设备上报 `POST /api/device/ota` 时按列表顺序放行，示例两批分别从 01:00 和 01:15 开放，02:00 起均停止。只接受三段数字版本且目标版本必须更高。下发失败可在窗口内再次请求。通过 `GET /api/device/{deviceId}/firmware` 查看最近 100 条排期。offeredAt 为首次向 OTA 响应写入固件的时间，reportedAt 为之后首次收到目标版本的时间，缺报时保持空值。解绑删除关联记录。未实现客户端下载失败原因上报和手工撤回。

## 07 设备截图

使用支持 [self.screen.snapshot](https://github.com/78/xiaozhi-esp32/blob/main/main/mcp_tools.cc) 且开启 LVGL 截图的在线设备。配置 server 的外部地址使设备能访问，生产环境使用 HTTPS 并在反向代理中屏蔽截图回调查询参数。两进程共用 Redis。

1. 登录后用设备更新权限调用 `POST /api/device/{deviceId}/screenshots`，取 data 里的请求编号。每台设备 5 秒内最多请求一次。
2. 持有会话的 dialogue 经 MCP 向设备发送带独立票据的上传地址。设备向 `POST /api/device/screenshot-upload?ticket=...` 回传 multipart 的 file 字段。票据 60 秒内有效，成功后不可重用，只接收 1 MiB 以内的 JPEG。
3. 请求人凭登录态和设备列表权限轮询 `GET /api/device/{deviceId}/screenshots/{请求编号}`。成功时直接返回 JPEG，Redis 留存 60 秒。未到达、已过期或无结果为 404。建议最多轮询 60 秒，超时检查在线状态、MCP 能力和设备回连地址。读写均不允许管理员绕过归属检查。

## 08 主题资源

按上游 [assets 分区格式](https://github.com/78/xiaozhi-esp32/blob/main/docs/custom-assets.md) 和 [打包工具](https://github.com/78/xiaozhi-esp32/blob/main/scripts/spiffs_assets/spiffs_assets_gen.py) 生成二进制镜像。环境需 Python 3 和 Pillow。输入已编译的 ESP-SR 唤醒词模型包、LVGL 二进制字体和 PNG/GIF 表情目录。以固件表情名作为文件名，如 happy.png。请按目标板的分区表指定容量。输出文件必须尚不存在。

```bash
python3 scripts/build_device_assets.py --srmodels srmodels.bin --font font.bin \
  --emoji-dir emoji --capacity 2097152 --output assets.bin
```

不训练唤醒词或转换 TTF。生成后先在备机验证分区兼容性和表情显示。

## 验证留痕

2026-12-29 在隔离 MySQL 上完成 Flyway V94。使用 JUnit Platform Console 分别执行下列测试，Maven 复跑方式如下。

- `mvn -pl xiaozhi-service -am -Dtest=FirmwareServiceTest,FirmwareDatabaseTest -Dsurefire.failIfNoSpecifiedTests=false test`。3 项通过。数据库测试需将 XIAOZHI_FIRMWARE_TEST_URL、XIAOZHI_FIRMWARE_TEST_USERNAME、XIAOZHI_FIRMWARE_TEST_PASSWORD 指向已迁移的隔离库，未设置 URL 跳过；2026-12-29 在隔离 xiaozhi 库配置后复跑通过。用例以事务回滚，验证版本比较、批次边界、可信源、越权、板型、重叠、下发和回报。
- `mvn -pl xiaozhi-server -am -Dtest=ScreenshotControllerTest -Dsurefire.failIfNoSpecifiedTests=false test`。模拟 Redis 的 1 项通过，覆盖伪造图片、重复票据、跨设备和跨账号读取。
- `python3 -B -m unittest discover -s scripts -p 'test_device_assets.py'`。2 项通过，验证索引、偏移、校验值、表情宽高、分区容量和重复命名。

未向真实设备下发固件、发起截图或烧录资源，仍需 ESP32 真机验收。接口侧无新增网页页面。
