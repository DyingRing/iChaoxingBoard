# 课序 v2 全项目重构计划

> 本文件是重构的唯一施工图。每次完成一个阶段，更新“进度”和“决策”。任何偏离 `docs/PROJECT_INTENT.md` 的建议都应先在这里说明原因。

## 目标形态

```
server/                 # 唯一 Node 后端（桌面 + Android 内嵌共用）
  src/
    app.ts              # 创建 Express app / 中间件 / 路由组装
    bootstrap.ts        # 启动、后台任务、优雅退出
    core/               # config / database / vault / time / errors / logger
    chaoxing/           # 学习通协议、解析、字体解码、图片下载
    domain/             # sync / planner / reminders / automation / exam / ai / notifier
    api/                # 按资源拆分的 HTTP 路由
    tests/              # 单元测试与契约测试
web/                    # 唯一 React + Vite 前端（桌面 + Android WebView 共用）
  src/
    app/                # 路由、全局状态、权限/登录引导
    design/             # tokens、基础排版、响应式布局、主题
    features/           # today / tasks / courses / calendar / automation / settings / connect
    shared/             # API client、types、通用组件、hooks
android/                # 兼容壳，不含业务
  app/src/main/java/... # MainActivity、NodeService、NodeRunner
  app/src/main/cpp/     # JNI 桥接 node::Start
  app/src/main/jniLibs/ # 生成的 Node 24 libnode.so（忽略）
scripts/                # 构建与运行时准备脚本
```

说明：物理目录是否继续叫 `server/`、`web/`、`android/` 暂不为了“看起来重构”而搬家；先把层内结构做成上面的职责边界。若后续改为 `apps/` monorepo，再单独做机械迁移并更新所有脚本。

## 不变量

- 单后端、单前端、Android 内嵌同一 Node 后端。
- Kotlin 不包含学习通/AI/自动化/数据库业务。
- 每个 API 域有清晰边界与类型；前后端接口不靠猜字段。
- 桌面与 Android 同源构建：`npm run build` → `scripts/build-android-node.mjs` → APK。
- 任何功能迁移先保留旧行为测试，再替换实现。
- 响应式设计以 320px、375px、768px、1280px 为检查点。

## 阶段与进度

### Phase 0：运行时基线（进行中）

- [x] Android 壳改为 nodejs-mobile，前端 WebView 加载同一套 web。
- [x] 验证 Node 18 + `sql.js` 方案（已过时，将移除）。
- [x] 采用 `fogtape/nodejs-mobile` **Node 24.22.1-0 full**；full 含 `node:sqlite`，lite 不含 SQLite，不能选 lite。
- [x] NDK 升级到 `27.3.13750724`，C++ 标准升到 C++20（Node 24 V8 头文件要求）。
- [x] Android 构建成功，APK 约 37 MB，v2 签名通过。
- [x] 清理 Node 18 残留：`sql.js` 依赖、`STUDY_FORCE_SQLJS`、文档旧描述。
- [ ] 用 Node 24 桌面二进制/Android 真机验证 `node:sqlite`、字体解码、自动化。
- [x] 学习通近期开源项目调研（见 `docs/CHAOXING_NOTES.md`）。
- [x] 更新 README/project docs；待提交推送。

### Phase 1：后端重构为分层应用（下一步）

目标：把 `server/src/routes.ts`、启动入口、数据库和领域服务从“能跑”变成可维护架构。

- [x] `server/src/app.ts`：创建 app、JSON 限制、静态资源、统一错误处理；`bootstrap.ts` 只做进程生命周期。
- [x] `server/src/api/index.ts` 挂载领域路由：account、sync、dashboard、tasks、courses、calendar、planner、automation、notifications、settings。
- [x] 统一响应与校验：`HttpError`/`ZodError` 统一错误响应；登录与新建任务使用 zod 校验（其余写接口逐步补齐）。
- [x] 数据库连接与 schema 初始化拆入 `server/src/core/database.ts` / `schema.ts`，`db.ts` 保留查询/事务辅助。
- [x] 清理 `routes.ts` 单体并拆为 `server/src/api/routes/*.ts`；保留所有现有端点路径。
- [x] 增加 API 契约测试 `server/src/tests/api.test.ts`（health/task/validation/settings）。
- 进度：Phase 1 基本完成，`npm run check` 通过（25/25 单测、前端构建）。

### Phase 2：前端 v2 设计与页面重构（Phase 2A/2B/2C 完成）

目标：不换技术栈，重做设计系统和页面结构，覆盖桌面/手机/极窄屏。

- [x] 新设计 tokens 与基础组件层：`web/src/design/tokens.css`、`web/src/components/ui/PageHeader.tsx`，并接入自动化/设置页面。
- [x] 统一 App 壳：移动端底部导航改为 5 项（今日/任务/课程/日历/我的），“我的”面板收纳自动化/设置/提醒/主题。
- [ ] App 壳继续整理：路由、加载态、全局错误、Toast、主题抽层（移动端导航与更多面板已完成）。
- [ ] 重做 ConnectPage：扫码/密码/Cookie 三模式、窄屏全宽卡片、二维码状态机、可访问性。
- [x] 重做/优化 TodayPage：桌面双栏、手机单列卡片流、极窄屏安全布局（PR #1 已提供，后续继续视觉统一）。
- [x] 重做 Tasks / Courses / CourseDetail / Calendar / Automation / Settings 页面：统一 PageHeader、筛选面板、课程进度/卡片、自动化状态卡、设置面板与窄屏规则。
- [x] 响应式验收：320/375/768/1280 × 6 路由共 24 组合无横向溢出，见 `docs/RESPONSIVE_AUDIT.md`。
- [ ] 保留所有现有 API 行为与任务操作，不回归。

