# 学习通开源刷课仓库调研与课序整合建议

- 调研日期：2026-12-19（Asia/Shanghai）
- 调研对象：GitHub 上公开的学习通/超星自动学习、刷课、答题、题目提取、签到相关仓库
- 对照基线：当前课序仓库 `OpenWTU/iChaoxingBoard`，`feat/android-background-video` 分支，commit `4d0f4bb`
- 证据来源：GitHub 当前搜索结果 + GitHub API 仓库元数据 + 2026-12-19 当天 `git clone --depth 1` 的真实源码/文档 + 仓库自带测试夹具（fixtures）
- 重要边界：**没有真实学习通账号，没有在真实课程页面执行刷课/提交**。报告中的“最新页面适配”是相对于这些仓库 2026-12 的代码、文档、fixture 和 changelog；不能替代真机/真账号验证。

> 引用约定：外部仓库用 `仓库@commit 文件:行号`，其中仓库链接见文末；当前课序用相对仓库根的路径。行号来自本次浅克隆的快照。

---

## 1. 结论摘要

1. **课序的协议层已经跟上了主流方向，但页面内闭环仍明显弱于最新油猴脚本。**  
   课序已有 fanya 风格 direct 协议、403 重试、全局限速、跨章节并发、Android 隐藏 WebView、token/nonce 桥接和取消联动（见 `server/src/services/directVideo.ts`、`videoScheduler.ts`、`android/app/src/main/assets/study-video-player.js`）。  
   但当前 `server/src/services` 与 Android 注入脚本中**没有视频中途弹题处理、播放页自动下一节、反爬/异常页主动停手**；这是最新学习通视频页最需要补的缺口（当前 grep 不到 `videoquiz`、`#videoquiz-submit`、`antispider`、`jobFinishTip` 等实现）。

2. **最值得借鉴的三个仓库**：
   - **uXueScript**（Rust/Tauri，GPL-3.0，535★）：最新页面适配完整度最高的一组，尤其是 `injected/chaoxing/selectors.js`、`course/chapter/tasks/interactive.js`、`validationUrl2` 互动题验证、`#videoquiz-submit/#videoquiz-continue`、`.ans-videoannotation .continueLearn`。
   - **CxStudy**（Python，Apache-2.0）：真实账号验收过的协议细节最值钱：单包/心跳回退、`enableFastForward`、`job/document` 与电子书、`job=false` 非任务点识别、同账号串行/跨账号并发、CDP 播放与检查点。
   - **suyu-ops/学习通题目导出**（GPL-3.0）与 **D3821 题库脚本**：题型分区、复合题 `subQuestions`、作业/考试/随堂/iframe 多结构提取、题库匹配和回填自检，适合补课序的题目解析与 AI 输入规范。

3. **不建议照搬的实现**：
   - `SuperAutoStudy` 的 Java 线程池队列（无持久队列/租约，异常不自动重入，AI 侧还有明显的空答案/兜底逻辑缺陷）；只借协议探测、字体哈希和任务卡分类。
   - `Fanxiaoyao66/chaoxing-auto-study`、`DaRin1403/xuexitong-autostudy` 的“随机点第一个选项/故意答错”式弹题逻辑；前者无 License，后者 MIT 可借代码但实现存在“正确率=填选成功率”的统计误导与误判风险。
   - `huanweide/...-helper` 的源码目录**并不等于**学习通适配源码：构建只产出智慧树脚本，学习通功能在 `dist/rei-course-assistant.user.js` 里；集成前必须核对源码和产物，不能把 `src` 当成学习通新适配器。
   - `chaolucky18`、`Fanxiaoyao66`、`D3821` 等仓库没有 LICENSE 文件；不能直接复制其代码进 GPL-3.0 课序。

4. **最短收益路线**（建议按顺序）：
   - **P0-1**：视频页内弹题 + 反爬页停手 + 真实回执校验（先补 browser/Android WebView，direct 仍作为无互动题时的快路径）。
   - **P0-2**：把任务点 `attachment.job=false`、`insertbook`、BBS/讨论等类型纳入 `parseChapterCards`/`automation.ts`，避免把非任务点当任务或漏掉电子书/讨论。
   - **P0-3**：扩展 AI 作答层为可校验的结构化输出（`subQuestions`、题型、来源、置信度、回读校验；多次采样一致性投票），并把“填选成功率”与“真实通过率”区分。
   - **P1**：视频位置检查点、`isdrag=4`/`enableFastForward` 能力探测、跨域/iframe 的 `postMessage` 回执、每账号串行租约（未来多账号时）。
   - **P2**：课堂签到/位置/二维码、题库导入导出、独立考试中心的整卷 API 提取；先在课序中做可选模块，不改变默认安全模式。

---

## 2. 调研方法与仓库筛选

### 2.1 搜索方式

- 通过 GitHub 仓库搜索/代码搜索结果与 GitHub API，关键词覆盖：
  - `学习通 刷课`、`超星 刷课`、`xuexitong auto study`、`chaoxing auto study`
  - `学习通 油猴 脚本`、`xuexitong 弹题 防挂机`、`chaoxing auto answer`
  - `学习通 题目导出`、`学习通 AI 答题`、`PassChaoxing`、`Superstar-checkin`
- 搜索结果中优先选取：
  1. 2026 年仍有 push；
  2. 明确提到新版页面/视频弹题/弹窗/字体混淆/题库/协议；
  3. Star 或近期更新反映的实际使用价值；
  4. 能获得可核验源码与文档。

### 2.2 精读仓库

以下 12 个仓库都用 `git clone --depth 1 --single-branch` 拉到 `/tmp/gh-research`，阅读了 README/主要文档与核心源码关键路径；另补拉 `Samueli924/chaoxing`（GPL-3.0，协议基线）。  
“精读”不等于逐行读完全部 CSS/UI/压缩产物/全部单测；各节最后列出未覆盖边界。

| 仓库 | commit | 语言/许可 | 主定位 |
| --- | --- | --- | --- |
| `unraous/uxuescript` | `55e678d` | Rust/Tauri/Vue，GPL-3.0 | 桌面客户端 + 多脚本入口 + AI |
| `DaRin1403/xuexitong-autostudy` | `12ae23c` | JS 油猴，MIT | 新课页/弹题/字体/AI/拟人化 |
| `Fanxiaoyao66/chaoxing-auto-study` | `ebdae1f` | JS 控制台，无 LICENSE | 轻量弹题/防挂机/自动切节 |
| `shengyuxiang666999/chaoxing-auto-study` | `ba3c056` | JS 油猴，MIT | 后台播放盾 + 自动下一节 |
| `wjrmnc/chaoxing-auto-study` | `804759d` | Python + Playwright，CC BY-NC-SA 4.0 | 任务点/视频弹题/AI 自洽投票 |
| `inkborne/cxstudy` | `f5b78ab` | Python/Qt，Apache-2.0 | 多账号桌面端、协议/CDP/题库 |
| `huof2034/xxtplay` | `edba906` | TypeScript 油猴，MIT | 队列、真实回执、答题/考试门禁 |
| `huanweide/zhihuishu-yuketang-xuexitong-helper` | `f425012` | JS 油猴，MIT | 智慧树/学习通/雨课堂；有双产物 |
| `chaolucky18/xuexitongScript` | `4faf6b6` | JS，无 LICENSE | 经典 V3 + DeepSeek 控制台 |
| `Dainoar/SuperAutoStudy` | `e3297c2` | Java/Spring，Apache-2.0 | 云端协议/任务队列/题库 |
| `suyu-ops/chaoxing-question-exporter` | `4cbdf32` | 单文件 JS userscript，GPL-3.0 | 全题型提取/题库/导出 |
| `D3821/chaoxing-auto-answer-script` | `9ddf6fa` | JS，无 LICENSE | 题库服务 + AI 多厂商答题 |
| `Samueli924/chaoxing` | `f4c9b39` | Python，GPL-3.0 | 高星协议基线（补充对照） |

