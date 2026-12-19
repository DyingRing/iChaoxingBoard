# 学习通开源调研落地施工清单（2026-12-19）

> 对应报告：`docs/OPEN_SOURCE_CHAOXING_RESEARCH_2026-12-19.md`
> 基线：`main` @ `369d2dd`（已合并 PR #2 / `57671ee` 并包含调研报告）
> 约束：不引入外部仓库源码拷贝；仅按报告中的公开协议/选择器/思路自行实现。默认自动化不自动发讨论/不自动签人脸或验证码。

## 阶段状态

- [x] 0. 对齐 `origin/main`，保留调研报告提交 `369d2dd`
- [x] P0-1 视频页弹题/反爬/回执闭环
  - [x] `server/src/services/videoPageRuntime.ts`：选择器、反爬检测、题目提取、页面状态脚本、DOM 答题脚本
  - [x] `browserVideo.ts`：注入 background shield、检测 quiz/annotation/antispider、AI 回调、回执/超时/人工
  - [x] `androidVideo.ts` + Android API `/quiz` + `VideoBackgroundPlayer`/`study-video-player.js` 弹题/反爬
  - [x] 单测 + fixture
- [x] P0-2 任务点语义
  - [x] `ChapterJob` 增加 `job/property/resourceType`，`parseChapterCards` 支持 `job=false`、`book/insertbook`、`discussion/bbs/topic`
  - [x] `automation.ts` 跳过非任务点，新增 `processBook`/`processDiscussion`
  - [x] parser/automation 测试
- [x] P0-3 题目与 AI
  - [x] `AiQuestionType` 扩展 `matching/ordering/reading/cloze`；`AiQuestion` 增加 `subQuestions/source/confidence/explanation/validation`
  - [x] `classifyQuestionType` 与 `parseQuizQuestions` 复合题元数据（保留现有表单扁平提交兼容）
  - [x] `answerQuestion` 多次采样投票（单选/多选/判断/填空），低置信/冲突返回空
  - [x] `answer_memory` SQLite 表 + 服务：仅保存平台/人工确认答案；可选命中
  - [x] 测试
- [x] P1-1 direct 能力与检查点
  - [x] `isdrag` 参数化，`enableFastForward`/`enableFastSubmit` 探测；无明确允许保持连续上报
  - [x] 视频检查点表 `video_checkpoints` + 读写，恢复取服务端 playTime 与本地较小值
  - [x] annotation/quiz 预检，有互动题优先页面路径；direct 失败原因入日志
- [x] P1-2 跨 iframe/代次
  - [x] 页面脚本加真实后台检测/`pause` 保护/反爬停手/iframe `postMessage` 状态总线；`browserVideo` 读取顶层总线并过滤 15 分钟外旧状态
- [x] P1-3 账号租约与 Android 保护
  - [x] `account_leases` SQLite 租约（同账号串行/不同账号并发接口），带 TTL/续期/测试（服务与测试已提供）
  - [x] Android 低电量/充电状态限制并发（<=15% 非充电降为 1，上限保持 2）
- [x] P2 可选模块
  - [x] `server/src/services/checkin.ts`：签到活动解析/二维码/位置/人脸标记为需人工确认，不自动提交
  - [x] `server/src/services/questionBank.ts`：本地题库 JSON 导入导出、归一化、匹配/字母重映射
  - [x] `server/src/services/examPaper.ts`：整卷预览/逐题答案提取与主观/未支持题型分类
  - [x] 上述模块测试
- [x] 验证（63/63、Kotlin、Release APK v2 签名通过）
  - [x] `npm run check` 全通过（63/63）
  - [x] Kotlin 编译 + Release APK 构建 + v2 签名
  - [x] `git diff --check`，提交并推送 `origin/main`（`7ae25a8`）

> 当前状态：全部工程模块已实现并推送 `origin/main`（commit `7ae25a8`）；63/63 测试、Kotlin/Android Release APK v2 签名通过。真机与真账号行为仍需手工验收（当前无 adb 设备/模拟器）。

## 验收口径

- 弹题出现时不自动通过/不自动切节；有 AI 答案才提交，无答案/反爬/验证码返回 `manual`；`/multimedia/log` 无 `isPassed:true` 不当通过。
- `job=false` 不发上报；`insertbook` 走 `/mooc-ans/job/book`；讨论默认人工。
- AI 多采样冲突返回空；答案记忆只写显式确认的正确答案；复合题保存 `subQuestions` 元数据且不破坏现有表单扁平提交。
- `enableFastForward` 未允许不发 `isdrag=4`；检查点只前进不回退；direct 遇互动题优先页面路径。
- 账号租约同账号互斥、租约过期可回收；Android 低电不堆隐藏 WebView。
- 现有 52 项测试保持通过，新增测试覆盖上述边界。
