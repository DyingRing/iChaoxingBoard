# 架构说明

## 总览

课序是本地优先的单用户学习工作台：**一套 Node 后端 + 一套 React 前端**，桌面直接运行，Android 用同一个后端与前端在本机跑。

```
web (React + Vite)                         Android
        │  /api                            WebView → http://127.0.0.1:8787
        ▼                                       ▲
server (Express)                                │
  ├─ app.ts          应用装配：JSON、/api、静态资源、SPA 回退、错误处理
  ├─ bootstrap.ts    监听、后台循环、优雅关闭
  ├─ api/            领域路由 + 校验 + 公共辅助
  ├─ core/           SQLite 连接、schema、HTTP 错误类型
  ├─ chaoxing/       会话、登录、扫码、限速重试、页面解析、字体解密
  ├─ services/       同步、排程、日程、自动化、考试、提醒、AI、通知
  ├─ vault.ts        AES-256-GCM 本地凭据库
  └─ db.ts           SQLite 访问辅助
        │
        ▼
data/study.db + data/vault.enc + data/.master.key + data/ai-traces/
```

Android 侧只有壳：`NodeService`（前台服务）通过 JNI 调用 `node::Start` 运行打包后的 `main.js`，`MainActivity` 在 `/api/health` 就绪后加载 WebView。Kotlin 不实现业务。

## 进程与启动

| 文件 | 职责 |
| --- | --- |
| `server/src/index.ts` | 唯一入口，调用 `startServer()` |
| `server/src/bootstrap.ts` | 监听端口、启动提醒/自动化/自动同步循环，处理 SIGINT/SIGTERM |
| `server/src/app.ts` | `createApp()`：JSON 体积限制、`/api` 挂载、`web/dist` 静态资源、SPA fallback、统一错误处理 |

错误模型：路由与服务抛出 `HttpError`（`core/errors.ts`）或 `ZodError`，`app.ts` 统一转换为 `{ error, code }`；`AuthError` 映射为 401。HTTP 层不再各自拼错误字符串。

请求校验：写接口用 `api/validate.ts` 的 `validateBody(schema)`；登录、新建任务已接入，其余逐步补齐。

## API 分层

`api/index.ts` 只做装配，每个领域一个文件：

| 文件 | 领域 |
| --- | --- |
| `health.ts` | 健康检查 |
| `account.ts` | 账号、登录、Cookie、扫码、登出 |
| `sync.ts` | 触发同步、同步状态 |
| `dashboard.ts` | 今日总览 |
| `agenda.ts` | 逾期/今天/未来 N 天/无截止聚合 |
| `tasks.ts` | 任务列表、创建、更新、详情 |
| `courses.ts` | 课程列表与详情、课程级排程开关 |
| `timetable.ts` | 课表 |
| `calendar.ts` | 月历 |
| `blocks.ts` | 时间块 |
| `planner.ts` | 排程设置与重排 |
| `automation.ts` | 自动化队列、入队、取消、作业提交 |
| `notifications.ts` | 通知列表、已读、测试发送、活动日志 |
| `settings.ts` | 设置读写、账号清理 |

`api/shared.ts` 提供 `route()` 包装、`taskPriorityScore`、`decorateTask`、`listTasks` 等跨领域helper，避免重复实现。

## 数据同步

`services/sync.ts` 把学习通数据写入 SQLite：课程与进度、排名、作业、考试、已完成成绩、章节任务点、课表、课堂活动、通知。同步结果写入 `sync_runs`，失败不覆盖已有数据，带并发锁避免重复跑。

## 自动排程

`services/planner.ts`：先按截止紧迫度、类型权重、置顶、预计用时排序，再填进每日可用时间窗口，避开课表和已锁定的手动块。重排只删除未来未锁定的自动块。

`services/agenda.ts`：纯函数 `buildAgenda(tasks, now, horizonDays)` 按北京时间把有效未完成任务分成 `overdue / today / upcoming / unscheduled`，供 `/api/agenda` 使用。

## 自动化队列