### 2.3 只做元数据/清单核验的周边仓库

这些仓库没有像上表一样逐文件精读，只核对了 GitHub 元数据、简介和定位，用于全景与后续候选：

| 仓库 | Star | 最近 push | 语言 | 备注 |
| --- | ---: | --- | --- | --- |
| `chaolucky18/xuexitongScript` | 4670 | 2026-12-07 | JS | 高星经典脚本，V3/DeepSeek 控制台已精读 |
| `Dainoar/SuperAutoStudy` | 911 | 2026-07-14 | Java | 云端协议参考，已精读 |
| `Levitans/XueXiTongAutoFlush` | 116 | 2022-08-09 | Python | 已归档，Selenium 时代参考 |
| `lyj0309/chaoxing-xuexitong-autoflush` | 106 | 2022-06-16 | JS | 已归档，协议发包时代参考 |
| `RainySY/chaoxing-xuexitong-autoflush` | 73 | 2020-03-24 | — | 早期协议实现，参考价值有限 |
| `wjrmnc/chaoxing-auto-study` | 36 | 2026-12-16 | Python | 已精读 |
| `liixnglinb/Superstar-checkin` | 30 | 2026-12-18 | — | Android 签到助手，位置/二维码/多账号；未精读 |
| `huanweide/...-helper` | 23 | 2026-12-17 | JS | 已精读（特别注意构建产物分裂） |
| `qintaiyang/PassChaoxing` | 19 | 2026-04-29 | Java | 手机端逆向参考；未精读 |
| `suyu-ops/chaoxing-question-exporter` | 13 | 2026-12-18 | HTML/JS | 已精读 |
| `wwww-start/u-welearn` | 6 | 2026-12-17 | JS | 多平台助手；未精读 |
| `Fanxiaoyao66/chaoxing-auto-study` | 4 | 2026-07-09 | JS | 已精读 |
| `hb-degithub/kedaibiao` | 3 | 2026-12-16 | Python | 多平台作业/课程框架 AGPL-3.0；未精读 |
| `jiuyuan233/cx-auto` | 1 | 2026-12-18 | Python | GitHub Actions 型；未精读 |
| `inkborne/cxstudy` | 1 | 2026-12-18 | Python | 已精读 |
| `huof2034/xxtplay` | 0 | 2026-11-01 | TS | 已精读 |
| `shengyuxiang666999/...` | 0 | 2026-12-18 | JS | 已精读 |
| `D3821/...` | 0 | 2026-12-03 | JS | 已精读 |
| `niumode1/chaoxing-auto-answer` | 0 | 2026-10-30 | JS | AI 自动答题油猴；未精读 |
| `qvq9999/xxt-study` | 0 | 2026-11-03 | Kotlin | Android Compose 一键刷课；未精读 |
| `jialuo999/xxt_study` | 0 | 2026-10-25 | TS | 视频学习页面导航；未精读 |
| `wei6933/chaoxing-auto-study` | 0 | 2026-12-16 | JS | PPT/quiz save-only skill；未精读 |
| `YUYJYJ/chaoxing-auto-study` | 0 | 2026-11-30 | Python | 基于 Samueli924 的任务点工具；未精读 |
| `EOOrte/chaoxing-auto-study` | — | 搜索快照显示，但 API 2026-12-19 返回 404 | JS | 可能已删除/改名，不纳入精读 |

> 说明：搜索结果中还出现 `zhihuishu-yuketang-xuexitong-helper` 等“多平台”仓库；**多平台仓库中非学习通部分不作为学习通最新页面的证据**。

---

## 3. 逐仓库技术画像

### 3.1 uXueScript（`unraous/uxuescript@55e678d`，GPL-3.0，535★）

**架构与调度**

- Rust/Tauri 2 桌面壳 + Vue 3 前端；Rust 负责配置、字体字形解码、模型调用，WebView 负责课程页执行。README 说明桌面端 57 个 Rust 文件、41 个注入脚本、53 个 Vue/TS 文件。
- 注入脚本按 URL 分类加载（`src-tauri/src/app/url.rs:15-42`、`src-tauri/src/app/script.rs:20-26`）；章节通过 `.posCatalog_select` / `.orangeNew` 进入，任务卡通过 `.ans-job-finished` 跳过（`injected/chaoxing/selectors.js:87-93,162-179`，`injected/chaoxing/course/chapters.js:27-52`）。

**最新页面适配（最有价值的发现）**

- 视频选择器定义在 `injected/chaoxing/selectors.js:98-104`：
  - `.ans-videoannotation .continueLearn`
  - `.ans-videoquiz`
  - `.ans-videoquiz-opt`
  - `#videoquiz-submit`
  - `#videoquiz-continue`
- 视频任务读取 `timeline`、`quizDatas`、`annotationDatas`、`validationUrl2`（`injected/chaoxing/course/chapter/tasks/video.js:36-39`），不只是轮询 `<video>`。
- 互动题不是“点第一个答案”：`injected/chaoxing/course/chapter/tasks/interactive.js:46-160` 按选项数量从多到少生成候选，逐一提交到页面提供的 `validationUrl2`，首次 `isRight` 才停止；无论答对与否都尝试最多候选。这比 2026 年多数脚本“盲选首项”更完整。
- `injected/chaoxing/course/chapter/tasks/timeline.js:45` 明确从页面组件读取 `validationUrl2`。
- 连线/匹配题有独立 `injected/chaoxing/questions/matching.js`，且测试 `tests/scripts/questions.test.js:313-350` 验证按显示标签映射后点击。

**答题与 AI**

- 题库/答题结构支持共享选项、材料、空数（`folio.js`），Rust 用 TTF 字形哈希还原（`src-tauri/src/core/quiz/typr.rs`、`mapper.rs`、`table.json`）；Rust 模型请求可看 `src-tauri/src/core/quiz/llm/batch.rs` 与 `prompt.rs`。
- 批次失败只重试失败批次（`batch.rs:153-164`）；429 时串行化（`pool.rs:67-95`）；格式错误重试；未知题型停止提交；作业只 `saveWork`，考试区分预览/翻页（`quiz.js:128-162`、`work.js:24-51`、`paged.js:91-101`、`task.rs:136-180`）。
- 试题答案与试卷题量的一致性保护比单纯 AI 生成更强。

**局限**

- 依赖 Tauri WebView + Rust 后端，不能直接作为课序 Node 公共库；但 `injected/` 的选择器和互动题流程是可移植的。
- 仍有考试倒计时/人机共管限制；README 明说自动答题不保证正确率，部分考试题型/状态不覆盖。
- 未在本次调研中运行桌面端或真账号验证。

### 3.2 CxStudy（`inkborne/cxstudy@f5b78ab`，Apache-2.0）

**协议与真实回执（最值得课序复制“设计”而非代码）**

