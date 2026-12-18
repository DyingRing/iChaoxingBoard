# PR #2 视频播放重构施工计划（fanya 直接协议 + 并发 + 安全修复）

> 本文件是上下文压缩后的唯一执行清单。任何改动前先读本文件；每完成一项就更新勾选与“验证证据”。
> 分支：`feat/android-background-video`（PR #2，head 来自 `DyingRing/iChaoxingBoard`）。
> 目标：在不丢掉 PR #2 现有真实播放能力的前提下，修掉安全/生命周期 blocker，并把 `chaoxing-fanya` 的直接协议与并发模型整合进来。

## 0. 用户目标与边界

- 目标：视频/音频任务可在后台并发播放，提高完成效率；同时保留 Android WebView/桌面浏览器真实播放作为兜底。
- 用户明确：不讨论合规/平台规则，只按工程目标实现。
- 需要保留：
  - 当前 PR 的 `VideoBackgroundPlayer`、`browserVideo`、`androidVideo` 队列、保活逻辑。
  - 当前项目“一套 Node 后端 + 一套 React 前端 + Android 壳”的单基线。
- 交付要求：
  - 修改提交到 PR 分支 `feat/android-background-video`，不要合并 `main`。
  - 每个阶段有测试或可复现验证；最终 `npm run check` 通过、Android APK 能构建、PR 分支可推送。

## 1. 参考实现：`/home/test19124/Software/chaoxing-fanya`

已读文件：

- `api/base.py`
  - `get_enc`（约 289 行）：MD5 公式 `[clazzId][userid][jobid][objectId][playingTime*1000][d_yHJ!$pdA~5][duration*1000][0_duration]`
  - `video_progress_log`（约 294 行）：请求 `/mooc-ans/multimedia/log/a/{cpi}/{dtoken}`，参数包含 `playingTime/duration/clipTime/objectId/otherInfo/courseId/jobid/userid/isdrag/view/enc/dtype/rt`，以及条件参数 `videoFaceCaptureEnc/attDuration/attDurationEnc`；`rt` 可从 `otherinfo` 的 `-rt_1/-rt_d` 推断；403 时切换 rt 重试。
  - `study_video`（约 457 行）：`/ananas/status/{objectid}` 取 `duration/dtoken/crc/key`；本地按倍速推进 `play_time`；先上报当前进度再到完整时长；30-90 秒随机间隔上报；403 最多重试 2 次并刷新 status/dtoken。
  - `video_log_limiter = RateLimiter(2)`（约 124 行）：全局限速，避免进度上报触发风控。
  - 注意：`_recover_after_forbidden` 里账号密码自动重登被 `FIXME: Temporarily disabled for multithreading support` 禁用（约 446 行），说明共享 session 并发需要额外设计。
- `main.py`
  - `jobs` 默认 4（约 77 行），`ThreadPoolExecutor(max_workers=5)`（约 422 行）处理章节内任务点；`PriorityQueue` + `retry_queue`；错误重试上限 5。
- `app.py`
  - 并发 jobs 限制 1-10（约 616 行）；`CHAOXING_LOCK` 保护共享 Chaoxing 实例（约 89 行）。

### 可借鉴结论

1. 直接协议比每个视频起一个隐藏 WebView 更轻，适合并发；每个视频独立获取 `dtoken`/`status`，不要共享播放 token。
2. 必须带全 fanya 的条件参数（尤其 `rt/crc/key/attDuration*`），并处理 403 重试/刷新。
3. 并发要有全局 rate limiter，不能简单把线程数乘大。
4. 不能共享一个未加保护的 `requests.Session`-等价对象；Node 侧每个 worker 应使用独立 `ChaoxingClient`（或受保护 session）并合并回 Cookie。
5. 当前 Node `processVideo` 只有 WebView/浏览器路径，没有 fanya 的直接协议；这是要新增的主路径。

## 2. 当前技术问题（来自 PR 审阅）

### Blocker

- B1 `server/src/api/routes/android.ts` 无认证、非 Android 也挂载；`GET /android/video/requests/:id` 返回完整 Cookie。
- B2 `VideoBackgroundPlayer.kt` 的 `StudyBridge` 不校验来源/nonce，任意页面可发 `{"event":"passed"}`。
- B3 `playVideoOnAndroid` Promise 无超时/取消；取消自动化任务只改数据库，不停止 WebView/浏览器；队列可被永久占用。

### 高优先级