任务记录在 `automation_jobs`，状态：

- `queued` / `running`：排队与执行中
- `awaiting_submit`：答案已保存为草稿，等待用户手动提交
- `manual_required`：需要人工处理
- `failed`：执行失败
- `completed`：成功完成
- `superseded`：已被后续成功结果归档

同一任务出现更新的成功结果后，旧的人工/失败/取消记录归档为 `superseded`；当前活动任务始终通过 `/api/automation/jobs` 返回。

章节任务按类型分派：`video` / `audio` / `document` / `read` / `live` / `work`（章节测验）。未知类型直接转人工，不做猜测。

`services/chapterResume.ts` 持久化任务点状态（表 `chapter_points`）：重试时跳过已成功项，整章仍显示未完成则视为记录过期、全部重跑，章节确认完成后清理。

`services/chapterProgress.ts` 汇总任务点结果（`done` / `awaiting` / `manual` / `failed`）：单个任务点失败不再中断整章，结尾把“可自动重试”与“需人工”分开说明；`failed` 对应队列 `failed` 状态，`manual` 对应 `manual_required`，`awaiting` 对应 `awaiting_submit`。

## 题型识别

`chaoxing/parsers.ts#classifyQuestionType` 是**唯一**题型分类入口，测验、考试、逐题作业共用：

- 具体题型优先于宽泛词：`多项选择/不定项选择` → 多选，`单项选择` → 单选，不会被泛化的“选择题”误判。
- 支持 `选词填空/完形填空` → 填空；`简答/问答/论述/名词解释/计算/程序/材料分析/案例/主观` → 简答。
- 兼容 type code `0/1/2/3/4`。

## 学习通请求层

`chaoxing/client.ts` 统一封装会话与请求：

- CookieJar 复用、响应 Set-Cookie 回写、重定向处理、登录态失效检测。
- 限速：最小请求间隔 320ms，可动态调整。
- 重试策略在 `chaoxing/retry.ts`：`GET/HEAD` 默认重试 3 次，`POST` 默认只发一次（防止作业/考试重复提交），可用 `retry: true` 显式放开（登录、扫码状态轮询）。
- `429/503` 读取 `Retry-After`，退避加倍并临时提高最小间隔，成功后逐步恢复。

## AI 作答与追溯

- 作业、章节测验、考试共用 `services/ai/ask.ts`（OpenAI 兼容请求、多模态图片分组）与 `services/ai/answer.ts`（答案规范化）。
- 图片题先由快模型转写为文本并按指纹缓存到 `ai_transcriptions`，再由强模型盲答；仅当与草稿不一致时二次裁决。
- `ai_traces` 保存题目、选项、图片索引、模型、请求、原始输出、`reasoning_content`、usage、耗时与最终答案；图片落在 `data/ai-traces/media/`，库里只存相对路径。

## 前端结构

- `design/tokens.css`：颜色、字体、间距、圆角、断点等设计令牌，`main.tsx` 先于 `styles.css` 加载。
- `components/Layout.tsx`：桌面侧边栏 + 移动悬浮底栏（5 项）+ “我的”面板 + 通知抽屉。
- `components/ui/PageHeader.tsx`：统一页面标题区，窄屏自动堆叠。
- `pages/*`：8 个页面，全部使用同一套令牌与组件。
- 响应式断点：1180 / 960（切移动导航）/ 720 / 380（极窄屏）。验收记录见 `docs/RESPONSIVE_AUDIT.md`。

## 凭据与隐私

`vault.ts` 用本机 `data/.master.key` 派生密钥，对账号、Cookie、AI Key、通知密钥做 AES-256-GCM 加密。接口只返回“是否已配置”。`data/` 与截图目录默认被 `.gitignore` 排除。

## 测试

`server/src/tests/`：解析器、字体混淆题型、图片题、逐题作业多题型、统一题型分类、考试入口与答案映射、自动排程、日程聚合、请求重试、自动化归档、API 契约。`npm run check` 串起类型检查、测试与前端构建。