- README 明确总结真账号验收路径（`README.md:304-307`）：
  - 视频时长：`mooc1.chaoxing.com/ananas/status/{objectid}?k={fid}&flag=normal` → `{"duration":134,"dtoken":"…"}`，必须带 Referer；否则 403。
  - 视频上报：`multimedia/log/a/{cpi}/{dtoken}`，第一段是 `cpi` 不是 userid；`enc` MD5 公式为 `[{clazz}][{uid}][{jobid}][{objectId}][{pt_ms}][d_yHJ!$pdA~5][{dur_ms}][0_{dur}]`。
  - `otherInfo` 示例包含 `nodeId_{kid}-cpi_{cpi}-rt_d-ds_1-ff_1-be_0_0-vt_1-v_6-enc_{att_enc}`；单包是否成功只看 `isPassed`。
  - **单包策略**：`enableFastForward=1` 的课时实测可单包完成；`enableFastForward=0` 即使页面拖到末尾，最终包仍可能被拒绝并保留 `job`，必须连续播放（`README.md:305,314-317`）。
  - CxStudy 还记录 `single_packet`、`heartbeat_fallback` 配置（`README.md:414-415`），`speed.single_packet=1` 时只发一条最终进度；单包失败后默认回退真实播放器，而不是继续伪造。
  - 文档/PPT 走 `mooc-ans/job/document?jobid=&knowledgeid=&courseid=&clazzid=&jtoken=`，用附件中的 `jtoken`；用 `multimedia/log` 发文档会 200 但不记账；`attachment.job=false` 是非任务点附件（`README.md:307,339-343`）。
- 代码侧：`app/engines/chaoxing_api.py:832-858` 对 media 上报字段/警告有详细实现；`app/engines/study.py:701-997` 处理任务运行、视频 `_do_media`（逐步推进、失败转页面）、文档与 `_confirm_remote` 回查；`report_media`/`report_doc_read`/`report_book_read` 方法在 `chaoxing_api.py:796-918`。

**并发、账号与断点**

- `scheduler.py:93-107,280-316`：多账号线程池 `max_concurrency` 1–8；**同账号任务串行，不同账号并发**；页面执行器全局单槽（`page_runner.py:764-794,864-897`），因此 UI 页面任务可能成为全局瓶颈。
- 数据层有 SQLite 任务/快照表，视频每上报一个进度保存 checkpoint（`README.md:261`）；重启后从检查点继续；`TaskRepo.upsert` 不覆盖已有 `status/attempts`，避免同步刷新冲掉运行态（`README.md:258`）。
- 默认“本地 → 在线搜题 → 大学搜题酱 → AI”三级降级；答案必须按当前页面选项/空数回填（`answer.py:424-470`；`quiz.py:202-463`）。

**局限/风险**

- 页面任务执行器单槽、依赖 Qt 内置浏览器/随包 Chromium，部署模型与课序 Node 服务端不同；不能直接拷贝 Qt 层。
- CxStudy 的真实验收是作者环境；`enableFastForward`、单包/心跳比例需在自己的课程上重新验证，不能当成全局常量。
- Apache-2.0 与 GPL-3.0-only 的项目整合需要保留 NOTICE/许可证归属，且不要拿掉版权声明。

### 3.3 xxtplay（`huof2034/xxtplay@edba906`，MIT）

**真实播放/任务状态机**

- 选择器覆盖 `.ans-attach-ct`、`.ans-job-icon`、`.ans-job-finished`、`.vjs-big-play-button`、`#video_html5_api` 等，识别人为完成但 DOM 未更新时回查 `cards` 的 `attachments.isPassed`（`src/platform/chaoxing.ts:200-283`）。
- 章节树读取 `.posCatalog_name / .posCatalog_select / .posCatalog_active`，且有“登录失效/验证码/人脸”统一阻断（`chaoxing.ts:169-171,301-316`）。
- 媒体计时不是简单依赖 `currentTime`：`src/core/playback.ts:174-210` 使用恢复位置 + `timeupdate` 增量 + `played` 区间，分别处理 `NotAllowedError`、`AbortError`、`NotSupported`；只有等待用户手势才提示点击。
- 不自行 POST 视频上报，只等待平台真实回执（`chaoxing.ts:271-283`）；文档/题目/讨论均有“无确认就留待办”的策略。
- 队列/租约：`src/core/lease.ts:5-21`（180 秒 TTL、10 秒续期）、`src/core/bus.ts:109-140` 跨 iframe 任务消息、`src/core/plan.ts` 队列持久化；顶层任务有代次（generation）和授权，防止旧 iframe 抢任务（`runtime.ts:257-316,365-446`）。

**最新 AI 与门禁**

- 只允许 AI 做答题和用户主动启用的复习整理；答题结果有逐题缓存、选项/空数/图片校验；`exam-gate` 不允许自动交卷（`README.md:103-111,127-130`；`core/answer.ts:7-32`）。
- 题目图片支持受限读取并内嵌到克隆副本后交视觉模型（`docs/1.0.1开发中记录.md:91-99`）；图片不可读就留待办，不提交不完整答案。
- 自带模拟页面回放；但作者文档明确真实课程后台视频会中断、视频结束后文档可能 5 分钟不确认（`1.0.1开发中记录.md:103-109`），不能把“模拟测试通过”当真实完成。

**可迁移点**

`efficiency` 条件解析（不猜统一 90%）、`playback` 错误分类、`question-worker` 题目校验、`exam-gate` 人工确认门禁、`bus` 的跨 iframe 授权消息模型，都可以直接在课序 Node/WebView 架构里重写。

### 3.4 DaRin1403/xuexitong-autostudy（`12ae23c`，MIT，247★）

**页面适配**

- 任务进度识别：先找 `.ans-job-icon`、跳过 `.ans-job-finished`，按 iframe `src` 中 `/ananas/modules/{video,audio,work,pdf,img|image|picture}` 分派（主脚本 `学习通刷课助手.user.js:1605-1663`）。
- 视频：`#video_html5_api` / `videojs()`，静音、`playbackRate`、`play`；2 秒轮询，在暂停/结束/外层 iframe 找弹题（`:1267-1330`）。
- 音频 `#audio_html5_api` 循环补播（`:1332-1349`）；PDF 滚动 `#panView`，图片轻滚并随机停 5–8 秒（`:1351-1381`）。
- 弹题：8 个选择器 + 可见/8–900 字/2–8 选项/问号/下划线的启发式；题目提取和 60 秒重答窗口，先点“继续学习”再慢慢补答（`:1108-1128,1197-1245`）。
- 章节测验/作业：`.TiMu` 与 `.questionLi` 双结构，题干三容器、选项三级兜底，UEditor 官方 `UE.instances[*].setContent` 优先，最后才用隐藏 textarea/可回读校验（`:704-984,1391-1470`）。这部分很适合借鉴到课序的富文本/简答回填。

**AI 与字体**

- 字体：从 `#cxSecretStyle` 或含 `font-cxsecret/cxsecret` 的 style 取 base64，FontFace 加载、32×32 canvas 生成字形指纹，映射约 1500 常用字；失败则 `noSubmit`（`:1010-1105`）。
- AI：OpenAI 兼容 POST，参数 `temperature/max_tokens=300/30s`；system 要求首字符答案；单选取首 A–H、多选首段、判断匹配真/假词、填空按 `|`；AI 失败/格式异常时兜底（`:528-700`）。

**问题（不能照搬）**

- 配置默认 `speed: 2`（README 声称原速）、`deliberateErrorRate: 0`（README 声称内置答错率）、每日上限 0；实现与文档相反（`:37-89`）。
- “正确率”实际只是填选成功率，不验证答案对错（`:1416-1426`）；判断题“不正确/不对”可能被匹配成真（`:662`）；单/多选正则可能从 `The/ANSWER` 截字符（`:663-664`）；选项点击无回读；字体表只覆盖常用字；自动 `location.reload()` 更新会中断任务（`:1696-1712`）。
- 代码 MIT 可复用，但必须重写这些不严谨逻辑；不要保留自动 reload。

### 3.5 Fanxiaoyao66/chaoxing-auto-study（`ebdae1f`，无 LICENSE，4★）