- H1 WebView：`MIXED_CONTENT_ALWAYS_ALLOW`、`allowContentAccess=true`、第三方 Cookie 全开；登出/切换账号不清理 CookieManager。
- H2 桌面端强依赖 Edge/Chrome，缺浏览器时所有视频失败，无启动探测/明确提示。
- H3 Android `NodeService` 只有单个 `activeVideoId` + 单 `VideoBackgroundPlayer`，无法并发；`listPending` 不能原子 claim。
- H4 `automation.ts` 的正则 `nodeId_([^-_\s]+)` 比旧逻辑窄，需显式传递 `knowledgeId`。
- H5 章节分页固定 `0..3`；长章节可能漏视频。
- H6 `browserVideo` 只监听当前 CDP session 的 `/multimedia/log` 响应，iframe/OOPIF 情况可能漏判。
- H7 测试仅覆盖内存队列 happy path；无认证/超时/取消/桥接/协议参数/并发测试。

## 3. 目标架构

```
automation.ts processVideo
  ├─ VideoTaskRunner（统一接口）
  │   ├─ DirectVideoReporter（新增，fanya 风格，默认优先）
  │   ├─ BrowserVideoPlayer（桌面兜底，现有）
  │   └─ AndroidVideoBridge（Android WebView 兜底，现有扩展多实例）
  ├─ videoScheduler（新增）
  │   ├─ 全局并发信号量（STUDY_VIDEO_CONCURRENCY）
  │   ├─ 全局 rate limiter（按请求/上报间隔）
  │   ├─ 任务状态 queued/running/retrying/passed/cancelled
  │   └─ 超时、abort、取消回调
  └─ 章节任务点结果汇总（已有）

Android:
NodeService
  ├─ bridgeToken（每服务实例随机）
  ├─ 多个 VideoBackgroundPlayer（按 requestId，受 slot 上限）
  ├─ pending/claim/progress/result 带 token
  └─ logout/account switch 清理 CookieManager

server API:
  /api/android/video/* 仅 Android 壳 + X-Study-Bridge-Token 可访问
```

## 4. 分阶段执行清单

### Phase A：先写计划、基线确认（本文件）
- [x] 恢复仓库到 `/home/test19124/桌面/项目/学习通面板`
- [x] 拉取 fork `DyingRing/iChaoxingBoard` 的 PR 分支 `feat/android-background-video`（b8927b1）
- [x] 写入本计划文件

### Phase B：PR #2 安全与生命周期修复
- [x] B1 Android 桥接 token：
  - NodeService 生成每实例随机 token，设置 `STUDY_ANDROID_BRIDGE_TOKEN` 给 Node；
  - `LocalApi` 所有 GET/POST 加 `X-Study-Bridge-Token`；
  - `server/src/api/routes/android.ts` 仅 `isAndroidShell()` 且 token 匹配才放行，非 Android 返回 404。
  - Cookie 不再对普通调用方可见；token 不写日志。
- [x] B2 Bridge 防伪：
  - `StudyBridge.post(payload, nonce)`；Native 校验每实例 nonce 和当前页面 origin；
  - 只接受 `https://*.chaoxing.com` 页面；离开域时拒绝；
  - JS 端使用非全局 nonce 变量；`passed` 不作为唯一依据（章节结束仍服务端回查）。
- [x] B3 超时/取消：
  - `playVideoOnAndroid` 加最大等待/心跳超时（可配置），清 interval；
  - `cancelAndroidVideo(id)` / `cancelAllAndroidVideos()`；
  - `/api/automation/jobs/:id/cancel` 联动取消当前视频；
  - NodeService 通知栏“停止挂课”仅取消当前 request，可扩展到多实例。
- [x] H1 WebView 安全（已收紧 mixedContent/allowContentAccess；NodeService 轮询账号状态，登出/失效/切账号取消播放并清理 CookieManager）：
  - `MIXED_CONTENT_NEVER_ALLOW`，关闭不必要的 `allowContentAccess`；
  - 控制第三方 Cookie 范围；
  - 登出/切换账号清理 CookieManager / WebView data。
- [x] H3 Android 多实例：
  - `activeVideoId` 改为 `Map<requestId, VideoBackgroundPlayer>`，slot 上限 `VIDEO_MAX_CONCURRENCY`；
  - `listPending` 改为原子 claim（只给一个 worker）；已 claim 的租约超时可回收；
  - notification 聚合显示。
- [x] 增加对应单测、构建检查（`androidBridge.test.ts`、`androidVideo.test.ts`、`directVideo.test.ts` 等；当前 49/49）。

