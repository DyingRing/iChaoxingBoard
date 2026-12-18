# 响应式验收记录

- 日期：2026-12-18
- 环境：Linux + Chromium 无头浏览器 + 本地演示数据服务（临时 `STUDY_DATA_DIR`，脱敏假数据）
- 视口：320×900、375×900、768×900、1280×900
- 路由：`/`、`/tasks`、`/courses`、`/calendar`、`/automation`、`/settings`
- 判定：`document.documentElement.scrollWidth` 与 `document.body.scrollWidth` 不得大于视口宽度 + 1px

## 结果

| 视口 | `/` | `/tasks` | `/courses` | `/calendar` | `/automation` | `/settings` |
| --- | --- | --- | --- | --- | --- | --- |
| 320 | 通过 | 通过 | 通过 | 通过 | 通过 | 通过 |
| 375 | 通过 | 通过 | 通过 | 通过 | 通过 | 通过 |
| 768 | 通过 | 通过 | 通过 | 通过 | 通过 | 通过 |
| 1280 | 通过 | 通过 | 通过 | 通过 | 通过 | 通过 |

共 24 个组合，横向溢出 **0** 项。

## 关键断点

| 断点 | 行为 |
| --- | --- |
| ≤ 1180px | 自动化状态卡改为 3 列 |
| ≤ 960px | 隐藏桌面侧边栏，启用悬浮 5 项底栏，主区留出底部安全区 |
| ≤ 720px | 页面单列、筛选条横向滚动、设置分区导航变胶囊、状态卡 2 列 |
| ≤ 380px | 页边距收紧至 12px、标题降级到 24px、底栏间距压缩、统计卡保持 2 列不溢出 |

## 说明

- 本记录覆盖布局溢出与静态可见状态；交互点击、真机 WebView、Node 24 运行时仍需真机验证（见 [REFACTOR_PLAN.md](./REFACTOR_PLAN.md) Phase 3）。
- 复测方式：以临时数据目录启动 `npm run start -w server`，用无头浏览器按上表视口与路由测量 `scrollWidth`。
