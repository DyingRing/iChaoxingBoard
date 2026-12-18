# 学习通能力调研笔记

> 目的：只学习协议、接口、页面结构与可靠性策略；不直接复制不兼容授权或与本项目许可证冲突的代码。所有 endpoint 在落地前必须用真实响应样本验证并记录到本文件。

## 当前已有实现（基线）

- `server/src/chaoxing/client.ts`：OkHttp/Node HTTP 客户端、Cookie、扫码登录、课程列表、作业/考试、章节、课表、活动、通知、图片下载。
- `server/src/chaoxing/parsers.ts`：课程/章节/作业/考试/课表解析。
- `server/src/chaoxing/fontDecoder.ts` + `data/font_map_table.json`：TrueType 字形哈希字体解密（来源：chaoxing-fanya 公开表，思路参考 SocialSisterYi / Samueli924）。
- `server/src/services/automation.ts` / `exam.ts`：章节任务、测验、逐题作业、考试。
- `server/src/services/ai/*`：OpenAI 兼容、多模态图片题、复查、trace。

## 近期活跃仓库（2026-12 调研）

### 1. CN-MRZZJ/bistu-chaoxing-skill

- 类型：Python 独立学习通 API 客户端。
- 已确认能力：课程列表（当前学期/全部学期）、作业状态、批量互评、agenda、活动、考试、资料、章节。
- 值得学习：
  - 学期/课程上下文选择；
  - `agenda` 聚合未交/待重做/待互评作业、活动、考试；
  - 批量互评的干跑与按课程过滤；
  - 待办时间统一按北京时间。
- 落地候选：学期选择、agenda 聚合接口、互评状态字段（互评功能需用户明确启用）。

### 2. Han-maker-wp/chaoxing-mcp

- 类型：单文件 Python MCP，HTTP 直连。
- 已确认能力：AES 登录逆向、课程/作业查询、Cookie 落盘、自动重登。
- 值得学习：
  - 手机号/密码 AES 加密参数组织；
  - 作业列表亚秒级查询的请求精简方式；
  - Cookie 持久化与失效自动重登策略。
- 落地候选：对照现有 `client.ts` 的加密登录参数与重登逻辑。

### 3. unraous/uxuescript

- 类型：Rust + Tauri 2 + Vue 3 桌面客户端（528 stars）。
- 已确认能力：视频/音频/PDF/章节测验自动推进、互动题处理、AI 单选/多选/判断/填空/简答/连线、失败批次重试、限流退避、作业只暂存不自动提交（明确产品策略）。
- 值得学习：
  - 任务推进状态机与失败批次恢复；
  - 以限流退避替代硬重试；
  - 作业“只暂存，提交由用户确认”的 UX 闸门。
- 落地候选：AI 批次重试、限流降级、提交确认策略对齐。

### 4. qintaiyang/PassChaoxing

- 类型：手机端逆向资料，README 声称 570+ API、20+ 加密算法。
- 注意：非完整可维护客户端，作为协议索引和交叉验证来源；不盲抄混淆/签名代码。
- 值得学习：移动端登录/加密参数索引、手机页面接口线索。

### 5. suyu-ops/chaoxing-question-exporter

- 类型：单文件 2 万行用户脚本 + 1k+ 断言测试。
- 已确认能力：作业/考试/章节测验/随堂练习/iframe/手机端题目提取；单选、多选、判断、填空、简答、完形、配伍/连线、阅读、共用选项、选词填空、排序、编程题题干；字体解密与五种导出格式。
- 值得学习：
  - 最新 `.TiMu.newTiMu` / `.Zy_TItle` 等页面结构；
  - 题目类型归一化与答案格式归一；
  - 字体解密与测试驱动页面解析；
  - iframe 嵌套解析。
- 落地候选：作业/考试整卷后台接口、已批阅详情解析、题型规范化、解析回归样例。

### 6. huxuezha/chaoxing-toolkit

- 类型：Python 课程自动化流水线（章节测验 + 视频进度上报）。
- 已确认能力：状态追踪、限流自动降速、服务端 `isPassed` 复核、断点续跑。
- 值得学习：不要只看本地日志成功，必须复核服务端状态字段；任务跨章节/跨课程调度与断点续跑。
- 落地候选：自动化状态复核、重试退避、断点恢复。

### 7. szdjf/xxt_auto

