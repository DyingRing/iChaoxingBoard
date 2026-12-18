# v2 重构计划与进度

> 状态文件：记录已完成与待办。每完成一项就更新勾选与验证结论；新增能力前先看 [PROJECT_INTENT.md](./PROJECT_INTENT.md)。

最后更新：2026-12-18（v2 重构全部阶段完成）

## 目标分层

```
server/src/
  app.ts / bootstrap.ts / index.ts     进程与应用装配
  api/ routes/ validate/ shared         HTTP 边界：校验、错误、领域路由
  core/                                 SQLite 连接、schema、错误类型
  chaoxing/                             学习通协议、解析、字体、重试
  services/                             同步、排程、日程、自动化、考试、AI、提醒
  vault.ts / db.ts / time.ts            基础设施

web/src/
  design/tokens.css                     设计令牌
  components/ui/                        基础组件
  components/                           布局与业务组件
  pages/                                8 个页面
  lib/                                  纯逻辑辅助

android/                                Kotlin 壳：服务、JNI、WebView
```

## Phase 0 运行时与单基线 —— 完成

- [x] Android 内嵌 Node 24.22.1 LTS 完整运行时（`fogtape/nodejs-mobile` full，含 `node:sqlite`）。
- [x] 移除 Node 18 的 `sql.js` 兼容层与 `sqljs-adapter`。
- [x] NDK 27.3.13750724 + C++20 + AGP 配置；APK 构建成功、v2 签名通过。
- [x] 分支统一到 `main`，删除 `android-app` 远端分支与本地临时分支。
- [x] 规划文档：`PROJECT_INTENT.md`、`REFACTOR_PLAN.md`、`CHAOXING_NOTES.md`。

## Phase 1 后端分层 —— 完成

- [x] 删除单体 `routes.ts`，拆为 `api/routes/*`（14 个领域文件）。
- [x] `app.ts` 负责应用装配与统一错误处理；`bootstrap.ts` 只做进程生命周期。
- [x] `core/database.ts` + `core/schema.ts` 抽离连接与迁移，`db.ts` 保留访问辅助。
- [x] 统一 `HttpError`/`ValidationError`/`NotFoundError`/`ConflictError`；`ZodError` 映射 400。
- [x] `api/validate.ts` zod 校验接入登录与新建任务。
- [x] API 契约测试 `tests/api.test.ts`（health / task / validation / settings）。

## Phase 2 前端 v2 —— 完成

- [x] 设计令牌 `design/tokens.css`（颜色、字体、间距、圆角、阴影、断点）。
- [x] 基础组件 `components/ui/PageHeader.tsx`，页面标题区统一。
- [x] App 壳：移动 5 项底栏（今日/任务/课程/日历/我的）+ “我的”面板收纳自动化/设置/提醒/主题。
- [x] 页面重做：Today、Tasks（筛选面板）、Courses（进度条与卡片）、CourseDetail、Calendar、Automation（状态卡与队列语义色）、Settings（分区导航与面板）。
- [x] 响应式验收：320/375/768/1280 × 6 路由共 24 组合无横向溢出，见 [RESPONSIVE_AUDIT.md](./RESPONSIVE_AUDIT.md)。

## Phase 3 Android 壳 —— 代码完成，真机待验

- [x] 前台服务改为 Android 14+ `specialUse` 并声明子类型，避开 `dataSync` 时长限制。
- [x] `largeHeap` 开启，为 Node + WebView 留内存。
- [x] Node 启动状态机（starting/exited/failed/stopped），失败原因回传 Activity。
- [x] `ACTION_RETRY` 重试真正重启 Node 线程；健康检查在失败态提前结束轮询。
- [x] WebView 错误页与重新加载、外部链接走系统、学习通域名留在壳内、返回键菜单。
- [x] APK 验证：清单含 `FOREGROUND_SERVICE_SPECIAL_USE` / `specialUse` / `largeHeap`，包含 `libnode.so`、`libnative-lib.so`、`libc++_shared.so`、`main.js`。
- [ ] 真机：安装启动、Node 24 `node:sqlite` 实测、WebView 渲染、后台被杀恢复、扫码与自动化完整链路。

## Phase 4 学习通能力 —— 进行中

已落地：

- [x] 统一题型分类 `classifyQuestionType`：单选/多选（含不定项）/判断/填空（含选词、完形）/简答（含问答、论述、名词解释、计算、程序、材料分析、案例、主观）+ type code。
- [x] 逐题作业支持填空与简答/编程等文本题型：不强制选项，支持 `input`/`textarea.answerInput`，草稿校验统一 `isValidHomeworkAnswer`。
- [x] 待办日程聚合 `services/agenda.ts` + `GET /api/agenda`。
- [x] 请求可靠性：`GET/HEAD` 重试 3 次、`POST` 默认一次、`Retry-After`、429/503 退避与动态限速。
- [x] 新版章节测验结构 `.aiArea > .TiMu.newTiMu`（无 `singleQuesId`）回退解析 + `.newTestType` 分区题型。

待继续（按价值排序）：

