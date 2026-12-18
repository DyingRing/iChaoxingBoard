# 参与贡献

感谢你愿意改进课序。提交代码前请先确认以下事项。

## 开发环境

- Node.js `>= 22.16.0`（使用内置 `node:sqlite`）
- npm

```bash
npm ci
npm run check
```

`npm run check` 会依次运行服务端与前端类型检查、单元测试和前端构建。

## 提交前检查

1. 不提交 `data/`、`vault.enc`、`.master.key`、`study.db`、真实 Cookie、账号密码或 AI Key。
2. 不提交包含真实课程名、教师名、成绩、排名或个人信息的截图；仓库默认忽略 `docs/screenshots/`。
3. 不提交 `android/local-signing/`、生成的 `android/app/src/main/assets/nodejs-project/`、`android/app/src/main/jniLibs/`、`android/app/libnode/`。
4. 新增解析器、自动化分支或状态流转时，在 `server/src/tests/` 补充脱敏 fixture 测试。
5. 保持现有 TypeScript 风格：2 空格缩进、单引号、语句末尾分号、文件末尾换行。
6. 涉及数据库结构时，在 `server/src/core/schema.ts` 中同时提供旧库升级逻辑。
7. 提交信息使用 `feat:` / `fix:` / `docs:` / `refactor:` / `chore:` 前缀。

## 分支与提交

- 唯一基线是 `main`，直接在 `main` 上开发或以短生命周期分支合并回 `main`。
- 不要新建长期并行的 Android 业务分支：桌面端与 Android 端必须共用同一提交。

## 安全与隐私

本项目是本地优先工具，不包含对外多用户认证。不要在 Issue、PR 或截图中附带真实学习通账号、Cookie、AI Key、课程成绩或学校个人信息。发现敏感信息泄露时，请先参考 [SECURITY.md](./SECURITY.md)。

## 代码结构

| 位置 | 内容 |
| --- | --- |
| `server/src/app.ts` / `bootstrap.ts` / `index.ts` | 应用装配与进程生命周期 |
| `server/src/api/routes/` | 领域 REST 路由 |
| `server/src/core/` | SQLite 连接、schema、HTTP 错误类型 |
| `server/src/chaoxing/` | 学习通请求、解析、字体、重试 |
| `server/src/services/` | 同步、排程、日程、自动化、考试、AI、提醒、通知 |
| `web/src/design/` + `components/ui/` | 设计令牌与基础组件 |
| `web/src/pages/` | 页面 |
| `android/` | Kotlin 壳（服务、JNI、WebView） |

更完整的模块说明见 [docs/ARCHITECTURE.md](./docs/ARCHITECTURE.md)。
