# 配置与部署

## 环境变量

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `HOST` | `127.0.0.1` | 监听地址；不要直接暴露到公网 |
| `PORT` | `8787` | HTTP 端口 |
| `STUDY_DATA_DIR` | `<项目>/data` | SQLite、凭据库、AI 图片与日志目录 |
| `STUDY_WEB_DIST` | `<项目>/web/dist` | 前端构建产物目录（Android 壳指向 assets 复制目录） |
| `DESKTOP_NOTIFY` | 未设置 | 置 `0` 关闭桌面 `notify-send`（Android 壳使用） |
| `STUDY_VIDEO_MODE` | `auto` | 视频路径：`auto` / `direct` / `browser` / `android-webview` |
| `STUDY_VIDEO_FORCE_DIRECT` | 未设置 | 置 `1` 时即使有互动题元数据也走 direct |
| `STUDY_VIDEO_SPEED` | `1` | 播放倍速，限制在 0.5–4 |
| `STUDY_VIDEO_CONCURRENCY` | 桌面 `3` / Android `1` | 全局视频并发，最大 12 |
| `STUDY_AUTOMATION_CONCURRENCY` | `2` | 自动化 worker 数，最大 6 |
| `STUDY_VIDEO_REPORT_INTERVAL_MS` | `2000` | 全局视频上报最小间隔，最小 250ms |
| `STUDY_VIDEO_REPORT_MIN_SECONDS` | `30` | 连续播放上报间隔下限（秒） |
| `STUDY_VIDEO_REPORT_MAX_SECONDS` | `90` | 连续播放上报间隔上限（秒） |
| `STUDY_VIDEO_SINGLE_PACKET` | 自动探测 | `1` 强制尝试单包 `isdrag=4`，`0` 禁用；默认只有任务/状态明确 `enableFastForward` 时才尝试 |
| `STUDY_VIDEO_MAX_WAIT_MS` | `7200000` | Android 播放请求最长等待（2 小时），最小 30 秒 |
| `STUDY_VIDEO_LEASE_MS` | `90000` | Android 播放请求租约（90 秒），最小 30 秒 |
| `STUDY_BROWSER_PATH` / `BROWSER_PATH` / `CHROME_PATH` | 自动查找 | 指定桌面无头浏览器可执行文件 |
| `STUDY_ANDROID_SHELL` | 未设置 | Android 壳内部设为 `1`，一般无需手动配置 |
| `STUDY_ANDROID_BRIDGE_TOKEN` | 未设置 | Android 壳每实例随机 token，用于 `/api/android/video/*` 鉴权 |
| `STUDY_AI_VOTE_N` | `3` | 单选/多选/填空 AI 独立采样次数；判断由下项控制 |
| `STUDY_AI_VOTE_JUDGE` | `5` | 判断题独立采样次数；冲突/有效样本不足返回空并转人工 |

运行时要求：Node ≥ 22.16（`node:sqlite`）。Android 壳内嵌 Node 24.22.1 LTS，不需要外部 Node。

## AI 模型与请求参数

这些配置在“设置 → AI 答题”页面保存到本机加密保险库，不是环境变量：

| 字段 | 默认 | 说明 |
| --- | --- | --- |
| 主模型 | `deepseek-chat` | 章节测验、独立作业、考试、视频弹题使用 |
| 图片转写模型 | 回退主模型 | 草稿检查时把题目图片转成文本 |
| 独立复核模型 | 回退主模型 | 草稿检查时独立作答 |
| 答案裁决模型 | 回退复核模型 | 草稿检查结果不一致时裁决 |
| 思考模式 | 开启 | 是否发送 `thinking: { type: "enabled" }` |
| 温度 | `0.1` | 0–2 |
| 单次请求超时 | `120000` ms | 5000–600000 ms，仅单次 AI HTTP 请求 |


项目不会自动加载 `.env`，请通过 shell、systemd 或容器环境变量注入。

## 本地运行

```bash
npm ci
npm run check
./start.sh
```

或：

```bash
npm run build
npm run start -w server
```

开发模式：

```bash
npm run dev     # 后端 8787 + Vite 5173
```

## Android 数据目录

Android 壳由 `NodeService` 注入：

| 变量 | 值 |
| --- | --- |
| `STUDY_DATA_DIR` | `filesDir/node-data` |
| `STUDY_WEB_DIST` | `filesDir/nodejs-project/web` |
| `HOME` / `TMPDIR` | `filesDir/node-data` / `cacheDir` |
| `HOST` / `PORT` | `127.0.0.1` / `8787` |
| `DESKTOP_NOTIFY` | `0` |

应用升级保留数据；系统“清除应用数据”会一并删除 `study.db`、`vault.enc` 与主密钥。

## systemd 示例

```ini
[Unit]
Description=Chaoxing Study Dashboard
After=network.target

[Service]
Type=simple
WorkingDirectory=/opt/chaoxing-study-dashboard
Environment=HOST=127.0.0.1
Environment=PORT=8787
Environment=STUDY_DATA_DIR=/var/lib/study-dashboard
ExecStart=/usr/bin/npm run start -w server
Restart=on-failure

[Install]
WantedBy=multi-user.target
```

`/var/lib/study-dashboard` 只允许运行用户读写。远程访问应放在 HTTPS 反向代理与认证之后。

## 备份

至少备份 `study.db`（含 WAL 时一并备份）、`vault.enc` 与 `.master.key`。后两者分开存放，避免一份备份同时泄露密文和主密钥。

## 端口与访问边界

面板默认只监听 `127.0.0.1:8787`，没有内置对外用户体系。不要把 8787 直接暴露到公网：面板内含学习通任务、成绩与已配置的推送通道。