- 单文件控制台，239 行。递归同源 iframe `allDocs()`（`auto-study.js:20-34`），2 秒全页扫描、`stopAutoStudy()` 停止（`:212-235`）。
- 弹题：固定 class `.ans-videoquiz-opt`/`.topic-answer li`/`.answerList li` 等，兜底 radio/checkbox，点击第一个选项，400ms 点提交、700ms 点继续（`:61-99`）。
- 防挂机：`#freezePage2`/`.maskDiv`，点“继续学习”（`:101-109`）；暂停点 `.vjs-big-play-button` 或 `video.play()`（`:112-123`）。
- 自动跳节：`#prev_tab .prev_ul li`、`#coursetree .posCatalog_select` 的 active 下一项；末节停止；尝试 `window.top.videoAutoPlay='1'`（`:148-208`）。
- 局限：盲选第一项、无 AI/题库/字体/测验/文档、只认同源 iframe、`clickText` 对短文本做子串匹配易误点、2 秒全量扫描；**无 LICENSE，只可借鉴思路，不应复制代码**。

### 3.6 shengyuxiang666999/chaoxing-auto-study（`ba3c056`，MIT）

- 481 行“后台播放盾”。核心是真实后台检测与 `pause` 拦截：
  - 先保存真实 `Document.prototype.hidden/visibilityState/hasFocus`，再伪造页面可见（`:28-72,117-129`）。
  - 在 capture 阶段阻止 `blur/visibilitychange/webkitvisibilitychange/pagehide/freeze`，并改写 `addEventListener`（`:73-92`）。
  - 当真实后台且没有弹题时，拦截播放器的 `pause()`（`:94-115`）。
- 自动下一节：监听 `ended`，等待 30 秒；若仍 `ended` 且没有弹题/反爬，点击下一节（`:345-389`）；下一节优先 `.posCatalog_select` 后继，兜底 `#prevNextFocusNext`/文本“下一节”（`:242-292`）。
- 跨 iframe：子 frame 的 `ended` 通过 `window.top.postMessage({__cxVideoEnded:true}, '*')` 通知顶层（`:411-418`），避免 OOPIF 下顶层看不到子 frame 的 ended。
- 反爬识别：URL 含 `antispiderShowVerify|processVerify` 或 body 同时含“操作异常/验证码”时阻止自动下一节（`:227-239,376-381`）。
- 这些思路与课序 Android 现有 `study-video-player.js` 的可见性伪造（`study-video-player.js:39-65`）高度互补，且比当前 Android 脚本更完整（当前没有 `pause` 保护、没有反爬/弹题停手、没有 `postMessage` 回执）。

### 3.7 wjrmnc/chaoxing-auto-study（`804759d`，CC BY-NC-SA 4.0，36★）

- Python + Playwright；没有 `multimedia/log`/dtoken 直接上报，靠真实页面点击播放和 `<video>` 状态推进；完整读 `chaoxing.py:1-2960`、`ai.py` 等（见审计记录）。
- 视频页内闭环：
  - 视频选项选择器包含 `.ans-videoquiz-opt`、`.tkItem_ul .ans-videoquiz-opt`（`chaoxing.py:74,168`）；
  - 弹题提交/继续 `#videoquiz-submit`、`#videoquiz-continue`、`#videoquiz-submitting`（`:432-436`）；
  - 导航 `.orientationright[PCount.next]`、目录切卡和 `studentstudy` 检测（`:1829-1881,2234-2252`）。
- 视频结束/任务点完成以 `#_studystate` 未完成数和 `NODE_FINISH_JS`/服务端状态回查，不看视频条百分比（`:1922-2007`）。
- AI 答题：`ai.py:57-119,299`，OpenAI 兼容、重试 3 次、指数退避 2/5/10 秒、“自洽投票” `vote_n=3`、判断题默认 `judge=5`；批阅结果写 `answer_memory.json`，下次命中直接复用，错题记忆作为避开项（README:16-23,214-217）。课序应吸收“多次独立作答 + 答案记忆”，但要修掉它自己的 403/字体等已知问题。
- 字体：从同源 `@font-face` 取 `cxsecret` 经 `font_decode.py` 匹配（`chaoxing.py:503-545`、`font_decode.py:42-61,154-202`）；Linux 环境找不到 Windows 参考字体时映射可能为空（`font_decode.py:29-33,130-134`），与 README“支持 Linux”存在冲突，不能直接照搬路径假设。
- 局限：单 page 串行、登录/验证码转人工、无直接协议、AI 无效 JSON 仍有兜底随机/记忆答案；**CC BY-NC-SA 4.0 带非商业/相同方式共享约束，不能把源码复制进 GPL 项目**；只取算法思想自己实现。

### 3.8 huanweide/zhihuishu-yuketang-xuexitong-helper（`f425012`，MIT）

- 这是多平台助手，但必须区分两份产物：
  - `tools/lib/bundle.js:14,28-33` 的构建输出是 `dist/zhihuishu-helper.user.js`，源码 `src/` 的入口/skill 只给智慧树/知到/polymas（`src/02-adapter.js` 的适配）。
  - `dist/rei-course-assistant.user.js` 另有 OCS 内核 + 学习通队列/跳转/答题逻辑；例如学习通新版 URL 转换 `mooc2=0 → mooc2=1&newMooc=true`（`dist/rei-course-assistant.user.js:15983-16020`）、`fixCourseUrl`/`switchToNewVersion`/`ismooc2=1` 判定和回退（`:22189-22201,22704-22732`）、视频题 `#videoquiz-submit`/`.ans-videoquiz-opt`（`:16741-16746`）。
  - 因此该仓库 `src/` 不是完整学习通最新适配证据；如果课序要参考，应审计 `dist` 里 OCS 的对应段，而不是因为 README 写“三平台”就认为 `src` 三平台同构。
- 仍可借鉴：多平台适配器的“条目/标题/容器/current/域名五维评分 + DOM 降级”思路（`src/02-adapter.js:25-123,423-463`）；视频暂停/续播与 `MutationObserver` 唤醒（`src/05-scheduler.js:456-475`）；带自检的题库/LLM 答案回填（`src/09-bank.js`、`10-llm.js`、`13-answerer.js`）。  
- 局限：README 宣称的“三平台单源码”与实际构建产物不一致；未读全部 `src`（面板/部分题库/OCS 主体），不应直接拿它当学习通唯一基线。

### 3.9 chaolucky18/xuexitongScript（`4faf6b6`，无 LICENSE）

- V3 单源码生成 userscript（`scripts/build-userscript.mjs:5-22`）：实时目录 + `chapterId` 选下节、失败回退旧索引（`v3_optimized.js:99-155`）；20 秒待目录、1 秒巡检、7 秒停滞恢复、静音/失焦续播（`:27-56,167-232,564-643`）；1.5x 播放（`:274`），测验步进最多 3 次（`:336-352`）。
- `deepseek-console`：本地 `127.0.0.1:37841` + 随机 token + busy 单飞 429（`deepseek-local.mjs:8-11,49-72,74-113,132-136`）；DeepSeek 请求用 `deepseek-flash`、低思考、JSON、8000 tokens（`deepseek-request.mjs:2-47`）。但 README 说重试一次、实际 `ATTEMPTS=1`（`README.md:49`、`deepseek-request.mjs:2-4,45-47`）。
- 值得借鉴：本地控制台服务的 token/单飞模型、章节导航双策略、视频弹题选择器与“未显示/不交互”检测；不宜照搬：测验走 DOM 跳步、无 OCR/滑块/人脸、无自动提交/回查细节，且无 LICENSE，不能复制源码。

