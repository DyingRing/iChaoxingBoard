# 课序 Android 兼容壳（内嵌 Node 后端）

Android 端不是第二套业务实现，而是桌面代码的兼容壳：

- **一套后端**：`server/` 的 Node/TypeScript 后端；
- **一套前端**：`web/` 的 React + Vite 前端；
- **Android 壳**：用 nodejs-mobile 的 Node 24.22.1 LTS 完整运行时装在手机本机 `127.0.0.1:8787`，WebView 加载同一套前端；
- **桌面部署**：直接运行仓库根目录的 `./start.sh`，与 Android 共用代码与 API，各自使用本机数据；
- **一条基线**：`main`。

## 架构

| 组件 | 职责 |
| --- | --- |
| `scripts/build-android-node.mjs` | esbuild 把 `server/src/index.ts` 打包为 `assets/nodejs-project/main.js`，并复制 `web/dist` 与字体映射表 |
| `scripts/prepare-android-node-runtime.sh` | 下载 `fogtape/nodejs-mobile` v24.22.1-0 **full** 运行时（lite 不含 `node:sqlite`），提取 arm64 `libnode.so` 与头文件 |
| `NodeService.kt` | Android 14+ `specialUse` 前台服务；复制 assets 到 `filesDir`，注入环境变量，启动 Node 线程 |
| `NodeRunner.kt` + `cpp/native-lib.cpp` | JNI 调用 `node::Start` |
| `MainActivity.kt` | 等待 `/api/health` 就绪后加载全屏 WebView |

### 启动状态机

`NodeService` 对外暴露状态：`stopped` / `starting` / `exited` / `failed`，以及 `lastError`。

- Node 退出码非 0 → 状态 `failed`，记录“Node 后端异常退出（退出码 N）”。
- `MainActivity` 的健康检查轮询在检测到 `failed`/`exited` 时立即结束，展示具体原因并提供“重试”。
- 重试通过 `ACTION_RETRY` 真正重启 Node 线程，不是只重发健康检查。

### 为什么用 `specialUse`

`dataSync` 类型的在前台服务在 Android 15 上有累计时长限制，长时间跑本机后端会被系统中断。因此改用 `foregroundServiceType="specialUse"` 并声明 `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`，同时开启 `largeHeap` 给 Node + WebView 更多内存。

## 构建

环境要求：

- JDK 17
- Android SDK Platform 34、Build-Tools 34.0.0
- Android NDK `27.3.13750724`、CMake `3.22.1`（Node 24 头文件需要 C++20）
- Gradle 8.7
- 首次构建需联网下载 Node 24 移动运行时（约 108 MB）与 npm 依赖

```bash
npm ci
npm run android:apk
```

分步：

```bash
npm run build          # 构建 React 前端
npm run android:node   # 打包 Node 后端与前端资源
npm run android:runtime# 下载 nodejs-mobile libnode.so 与头文件
cd android && ./gradlew :app:assembleRelease
```

环境变量示例：

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
```

产物：

```text
android/app/build/outputs/apk/release/app-release.apk
```

## 运行时行为

- 首次启动请求通知权限（Android 13+），`NodeService` 以前台服务保持后端存活。
- 本地 API 固定 `http://127.0.0.1:8787`；WebView 不访问外部桌面地址。
- 学习通登录/扫码页面在 WebView 内打开；站外链接交给系统浏览器。
- 返回键：WebView 有历史时后退，否则弹出“刷新页面 / 退出应用”。
- 后端加载失败时显示错误页与“重新连接”。
- 数据目录 `filesDir/node-data` 应用升级保留；清除应用数据会删除 `study.db`、`vault.enc` 与主密钥。

## 已验证 / 未验证

已在构建环境验证：

- Release APK 构建成功，约 37 MB，v2 签名有效。
- 清单包含 `FOREGROUND_SERVICE_SPECIAL_USE`、`foregroundServiceType="specialUse"`、`largeHeap=true`。
- APK 内含 `lib/arm64-v8a/libnode.so`、`libnative-lib.so`、`libc++_shared.so`、`assets/nodejs-project/main.js` 与前端资源。

仍需真机验证：

- 首次安装启动、Node 24 运行时实际起服务、`node:sqlite` 读写。
- WebView 渲染、学习通扫码登录、自动化完整链路。
- 后台被杀/系统回收后的自动恢复。

## 已知限制

- 社区维护的 `fogtape/nodejs-mobile` Node 24 LTS 完整运行时属预发布构建，需真机确认完整兼容性。
- `libnode.so` 体积大，APK 约 37 MB；后续可评估剥离调试信息或按 ABI 拆分。
- 仅打包 `arm64-v8a`；32 位设备需自行补 `armeabi-v7a` 的 `libnode.so` 并在 `build.gradle.kts` 放开 ABI。
- 桌面 `notify-send` 在手机上关闭（`DESKTOP_NOTIFY=0`），改用页面通知与 IM/Webhook/邮件通道。

## 签名

本地 Release keystore 位于 `android/local-signing/release.jks` 与 `keystore.properties`，**不进入版本库**；覆盖安装升级时必须保留。

- applicationId：`cn.openwtu.ichaoxingboard`
- 最低系统：Android 10（API 29）
- 目标系统：Android 14（API 34）
- versionName `2.0.0` / versionCode `2`