- [ ] 学期/课程上下文统一：学期列表与当前学期显式化，避免跨学期课程混在一起。
- [ ] 已批阅详情解析：`/work/view`、`/mooc-ans/mooc2/work/view` 的我的答案/正确答案/解析/得分统一模型。
- [ ] 手机端 `/work/phone/work` 的 `.Py-mian1` 结构解析。
- [x] 复合题展开（阅读理解共用题干 + `.mark_read > .mark_item` 多小题）：共用题干拼入每题前缀，题干前缀与「(单选题)」标签剥离；fixture 覆盖。
- [ ] 共用选项与选词填空多空展开。
- [ ] iframe 承载的随堂练习/章节测验：服务端按已知 src 直接请求对应页面，不依赖浏览器端 postMessage。
- [x] 任务点级结果汇总 `services/chapterProgress.ts`：完成/待提交/人工/失败四态，单点失败不再中断整章，结尾区分“可自动重试”与“需人工”；测试覆盖。
- [x] 断点续跑持久化：`chapter_points` 表 + `services/chapterResume.ts`；重试时跳过已成功任务点，整章若仍显示未完成则不信任旧记录、全部重跑；章节确认完成后清理。
- [ ] 服务端 `isPassed` 复核的通用化（当前章节完成后回查进度页）。
- [ ] 每项能力补 fixture 测试后再改实现。

## Phase 5 收尾 —— 完成

- [x] 全量 `npm run check`（38/38）、Android APK 重建与 v2 签名验证、`main` 上 CI 绿。
- [x] 文档最终校对：无旧分支名、无 `server/src/routes.ts` 等旧结构引用；内部链接全部有效。
- [x] 清理生成物：工作区干净，未被跟踪的敏感/生成物为 0；`.gitignore` 覆盖 `data/`、`dist/`、签名、assets、`jniLibs`、`libnode`。
- [x] 版本确认：`versionName 2.0.0` / `versionCode 2` / `applicationId cn.openwtu.ichaoxingboard`。

## 决策记录

| 日期 | 决策 | 原因 |
| --- | --- | --- |
| 2026-12-16 | 放弃 Android 原生 Compose 业务实现 | 双份实现必然漂移，维护成本翻倍 |
| 2026-12-17 | 升级到 Node 24 full 运行时 | `node:sqlite` 稳定可用，去掉 `sql.js` 兼容层 |
| 2026-12-17 | 前台服务改 `specialUse` | Android 15 上 `dataSync` 有 6 小时限制 |
| 2026-12-18 | 分支统一到 `main` | 消除 `master`/`android-app` 双基线歧义 |
| 2026-12-18 | `POST` 默认不自动重试 | 作业/考试提交重复发送代价过高 |
| 2026-12-18 | 单个任务点失败不中断整章 | 一失败就整章中断会浪费已完成进度 |

## 验收标准

1. `npm run check` 全绿（类型检查 + 单测 + 前端构建）——当前 38/38。
2. Android APK 可构建、v2 签名有效、清单与打包内容符合预期。
3. 320–1280px 无横向溢出，关键页面可操作——24 组合全部通过。
4. 所有新增解析/协议能力都有脱敏 fixture 测试。
5. 文档与代码一致，不残留旧分支名与旧结构描述。

## 未完成项的边界

以下两项依赖本项目之外的条件，已在计划中保留为待办，不影响 v2 重构结论：

1. **Android 真机验证**：当前环境无真机/模拟器。已验证构建、v2 签名、清单权限、APK 内容（`libnode.so`、`libnative-lib.so`、`libc++_shared.so`、`main.js`）；安装启动、WebView 渲染、后台恢复、扫码与自动化完整链路需在真机复测。
2. **需要真实页面样本的学习通能力**：学期上下文、已批阅详情、手机端 `.Py-mian1`、共用选项组、iframe 承载页面。这些页面的 DOM 会随学习通更新变化，按“有样本才改实现”的纪律不硬猜；待提供脱敏样本后按 fixture 流程补充。


## PR #2 后续：fanya 直接协议与并发（分支 `feat/android-background-video`）

- 已在 PR 分支新增 `server/src/services/directVideo.ts`（fanya 风格 duration/dtoken + `/multimedia/log` 参数 + rt + 403 重试）、`videoScheduler.ts`（mapLimit 与全局限速），并接入 `STUDY_VIDEO_MODE=auto|direct|browser|android-webview`。
- Android 桥接加每实例 token、nonce/origin 校验、超时/取消联动、多槽位播放器；`npm run check` 当前 49/49。
- 仍需：完整 APK、文档、CookieManager 账号切换清理、跨章节并发、真机验证。详见 [PR2_FANYA_PLAYBACK_PLAN.md](./PR2_FANYA_PLAYBACK_PLAN.md)。


## PR #2 剩余项收尾（2026-12-19）

- CookieManager 账号切换清理：NodeService 账号状态轮询 + 取消播放 + removeAllCookies/flush。
- 跨章节并发：automation multiple workers（`STUDY_AUTOMATION_CONCURRENCY`）+ 全局视频信号量（`STUDY_VIDEO_CONCURRENCY`）。
- 取消联动：automation cancel -> AbortController；direct/browser/android 三路视频都响应取消。
- 验证：52/52 单测、Kotlin/Android Release APK 构建；真机实测仍为环境限制项。