### Phase C：fanya 直接协议
- [x] 新增 `server/src/services/directVideo.ts`：
  - `getVideoStatus(client, course, objectId)`；
  - `buildDirectLogParams`：完整字段与 `enc`；从 `otherInfo` 解析 `rt`；
  - `isPassed`、403 状态识别、重试状态返回。
- [x] 403 恢复：
  - 刷新 status 拿新 `dtoken`/`duration`/`playTime`；
  - 切换 `rt`（0.9/1）；
  - 重试最多 2 次，记录明确日志；
  - 遵守全局速率限制（参考 fanya 2s/次，可配置）。
- [x] `processVideo` 增加 `STUDY_VIDEO_MODE=auto|direct|browser|android-webview`：
  - `auto` 默认：direct 优先，403/接口不可用时按环境回退 browser（桌面）或 Android WebView；
  - 保留现有 browser/Android 路径作为 fallback。
- [x] 每个请求独立 status/dtoken；当前章节内并发共享 client 但上报由全局限速串行。
- [x] 直接协议 fixture 单测（enc、参数、rt、403 重试、状态归一化）。

### Phase D：并发调度
- [x] 新增 `server/src/services/videoScheduler.ts`：
  - `mapLimit(items, limit, worker)` 或 semaphore；
  - `STUDY_VIDEO_CONCURRENCY`：桌面默认 3、Android 默认 1（direct 可调 2）；
  - 全局 `RateLimiter`（按上报间隔，不仅按 worker）；
  - 每任务 timeout/cancel token，取消后释放 slot；
  - 结果状态并入现有 `ChapterPointResult`。
- [x] `automation.ts` 章节内视频任务改为并发（非视频任务保持顺序）；结果汇入任务点级汇总。
- [x] 全局视频并发：`mapVideoLimit` + `Semaphore` 跨章节共享 `STUDY_VIDEO_CONCURRENCY`；`drainQueue` 改为多 worker，`STUDY_AUTOMATION_CONCURRENCY` 默认 2（最大 6）。
- [x] 并发测试：`mapLimit`/`mapVideoLimit` 并发上限、direct 协议 403 恢复、Android/direct/browser 取消信号；当前 52/52。

- [x] 桌面浏览器/直接协议取消联动：`processJob` 维护 AbortController，automation cancel 调用 `abortAutomationJob`，browserVideo 与 directVideo 在等待/循环中检查 signal；节点取消后不再覆盖 cancelled 状态。
- [x] 真机不可用条件记录：当前环境没有 Android 真机/模拟器（`adb devices` 为空或不可用），真机并发/后台实测保留为手工验收项，不伪造验证结论。

### Phase E：验证与文档
- [x] `npm run check`（当前 49/49；类型检查/前端 build 通过）。
- [x] Android APK 构建（Kotlin 编译通过；Release APK 37MB 构建成功，v2 签名）。
- [x] 更新 `docs/CHAOXING_NOTES.md`、`docs/REFACTOR_PLAN.md`、`README.md`、`android/README.md`：描述 direct 模式、并发设置、安全 token、超时、回退。
- [x] 环境核验：`adb devices` 为空且无 Android emulator；真机并发、后台、403 恢复保留为手工验收项，未伪造验证结果。
- [x] `git diff --check`、提交到 `feat/android-background-video` 并推送 fork 分支（PR #2 已更新，commit 3132a0f）。

## 5. 默认配置（草案）

| 配置 | 默认 | 说明 |
| --- | --- | --- |
| `STUDY_VIDEO_MODE` | `auto` | direct 优先，失败回退 browser/android-webview |
| `STUDY_VIDEO_CONCURRENCY` | `3` 桌面 / `1` Android | 同时执行视频数 |
| `STUDY_VIDEO_SPEED` | `1` | 直接协议/浏览器倍速，限制 0.5–4 |
| `STUDY_VIDEO_REPORT_INTERVAL_MS` | `2000` | 全局上报最小间隔 |
| `STUDY_VIDEO_MAX_WAIT_MS` | 按视频时长计算 | 超时保护 |
| `STUDY_ANDROID_BRIDGE_TOKEN` | 随机 | 仅 Android Node 环境 |

## 6. 验证命令

```bash
cd /home/test19124/桌面/项目/学习通面板
npm run check
npm run android:node
cd android && gradle :app:assembleRelease --no-daemon
```

> 当前状态：Phase A/B/C/D/E 工程项全部完成（52/52 测试、Kotlin 编译、Release APK 构建、PR 分支推送）；仅 Android 真机实测受当前环境无设备限制，保留明确的手工验收项。