### 3.10 Dainoar/SuperAutoStudy（`e3297c2`，Apache-2.0，911★）

- 早期云端 Spring Boot 方案，但实际实现与 README 有差距：
  - README 提及 RabbitMQ，实际只有队列声明，定时启停被注释，主要靠 `ThreadPoolExecutor`（`SuperStarTaskServiceImpl.java:297-328`、`TaskScheduleManager.java:22-45`）。
  - 线程池 core 5 / max 10；`PriorityBlockingQueue` 参数 100 只是初始容量；新任务优先级统一 1，异常后回到 PENDING 但没有自动重新入队，外层还吞异常（`FreeThreadPoolConfig.java:32-47`、`PriorityTaskWrapper.java:29-30`、`SuperStarTaskServiceImpl.java:305-328,402-405`）。
- 可借鉴的协议代码：
  - cards 轮询 `/knowledge/cards` 读 `mArg`、跳过 `isPassed`、区分 `job`/`read`；视频 `/ananas/status` 取 dtoken/duration，`/multimedia/log/a/` 带 MD5 enc，403 换 rt（`CourseUtil.java:487,538,577`）。
  - 文档 `/ananas/job/document`、阅读 `readv2`、作业 `api/work`（`CourseUtil.java:627,639` 等）。
  - 字体解码从 `#cxSecretStyle` TTF 计算字形 MD5，经 `font_map_table` 查 Unicode，并处理康熙部首（`FontDecoder.java:81-105,147-180`，`Decode.java:89-255`）。
- 不建议迁移：任务队列/重试模型、题库空答案兜底（`Query.java:42-95`、`CourseUtil.java:749-820`、`Decode.java:300-315`）。还使用较老 cards 参数 `v=20160407-3`，需要针对新版页面重新验证。

### 3.11 suyu-ops/chaoxing-question-exporter（`4cbdf32`，GPL-3.0，13★）

- 单文件约 22,720 行，覆盖：作业、考试作答/阅卷/预览、章节测验、随堂练习、自测、手机端页面、4 层 iframe 嵌套（README:41-74；审计时通读文档、测试与脚本关键段，不逐行读 CSS/UI）。
- 题型：明确区分单选/多选/判断/填空/简答/复合题/待归类；`subQuestions` 整题计数（README:57-78；`学习通题目导出.user.js:6909,10254,11202`）；未知题型不静默丢弃。
- 容器选择器覆盖 `.TiMu/.aiArea`、`.TiMu.newTiMu`、`.mark_item`、`.questionLi`、`.Zy_TItle`、`.question-item`；脚本 `学习通题目导出.user.js:9003`、`:9013-9093`、`:12374` 展示了多结构回退。
- 选项提取：`.Zy_ulTop > li.before-after`、`.answerBg`、`.num_option_dx`、`.B_stem .order_answer` 等（`:10371-10374`、`:10416-10450`）；阅读/配比通过 `.mark_read > .mark_item` 与 `.B_stem .order_answer` 挂到 `subQuestions[]`（`:10254,10320-10375`）。
- 考试整卷接口/6 并发/逐题 `.eye_over` 合并 qid（`:11849,12157`）；字体解密用内嵌 Typr.js + MD5（README:208-223）；题库相似度/导入/导出/冲突判定（README:255-262）。
- 适合课序：`parsers.ts` 的题型规则与 `automation.ts` 的复合题结构、`exam.ts` 的整卷 API 方案；但该仓库 GPL-3.0 与课序兼容，移植时仍需保留许可证和来源说明。

### 3.12 D3821/chaoxing-auto-answer-script（`9ddf6fa`，无 LICENSE）

- README + 题库 `刷课题库/README.md` + server/lib（`server.js:45,228`；`lib/matcher.js:17,46,84`；`lib/adapters.js`；`lib/importer.js`）与主脚本关键段。
- 题库格式 `{question,type,options,answer}`；匹配算法：题干归一化，完全匹配权重 1；短串包含 0.85–1；否则 bigram Dice；判断题/填空题与选择题互斥；同题型 +0.02；阈值 0.55，前二不同且差 <0.03 则放弃；按当前选项文本重映射字母（`lib/matcher.js`、`server.js:45,228,271`）。
- AI 支持多厂商（12 家 + 自定义；Claude 原生，其余 OpenAI 兼容；视觉/60s 超时）（主脚本 `:2316` 等）；回退顺序公共池 → clientId 私有池 → 远程 → 主观 LLM（`server.js:142,299`）。
- 页面侧：`.questionLi/.question-item`、iframes ≤4 层、DOM 先判题型（radio/checkbox/文本框）、选项 A–F、`catalog_points_yi` 新目录；这些可见 `超新学习通答题脚本.js:1956,2730,3184,9254`。
- 局限/不复制：无 LICENSE；题库回写/心跳部分函数只定义未接上（审计记录），页面答题与播放仍是单浏览器流程；不要把它当完全自主的后端。

### 3.13 Samueli924/chaoxing（`f4c9b39`，GPL-3.0，4081★，协议基线）

- 2026-12-01 仍更新；README 说明支持题库答题、自动签到、章节测验、文档/阅读、任务点、通知（README:21,100-151）。
- `api/base.py` 是成熟的协议集合：`video_log_limiter = RateLimiter(2)`（`:391`）；cards 轮询、`ananas/status`、`multimedia/log/a/{cpi}/{dtoken}`、`videoFaceCaptureEnc` 条件字段、403 重试、`study_work`/`studentstudyAjax` 等（`:627-713,804-935,988-1086,1512-1606`）。
- `api/decode.py:220-300` 对附件 `job`/`workid`/`live` 等分类较完整；`api/cxsecret_font.py` 做 TTF 字形哈希映射。  
- 适合作为协议回归基准；但它是 Python requests 模型、共享 Session/多线程保护与课序 Node 架构不同，不能直接照搬线程模型。

---

## 4. 最新页面适配证据矩阵

> 下表的“适配”均来自 2026-12-19 时点的仓库源码/文档/fixture，不代表在真实学习通页面复测通过。

