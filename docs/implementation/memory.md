# Web 聊天长期记忆与知识库

## 执行记录

- 2026-12-29 14:21（北京时间）核查了 WebChatAppService、TextChatService、MessageServiceImpl 与 V83。确认 Web 会话已绑定登录账号，消息在完整回合结束后才入库，设备账号无法区分发言人。
- 14:22 选择用消息标记保留用户主动要求记住的事实，关系从有效原文实时计算。按账号和角色隔离，避免删除后还要异步清理图谱副本。仅向 Web 文本聊天提供个人资料。
- 14:24 主进程在独立 MySQL 8.4 空库运行 FlywayMigrationGuardTest，含 V92 的 41 次迁移成功，两个校验通过。V92 修改消息表并建立复合索引，大表升级请预留建索引时间。
- 14:26 增加知识管理抽屉和文档解析。复用 system:chat 和 system:chat:api:stream 权限，所有接口通过角色归属检查并按登录账号及角色限制 SQL。
- 14:27 前端定向 Vitest 通过 1 项，覆盖长 ID、上传、删除、人物关系展示。14:28 定向 ESLint 通过。14:29 首轮类型检查发现 Array.at 与目标版本不符，已改为下标。
- 14:28 第一轮后端回归中 ChatKnowledgeServiceTest 4 项、KnowledgeDocumentReaderTest 3 项、TextChatAndVisionServiceTest 5 项通过。随后增加 Web 用量、续接角色校验和 MySQL 集成用例，后续结果见主记录。

## 使用与验收

1. 管理后台启动后由 Flyway 执行 V92。进入网页聊天，选择角色，在右上方点击书本图标打开“记忆与知识库”。
2. 发送单行消息 `记住：小红是我的姐姐`，或 `记住:我喜欢乌龙茶`。角色成功回复并写入消息后重新打开抽屉，可查看事实及人物关系。只有主动标记的用户消息可召回，正文最多 240 字。旧数据不回填。
3. 用同一角色新建对话，询问“我的姐姐叫什么”。换一个角色或登录账号，资料列表应为空。取消记忆保留原聊天记录，删除原消息或会话也会使该事实和关系退出召回。历史对话及其摘要已有的文字不会被追溯擦除。
4. 点击“导入文档”上传测试资料，例如包含“仓库门禁支持蓝牙开锁”的 TXT。另开新会话询问“仓库门禁如何开锁”，核对回答。删除该文档后，在新的空会话中复测。模型可能凭自身知识作答，精确验证用单测检查实际 Prompt。
5. 仅导入可以发给所选模型的资料。每个账号每个角色最多 16 个文件，每份不超过 1 MiB，提取纯文本不超过 48 KiB。支持可提取文字的未加密 PDF（最多 20 页、49,152 个字形，每个服务实例最多同时解析 2 份）、DOCX 正文（前 128 个压缩条目内，累计解压至正文不超过 2 MiB）和 UTF-8 TXT、Markdown、CSV。

## 接口

以 `/api/memory/{roleId}` 为前缀，需登录。角色参数使用真实角色 ID。

|请求|行为|
|---|---|
|GET /facts|按消息 ID 倒序列出 100 条，传 before 获取更早页，edge 包含起点、关系、终点|
|DELETE /facts/{messageId}|取消长期记忆标记，返回影响行数|
|POST /documents|使用 multipart/form-data，文件字段名 file|
|GET /documents|返回文档标识与名称，不返回正文|
|DELETE /documents/{documentId}|物理删除该账号该角色的文档|

## 范围与限制

- 16 长期记忆采用用户显式指令，从最近 100 条中按问题匹配度和时间选至多 4 条。没有模型自动挖掘隐私信息。
- 17 将独立登录账号视为成员。共用账号无法分辨不同发言者。设备通道没有接入个人知识库，待声纹能提供可信成员身份后再联调。
- 18 关系图按“甲是乙的姐姐”“乙的姐姐是甲”等固定中文句型抽取，界面展示有向关系。仅支持预定义亲属、朋友、同事、老师等一跳关系。
- 19 以中文连续双字、英文和数字关键词匹配，文档按 360 字分段，相邻重叠 40 字，最多取 3 段。当前仅文本检索，不支持 OCR、向量索引和图文表格重建。材料仅加到本轮用户提示副本，不直接写回历史。模型选择是否引用以及输出准确性需要真实模型验证。

## Web 对话用量与时延

20 的 Web 部分复用 TextChatService 取得的 Usage。首字耗时由开始调用模型到收到首个正文 token 计算，排除文档检索、视觉预处理与思考 token。WebChatConvert 只向最终助手消息写入 totalTokens 和 firstTokenMs。供应商未上报有效用量时保留空值。V95 负责新增统计列。

## 复测命令

```bash
mvn -Dtest=ChatKnowledgeServiceTest,ChatKnowledgeDatabaseTest,KnowledgeDocumentReaderTest,TextChatAndVisionServiceTest,WebChatAppServiceTest -Dsurefire.failIfNoSpecifiedTests=false test
cd web
npm run test:run -- src/components/chat/__tests__/ChatKnowledge.test.ts --maxWorkers=1
```

ChatKnowledgeDatabaseTest 需要已执行迁移且含初始账号的独立测试库，配置 XIAOZHI_KNOWLEDGE_TEST_URL、XIAOZHI_KNOWLEDGE_TEST_USERNAME、XIAOZHI_KNOWLEDGE_TEST_PASSWORD。测试写入临时角色、消息和文档，事务结束回滚。未配置 URL 时此用例跳过；2026-12-29 在隔离 xiaozhi 库执行 Flyway 全部 42 个迁移后复跑通过。