### Phase 3：Android 壳收尾

- [x] Node 24 full 运行时打包与启动参数（无 `--experimental-sqlite` 依赖）。
- [x] 前台服务改为 Android 14+ `specialUse` 类型并声明子类型；避开 `dataSync` 6 小时限制；`largeHeap=true`。
- [x] WebView 错误页、重新连接、外部链接、学习通站点内打开、下载、返回键与退出菜单已实现。
- [x] Node 启动状态机（starting/exited/failed）、错误信息、重试动作 `ACTION_RETRY` 与健康检查提前失败；`filesDir` 数据目录不清空。
- [ ] 真实进程被杀/系统回收后的自动恢复真机验证。
- [ ] arm64-v8a，16 KB 页面（Node 24 `fogtape` 构建已按 16KB 支持）；APK 体积与签名。
- [ ] 真机测试（无真机环境时明确标注未验证项；当前可验证项：构建、签名、清单、打包内容、Node 24 SQLite 符号）。

### Phase 4：学习通能力对标与补充（进行中：已完成题型分类、文本作业、待办日程聚合、限流退避、安全重试、新版测验结构）

来源调研（截至 2026-12-17，全部可继续追踪）：

1. **CN-MRZZJ/bistu-chaoxing-skill**：Python 独立客户端，课程、作业、批量互评、agenda、活动、考试、资料、章节；学习其“学期/课程上下文/批量互评”能力。
2. **Han-maker-wp/chaoxing-mcp**：单文件 HTTP 直连，AES 登录逆向、课程/作业查询、Cookie 持久化；学习其真实 HTTP 协议与加密参数整理方式。
3. **unraous/uxuescript**：Rust + Tauri + Vue，课程任务自动推进、视频/音频/PDF、章节测验、AI 答题、失败批次恢复与限流降级、作业只暂存不自动提交；学习其状态机与恢复策略。
4. **qintaiyang/PassChaoxing**：手机端完整逆向资料，声称 570+ API、20+ 加密算法；作为协议索引/交叉验证来源，不盲抄。
5. **suyu-ops/chaoxing-question-exporter**：20k 行用户脚本，全题型提取导出、字体解密、作业/考试/章节测验/手机端/iframe 适配；学习最新页面结构与题型归类、字体解密。
6. **huxuezha/chaoxing-toolkit**：章节测验 + 视频进度上报流水线，状态追踪、限流降级、服务端 `isPassed` 复核；学习可靠性与“以服务端结果为准”。
7. **szdjf/xxt_auto**：Android 原生壳 + TS 注入脚本，双端架构、AI 视觉题、提交确认闸门；对照我们的壳方案与作业确认策略。
8. **YZH0831/xuexitong-auto-study**：Playwright 真实浏览器、视频/音频/文档/测验、字体混淆解码 + 四级答题链路 + 掉线自愈；学习浏览器兜底与字体解码。

还依赖/参考的原始实现来源（代码历史中已存在）：`chaoxing-fanya`（font_map_table.json）、SocialSisterYi、Samueli924 等；保留来源说明与 GPL-3.0 兼容性检查。

候选能力清单（先做调研再逐项实现，不与现有功能冲突）：

- [x] 待办日程聚合：`GET /api/agenda?days=` 按北京时间返回逾期/今天/未来 N 天/无截止任务与计数；纯函数 `buildAgenda` + fixture 测试。
- [ ] 学期选择与课程上下文统一（当前课程/学期/班级 ID 传递）。
- [ ] 批量互评（有授权前提下）、待批阅/互评状态展示。
- [ ] 作业/考试整卷后台接口取全卷、逐题答案接口、已批阅详情与错题解析。
- [ ] 随堂测验、自测、手机端页面与 iframe 解析扩展。
- [ ] 视频互动题、章节解锁后接续、服务端 `isPassed` 复核。
- [ ] AI 失败批次重试、限流退避、视觉题截图缓存与字体混淆题目复核。
- [ ] 签到/课堂活动能力（如纳入产品范围，先单独确认边界）。
- [ ] 批量导出题目（如纳入产品范围，先单独确认）。

每项实现前在 `docs/CHAIXING_NOTES.md` 记录端点、请求参数、页面结构、验证样本与失败回退。

### Phase 5：验证与发布

- [ ] `npm run check`：类型、单测、构建。
- [ ] `npm run android:apk`：Node 打包 + 运行时准备 + APK。
- [ ] CI 通过；APK v2 签名验证；无敏感文件进入版本库。
- [ ] 更新 README、android/README、架构文档。
- [ ] 清理旧分支/旧包引用，确保 master 单基线。

## 决策记录

- 2026-12-17：放弃远程桌面 WebView 模式，Android 必须本机运行 Node 后端。
- 2026-12-17：放弃 Android 原生 Kotlin 业务重写，改为 nodejs-mobile 内嵌同一 Node 后端。
- 2026-12-17：Node 18 预编译包（JaneaSystems）只适合兼容旧环境；迁移到社区 `fogtape/nodejs-mobile` Node 24 LTS full，管理员已确认可重构 JNI/项目，不要求兼容旧壳。
- 2026-12-17：保持单仓库 `master` 为唯一业务基线，`android-app` 仅同步指向同一提交；不再双基线开发。

- [x] 新版章节测验 `.aiArea > .TiMu.newTiMu` 无 `singleQuesId` 时回退解析；从 `.newTestType` 读取分区题型；fixture 覆盖。