| 页面/能力 | 外部仓库证据 | 课序当前状态 | 整合判断 |
| --- | --- | --- | --- |
| 任务卡与未完成判断 | `.ans-attach-ct`、`.ans-job-icon`、`.ans-job-finished`（xxtplay `chaoxing.ts:200-263`；DaRin `user.js:1605-1663`）；CxStudy `attachment.job=false`（README:307） | `parseChapterCards` 读 `mArg.attachments`，只按 `type`/`isPassed` 分派（`parsers.ts:202-236`）；`ChapterJob` 没有 `job` 布尔字段 | 增加 `job`/`property` 保留与 `job=false` 语义，避免非任务点被重复执行 |
| 视频播放页自动切节 | shengyuxiang `posCatalog_select`/`nextChapter`/`#prevNextFocusNext`（`:242-292`）；Fan `#prev_tab .prev_ul`（`:148-162`）；v3 `:99-155` | `browserVideo` 只监控单个 objectId；Android 脚本只按目标 iframe 找到视频，没有自动下一节（`study-video-player.js:180-247,276-399`） | 任务级节点由 Node 调度已能切节；可加页面内 `ended`→下一节的“无人值守兜底”，必须在弹题/反爬时停手 |
| 视频中途弹题 | uXueScript `selectors.js:98-104`、`interactive.js:46-160`；wjrmnc `chaoxing.py:432-436`；DaRin `user.js:1108-1245`；Fan `:61-99`；shengyuxiang `:160-180` | `server/src/services` 无 `videoquiz`/`#videoquiz-submit`/`ans-videoquiz` 分支；Android 注入脚本无弹题处理 | **P0：必须补**；先检测并暂停自动推进，再走“页面提取 → Node AI → 回填/提交 → 校验 isRight”流程，无法识别则转人工而非盲选 |
| 防挂机/防暂停 | shengyuxiang 真实状态捕获 + `pause` 拦截（`:28-129`）；DaRin 点击播放器按钮；Android 现状 `study-video-player.js:39-65` 只伪造可见性/过滤 addEventListener | 已有隐藏 WebView 可见性伪造、WakeLock；无 `pause` 拦截和 capture 事件过滤 | 将 `pause` 拦截限制在“真实后台 && 无弹题/反爬”，并补 `blur/pagehide/freeze`；不要把真实前台用户暂停也吞掉 |
| 视频异常/反爬 | shengyuxiang `antispiderShowVerify|processVerify` + “操作异常/验证码”（`:227-239,376-381`）；xxtplay 登录/验证码/人脸阻断（`chaoxing.ts:169-171`） | 只有登录页检测与 video error/stall 重载（`study-video-player.js:107-119,318-399`） | 加反爬检测并置 `manual_required`/停止自动切节，避免在验证页反复重载 |
| 视频真实回执与拖尾 | CxStudy README:305,314-317；xxtplay `chaoxing.ts:271-283`；Samueli `base.py:855-935` | direct 以 `isPassed`/`jobcount` 语义为主，浏览器侧以 `/multimedia/log` 响应 `isPassed:true`（`study-video-player.js:121-177`）；缺 `enableFastForward` 能力探测与单包/心跳回退 | 保留 direct 优先，但在浏览/Android 兜底中把 `isPassed` 作为必要证据，不以播放结束/进度条判定 |
| 字体混淆 | suyu 内嵌 Typr+MD5；DaRin canvas 指纹+常用字；CxStudy/samueli TTF 哈希；wjrmnc Python 映射 | 课序已有纯 Node TTF `glyf` 哈希表（`server/src/chaoxing/fontDecoder.ts`） | 保留现有解码器；补“解码失败即停止提交（noSubmit）”、字体映射覆盖检测与回退日志；不要静默用乱码作答 |
| 题型与复合题 | suyu `subQuestions`、19 题型、`.mark_read`；D3821 DOM 判型；xxtplay matching/排序；uXueScript matching | `parseQuizQuestions` 支持 `.TiMu.singleQuesId`/`.newTiMu`/`.questionLi` 与 `.mark_read` 展开，但 AI 类型仅 6 类（`ai/types.ts:1-15`） | 增加 `matching/ordering/reading/subQuestions` 结构化字段；无法识别时保留待归类而非强制单选 |
| AI 可靠性 | wjrmnc 自洽投票/答题记忆；xxtplay 逐题校验/图片保守；suyu 置信度/来源；DaRin 仅作为反例 | `askAi` 单次请求+一次重试，`answerQuestion` 最多再问一次（`ai/answer.ts:22-40`）；无置信度/来源/验证字段 | 加多次采样投票、选项/空数回读、来源/置信度、图片失败转人工；默认自动提交策略保持人工确认 |
| 文档/电子书 | CxStudy `/job/document`、`/job/book`、`job=false`；Samueli `decode.py`/`study`；Dainoar `job/document`/`readv2` | `processDocument` 仅 `/ananas/job/document`（`automation.ts:155-164`）；`processRead` 仅 `readv2`；`parseChapterCards` 未显式处理 `insertbook`/讨论 | 增加 `insertbook`→`/mooc-ans/job/book`、`job=false` 跳过、阅读/文档服务端回查；讨论/BBS 先做可选模块 |
| 跨 iframe/队列 | xxtplay `FrameBus`/lease；uXueScript 逐帧注入；huanweide D 的 `mooc2-ans` 判定；DaRin `*.chaoxing.com` `@noframes` 与 iframe 分派 | 已有 `STUDY_AUTOMATION_CONCURRENCY`、全局视频信号量、AbortSignal；browserVideo 依赖 CDP `contexts` 查找 | 保留现有调度；补跨域 iframe `postMessage` 回执与旧 iframe 代次隔离，避免切节后旧播放器回写 |

---

## 5. 与当前课序的差距与代码落点

当前课序基线（`4d0f4bb`）实际具备：

- `README.md:59-72`：章节任务自动化覆盖阅读/文档/音视频/直播/章节测验；视频 direct 优先、浏览器/Android 兜底；测验支持 `.TiMu.singleQuesId` 与 `.aiArea > .TiMu.newTiMu`；作业、考试有独立处理器。
- `server/src/chaoxing/parsers.ts:202-236`：cards 解析主要按 `type` 字符串分派，只显式列 `video/audio/document/workid/read/live`；`ChapterJob` 未保留 `job`/`property` 布尔语义。
- `server/src/services/automation.ts:155-183`：文档、阅读、直播分别有 HTTP 处理器；`parseQuizQuestions`（`:185-295`）已有新 `.aiArea`/`.questionLi`/`.mark_read` 适配；`processVideo`（`:89-153`）只调用 direct/browser/Android 的视频播放器。
- `server/src/services/browserVideo.ts:345-420` 与 `android/app/src/main/assets/study-video-player.js:249-399`：只监控视频元素/播放状态与 `/multimedia/log` 回执；没有页内弹题、反爬页停手、视频结束后自动下一节逻辑。
- `server/src/services/ai/types.ts:1-15`：`AiQuestionType` 只有 `single | multiple | judgement | completion | shortanswer | unknown`；`ai/answer.ts:7-40` 是两次尝试，不是独立多次采样投票。
- `server/src/services/directVideo.ts:73-105`：已包含 fanya 所需 `enc/rt`、`videoFaceCaptureEnc/attDuration*` 字段与 403 刷新；但 `isdrag` 固定为 `'3'`（`:89`），没有 `enableFastForward`/单包策略探测。
- `server/src/services/videoScheduler.ts` + `androidVideo.ts`：已有全局视频信号量、跨章节 automation worker、租约/超时/取消；缺视频进度持久化检查点与多账号级串行租约（当前主要是单账号 Node 进程）。

> 注意：以上是静态代码事实；不把任何未实际运行的流程说成“已通过”。

---

## 6. 建议的整合路线（按收益/风险排序）

### P0-1：视频页“弹题/反爬/回执”闭环（先做，收益最大）

**目标**：视频不会因为弹题被暂停或永远不通过；平台出现验证码/反爬页时立即停手并转人工；不把播放器结束误判为通过。

**落点**：

1. 新建 `server/src/services/videoPageRuntime.ts`（或把公共函数放在 `server/src/services/videoPageScript.ts`），定义：
   - `VIDEO_QUIZ_SELECTORS`：`.ans-videoquiz`、`.videoquiz`、`.ans-videoquiz-opt`、`.ans-videoquiz-title`、`#videoquiz-submit`、`#videoquiz-continue`、`.ans-videoannotation .continueLearn`；
   - `ANTI_SPIDER_PATTERNS`：`antispiderShowVerify`、`processVerify`、`操作异常` + `验证码`、`chapterVideoFaceQrMaskDiv`；
   - `VIDEO_QUIZ_EVENT` schema：`{type:'quiz', options, stem, quizId, validationUrl?}` 与 `{type:'annotation'}`。