- 类型：Android 原生壳 + TypeScript 注入脚本，Kotlin + Compose。
- 已确认能力：原生壳登录、页面注入采集、视频倍速、AI 答题、视觉题、提交确认闸门。
- 值得学习：注入脚本与壳解耦、提交确认闸门、作业页面提示。
- 对照结论：本项目坚持 Node 后端内嵌，不采用原生业务壳；仅借用页面注入与确认策略思路。

### 8. YZH0831/xuexitong-auto-study

- 类型：Python Playwright 自动化 + 四级答题链路。
- 已确认能力：视频/音频/文档/测验、字体混淆解码、掉线自愈。
- 值得学习：浏览器真实会话作为最后兜底通道；字体解码与掉线恢复。
- 落地候选：移动端/复杂页面的 WebView 交互兜底，失败重试状态机。

## 调研结论（下一步实现优先级）

1. 先完成 v2 基础架构、响应式 UI、Node 24 运行时（不混淆功能重构与协议改动）。
2. 解析与协议层补充：学期/课程上下文、整卷后台接口、已批阅详情、iframe/手机端解析、题型归一。
3. 自动化可靠性：服务端状态复核、失败批次重试、限流退避、提交确认闸门。
4. 新功能（互评、导出、签到）单独立项，先确认产品边界和账号授权，再进入实现。
5. 每个能力落地必须补充：无账号单测 fixture、解析快照、失败回退说明、来源注释与许可证核对。

## 待办

- [ ] 为每个候选能力记录具体 endpoint / 参数 / 页面 HTML 路径与测试样本。
- [ ] 对照上述仓库更新 `client.ts` / `parsers.ts` 中的旧 endpoint 和淘汰字段。
- [ ] 建立 `server/src/tests/fixtures/` 脱敏 HTML 样本库。


## 已落地（v2 Phase 4 第一批）

- 统一题型分类：`server/src/chaoxing/parsers.ts#classifyQuestionType`，支持单选/多选/判断/填空/简答/论述/名词解释/计算/程序/材料分析等标签与 type code；测验、考试、逐题作业共用。
- 独立逐题作业：`parseHomeworkPage` 支持 `completion` / `shortanswer`，不强制要求选项；`processHomework`、`checkHomeworkDraft`、`submitHomeworkDraft` 使用 `isValidHomeworkAnswer` 校验文本答案；`normalizeAnswer` 对文本题透传。
- 测试：`server/src/tests/automation.test.ts` 新增题型同义词与填空/简答 fixture，当前 27/27 通过。


## 已落地（v2 Phase 4 第二批）

- 新增 `server/src/services/agenda.ts#buildAgenda`：按北京时间将有效未完成任务分为 overdue / today / upcoming(未来 N 天) / unscheduled；过滤已完成、忽略和 inactive；计数与排序稳定。
- 新增 `GET /api/agenda?days=7&courseId=`（`server/src/api/routes/agenda.ts`），供前端后续日程/今日聚合调用。
- 新增 `server/src/tests/agenda.test.ts` fixture；当前测试 28/28。


## 已落地（v2 Phase 4 第三批）

- 新增 `server/src/chaoxing/retry.ts`：
  - `parseRetryAfter` 支持秒数与 HTTP 日期，统一限制上限；
  - `retryDelayMs` 指数退避 + 抖动，429 加倍；
  - `isRetryableMethod`：GET/HEAD 默认可重试，POST 默认一次，显式 `retry` 可覆盖。
- `ChaoxingClient.request`：429/503 读取 `Retry-After`，限流时提高最小请求间隔，成功后逐步恢复；登录与扫码状态 POST 显式 `retry: true`，作业/考试提交等 POST 默认不自动重试。
- 新增 `server/src/tests/retry.test.ts` 3 条测试；当前 31/31 通过。

- 交叉核对 `chaoxing-question-exporter` 的题型识别说明：补记“具体题型优先于宽泛题型”，并将“不定项选择题”归入多选类，测试覆盖。


## 已落地（v2 Phase 4 第四批）

- 交叉核对 `chaoxing-question-exporter` 的新版章节测验结构：题目位于 `.aiArea > .TiMu.newTiMu`，可能无 `.singleQuesId`，题型标题在 `.newTestType`。
- `parseQuizQuestions` 增加无 `.singleQuesId` 时回退到含 `.Zy_TItle` 的 `.TiMu`；题型优先读取题目标签，其次所在 `.aiArea` 的 `.newTestType`，最后 type code。
- 新增 fixture 测试；当前 33/33 通过。