2. `browserVideo.ts`：
   - 在注入播放脚本/主循环里同时检测 `videoquiz` 和反爬；
   - 弹题出现时停止“推进下一节”计时；把题目文字/选项（尽量含图片）通过 CDP `Runtime.evaluate` 取回，调用现有 `askAi`（或新增 `videoQuiz` 模式）得到答案；回填、点 `#videoquiz-submit`，再根据 `validationUrl2`/`isRight` 或等待继续按钮；无答案/超时则返回 `manual_required`，不盲选。
   - 反爬页直接结束本任务并写明 `manual_required`，不继续 reload。
   - 播放回执以 `/multimedia/log` 的 `isPassed:true` 为必要条件；`ended` 后等 30 秒再确认（参照 shengyuxiang/xxtplay，但不要无限等待）。
3. Android 注入脚本 `study-video-player.js`：
   - 复用同一套选择器/事件；通过现有 bridge 增加 `event:'quiz'`/`event:'antispider'`，Native 回传 `answer` 或 `manual`；
   - `VideoBackgroundPlayer` 的 `handleMessage` 处理 quiz 答案，记录 resume 进度；
   - 在 `pause` 钩子里仅当真实后台且无 quiz/反爬时拦截，避免误伤人工暂停。
4. 测试：
   - 新增纯 DOM fixture：真题页面 HTML（非真实账号）覆盖 `.TiMu.newTiMu` 弹题、`#videoquiz-submit`、`.continueLearn`、反爬页；
   - 单测 `videoPageRuntime.test.ts`：选择器、题目提取、无答案转人工、反爬停手、`ended` 不自动成功；
   - Android 注入脚本用 jsdom 或本地 HTML 在无头浏览器跑（当前项目已有前端构建/Node；不引入重型依赖也可以先用 Node 文本断言 + Playwright 仅测试夹具）。

**为什么先做**：当前 direct 模式在无互动题时快；一旦课程有视频弹题，direct 会被服务端拒绝，最终回退到 browser/Android，但两者当前都不会答题，任务会卡死或报失败。补这一块才能让 `STUDY_VIDEO_MODE=auto` 真正覆盖最新视频页。

### P0-2：补任务点语义与文档/电子书/讨论

1. `server/src/chaoxing/parsers.ts`：
   - `ChapterJob` 增加 `job?: boolean`、`property?: Record<string, unknown>`、`resourceType` 保留；
   - `parseChapterCards` 不要只按字符串映射：`job === false` 的附件标记为“非任务点”，`type` 为 `insertbook`/`book` 映射 `book`，`bbs/topic/discuss` 映射 `discussion`；
   - 参考 `CxStudyREADME.md:256-261,339-343`、`Samueli924/api/decode.py:220-300`、`Dainoar/CourseUtil.java:487-639`；不要复制 CxStudy 代码，直接按协议重写。
2. `server/src/services/automation.ts`：
   - `processDocument` 已用 `/job/document`，新增 `processBook` 调 `/mooc-ans/job/book`（或页面 `finishJob()` 兜底 + 回查）；
   - `job=false` 的文档/附件直接记录跳过并回查站点；不要拿“HTTP 200”当任务完成；
   - 讨论/BBS 默认只标记 `manual_required` 或独立开关，不自动发帖；可借鉴 xxtplay 的“先检查是否已发布，避免重复”策略。
3. 测试：新增 `parseChapterCards` 的 `job=false`、`insertbook`、`bbs` fixture；`processDocument`/book 的请求参数和“非任务点跳过”测试。

### P0-3：题目/答案模型升级

1. `server/src/services/ai/types.ts`：
   - 增加 `subQuestions?: AiSubQuestion[]`、`source?: 'page'|'bank'|'ai'`、`confidence?: number`、`explanation?: string`、`validation?: 'readback'|'submitted'|'unverified'`；
   - 题型增加 `matching`、`ordering`、`reading`、`cloze`、`unknown`，不要强制所有题映射到 6 类。
2. `server/src/chaoxing/parsers.ts` / `automation.ts`：
   - 把 suyu 的 `subQuestions` 口径引入章节测验与作业解析：整题计数与页面一致，阅读理解/配比/排序按子题数组保存；
   - 选项提取统一为 `aria-label`/可见文本/图片 URL，兼容 `.Zy_ulTop > li`、`.answerBg`、`.num_option_dx`、`.B_stem .order_answer`（参考 suyu `学习通题目导出.user.js:9003,10371-10416,10254`；xxtplay `chaoxing.ts:438-506`）；
   - 已提交/已批阅页面沿用当前 `automation.ts:200-204` 的保护；新增“无法完整提取 → 不提交”。
3. `server/src/services/ai/answer.ts`：
   - 对单选/判断/填空实现多次采样投票：单选 `vote_n=3`、判断默认 `5`，填空按多空多数；冲突/置信度低返回人工/草稿；
   - 保留 `ai` 一次请求重试，但把“格式错误”“模型超时”“选项不匹配”区分为不同状态；禁止把填选成功率叫正确率；
   - 借鉴 wjrmnc 的 `answer_memory.json` 思路，在课序 SQLite/JSON 加 `answer_memory`（题干归一化 + 正确答案 + 验证来源），只记录人工/平台确认的答案，不记录未验证 AI 猜测；
   - 参考 xxtplay `core/answer.ts:7-32`、`question-worker.ts:14-56` 的保守回读，不要引入其未验证的自动交卷逻辑。

### P1-1：direct/视频检查点与能力探测

- `directVideo.ts`：
  - 从 status/卡片/任务配置探测 `enableFastForward`、`enableFastSubmit` 等字段；只有明确允许时才使用单包 `isdrag=4`/`playingTime=duration`，否则按连续进度上报（参考 CxStudy README:305,314-317；`chaoxing_api.py:832-858`）。
  - 将 `isdrag` 参数化（当前 `:89` 固定 `'3'`）；把 `rt`、`attDuration*`、`videoFaceCaptureEnc`、`cpi` 的日志写入 AI/任务 trace，便于 403 诊断。
  - 保存视频检查点到 SQLite（`task_id/object_id/played_ms/updated_at`）；恢复时只接受服务端明确返回的 `playTime` 与本地检查点中较小值（避免用旧值跳过学习）。
- `automation.ts`：若任务原始数据含 `initdatawithviewerV2`/`validationUrl2`/annotation 字段，自动优先 `browser/android-webview`，不要让 direct 先跑完整时长才发现有互动题（参考 uXueScript `video.js:36-39`、wjrmnc `chaoxing.py:1141-1159,2405`）。

### P1-2：页面跨 iframe/竞态

- `browserVideo.ts` 目前靠 CDP contexts 找到视频；在跨域/OOPIF 情况下增加：
  - 顶层注入 `FrameBus` 脚本（`postMessage` 代次、`requestId`、目标 objectId），子 frame 只在自己的 `requestId`/代次有效时回报；
  - 顶层收到子 frame 的 `/multimedia/log` 回执/`ended` 后再推进，旧 frame 的迟到回执丢弃（参考 xxtplay `runtime.ts:257-316,365-446`、`bus.ts:109-140`；shengyuxiang `:411-418`）；
  - 在 `browserVideo.cdp` 当前 session 监听之外，补充 `Target.setAutoAttach` 或处理 cross-process iframe（需真实页面验证，不在本次静态报告里声称已解决）。

### P1-3：调度/多账号

- 当前 `videoScheduler.ts` 已有全局信号量和 `STUDY_AUTOMATION_CONCURRENCY`；未来多账号时，借鉴 CxStudy：**同账号串行、不同账号并发**，用 SQLite 持久租约 + 心跳，不用内存 Map 当唯一锁；页面执行器有并发上限，不能因为 `STUDY_AUTOMATION_CONCURRENCY` 增大就把浏览器/隐藏 WebView 堆爆。
- Android `NodeService` 目前 `MAX_CONCURRENT_VIDEOS=2` 是常量；如果以后暴露配置，增加内存/电池阈值与“低电量只留 1 路”的保护（属于工程建议，未见外部仓库统一实现）。

### P2：可选扩展

- 课堂签到/位置/二维码/人脸检测：严格要求人工确认；可参考 `liixnglinb/Superstar-checkin`（本次只核验元数据，未精读，不可照搬）。
- 题库导入/导出、复习资料、整卷 API 提取：suyu 的 5 格式导出（DOCX/PDF/MD/TXT/JSON）与题目 `subQuestions` 模型、xxtplay 的复习资料采集框架有参考价值；先实现本地纯数据层，不把题目发送到外部服务超出现有 AI 配置。
- 多平台（智慧树/雨课堂）：当前课序定位是学习通工作台，**不建议**为多平台扩大主架构；若做，采用 huanweide 的多适配器评分抽象，但必须按平台分目录并让构建产物可验证，避免出现“源码与 dist 不是同一个平台实现”。

---

## 7. 不建议照搬/需要重写的实现清单

| 仓库/实现 | 问题 | 建议 |
| --- | --- | --- |
| Dainoar `SuperAutoStudy` 线程池/任务服务 | 无持久队列/租约，异常不自动重入，外层吞异常（`SuperStarTaskServiceImpl.java:297-328,402-405`） | 保留协议/字体工具，调度用现有课序 SQLite 状态机重写 |
| Fanxiaoyao66、DaRin 的弹题盲选 | 固定选第一个选项/忽略题目语义；没有通过性校验 | 改为“先停手→题目结构化→AI/题库→回填→平台回执/人工”；没有答案时留空/转人工 |
| DaRin 的“正确率/防检测”统计 | 代码默认值与 README 相反；“正确率”=填选成功率；判断题/选择题正则误判 | 只借鉴 UEditor 回填和字体加载，不复制其统计/正则/自动更新 |
| wjrmnc 代码直接移植 | CC BY-NC-SA 4.0 带非商业/同方式共享约束；Linux 字体路径假设弱 | 仅借鉴自洽投票/记忆/题面提取思想，按课序 GPL-3.0 重写 |
| huanweide `src/` 当学习通源码 | `src` 与 `dist` 产物不一致；学习通逻辑主要在 OCS 的 `rei-course-assistant.user.js` | 先核对构建脚本和 dist，再决定是否复用；不要在 `src` 上盲目加学习通逻辑 |
| chaolucky18 / D3821 / Fanxiaoyao66 | 仓库无 LICENSE，直接复制有许可风险 | 只做行为研究；实现自行编写；不要复制整段代码 |
| `enableFastForward`/单包 `isdrag=4` 全局化 | CxStudy 是作者环境的实测结论，平台可按课程/账号返回不同字段 | 作为可选能力探测策略，默认保持连续播放/真实回执，失败回退，不做全局开关 |

---

## 8. 与课序现有功能的合并建议（落地顺序）

1. **第一周（不改默认行为）**
   - 引入 `videoPageRuntime` 选择器/事件常量与 fixture（纯新增）；
   - `browserVideo` 和 `study-video-player.js` 先做“检测 quiz/反爬 → 停手并回报 manual”，不自动提交任何答案；
   - 在 `processVideo` 记录 direct 被拒原因、`enableFastForward`/annotation 是否存在；
   - 测试：没有弹题时现有 52 项测试保持通过；新增 fixture 覆盖“弹题出现不会误判通过、反爬不会自动跳节”。

2. **第二周（接入 AI，但默认只草稿/不自动提交视频弹题）**
   - Node 侧 `videoQuiz` prompt/输出结构，使用现有 `askAi`；AI 不可用/置信度低/图片读取失败 → 继续播放或人工；
   - 视频弹题答案提交必须检查 `validationUrl2`/`isRight` 或页面继续按钮；失败不把视频标 `passed`；
   - 任务卡字段补齐（`job`/`insertbook`/`discussion`）并加 `job=false` 测试。

3. **后续（吞吐/规模化）**
   - 视频进度检查点、单包探测、跨 iframe 代次、账号级租约；
   - 题库/题目导出与记忆复用；
   - 签到/位置/二维码等单独开关，不进入默认自动化链路。

### 验收标准（建议）

- 现有 `npm run check` 不回归；新增 fixture/单测覆盖：
  - 弹题出现 → 不自动切节；答题正确 → 继续；答题错误/无答案 → `manual_required`；
  - `antispiderShowVerify` / “操作异常+验证码” → 停止自动推进；
  - `/multimedia/log` 无 `isPassed:true` → 不标记 passed；
  - `job=false`/`insertbook`/讨论附件 → 正确分类，不重复提交；
  - `subQuestions` 题量与复合题答案回填；AI 不可用/格式异常/低置信度不提交；
  - `enableFastForward` 未明确允许时，不发单包 `isdrag=4`；403 时能刷新 dtoken/rt 并回退真实播放；
  - 跨章节并发不突破全局信号量；取消后 direct/browser/Android 都停止，且不会覆盖 cancelled 状态。
- 真实账号/Android 真机另行验收（当前环境 `adb devices` 为空，无模拟器）：至少验证视频弹题、锁屏后台、403、视频结束后本章任务点真实回查；模拟夹具通过不能替代真站验收。

---

## 9. 来源链接与 commit

- 当前课序：<https://github.com/OpenWTU/iChaoxingBoard>（本次基线 `feat/android-background-video` @ `4d0f4bb`）
- uXueScript：<https://github.com/unraous/uxuescript> @ `55e678d4ac2f307598b59dff6157766570c1d56d`
- DaRin：<https://github.com/DaRin1403/xuexitong-autostudy> @ `12ae23c5ee07e802fa8cc3365ec3b38870d02be1`
- Fanxiaoyao66：<https://github.com/Fanxiaoyao66/chaoxing-auto-study> @ `ebdae1f07eb643e3226083392451f293823e9418`
- shengyuxiang666999：<https://github.com/shengyuxiang666999/chaoxing-auto-study> @ `ba3c056f67dae69feadb8641db69a39272475058`
- wjrmnc：<https://github.com/wjrmnc/chaoxing-auto-study> @ `804759d08409c0040c011879a2d1a7f879203010`
- CxStudy：<https://github.com/inkborne/cxstudy> @ `f5b78ab51f3210e23e02eb573880a508474c2c2a`
- xxtplay：<https://github.com/huof2034/xxtplay> @ `edba9063ca60f11cb0c28f47aeee0ffa64729be1`
- huanweide：<https://github.com/huanweide/zhihuishu-yuketang-xuexitong-helper> @ `f425012ff9d0017bcb177d459d886c096d96d3d6`
- chaolucky18：<https://github.com/chaolucky18/xuexitongScript> @ `4faf6b66c56e37e82dcac9b3cff93fd9864bdde5`
- SuperAutoStudy：<https://github.com/Dainoar/SuperAutoStudy> @ `e3297c2740d669ec242b01b3e8ab8000aa35f249`
- suyu-ops：<https://github.com/suyu-ops/chaoxing-question-exporter> @ `4cbdf32308697862d8a5f82d21c37f4d731d6212`
- D3821：<https://github.com/D3821/chaoxing-auto-answer-script> @ `9ddf6fabf1f08fe266fb5728773e1c05071aa40a`
- Samueli924：<https://github.com/Samueli924/chaoxing> @ `f4c9b3979ba9ae6577a6ea302317817136254e75`
- 周边清单来源：各仓库 GitHub 首页/GitHub API（2026-12-19）；`liixnglinb/Superstar-checkin`、`qintaiyang/PassChaoxing`、`jiuyuan233/cx-auto` 等只核验元数据，未据此发表源码级结论。
