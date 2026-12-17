# 课序 Android 壳（独立于手机后端）

Android 端不再复制桌面端后端。它是桌面后端的 WebView 壳：

- 桌面端运行同一个 Node 后端和 React 前端；
- Android 只负责配置后端地址、展示完整 Web 工作台、处理返回键和外部链接；
- 同步、扫码登录、AI 答题、自动化、通知和 SQLite 数据都只有桌面端一份实现；
- 不再需要 Android 本地 Kotlin 后端、本地 AI Key 或机房服务。

## 首次使用

在电脑项目目录启动桌面后端，并允许局域网访问：

```bash
# 在仓库根目录
HOST=0.0.0.0 PORT=8787 ./start.sh
```

然后在 Android 壳的“桌面后端地址”填写电脑局域网地址，例如：

```text
http://192.168.1.100:8787
```

手机和电脑必须连接同一个 Wi-Fi，电脑防火墙允许 8787 端口。App 会请求 `/api/health` 校验后端后保存地址。

> 安全提醒：桌面端默认只监听 127.0.0.1；`HOST=0.0.0.0` 仅建议在可信局域网使用，不要直接把 8787 端口暴露到公网。

## 已移除

- Kotlin 版 `ChaoxingClient`、AI 客户端、自动化和前台服务
- Android 本地 SQLite、Keystore 凭据库与通知发送实现
- Android 端独立字体映射表和页面交互 Activity
- Android 同步/自动化队列与桌面端不一致的业务逻辑

## 构建

```bash
cd android
gradle :app:assembleRelease --no-daemon
```

需要 JDK 17、Android SDK Platform 34、Build-Tools 34.0.0 与 Gradle 8.7；`JAVA_HOME` / `ANDROID_HOME` 按本机环境配置。

产物：

```text
android/app/build/outputs/apk/release/app-release.apk
```

包名：`cn.openwtu.ichaoxingboard`  
版本：`2.0.0`  
最低系统：Android 10（API 29）  
目标系统：Android 14（API 34）

## Release 签名

本地 keystore 位于 `android/local-signing/release.jks` 和 `android/local-signing/keystore.properties`，不进入版本库，升级安装时保留这两个文件。

## 交互

- 系统返回键：WebView 可后退时后退，否则弹出菜单；
- 菜单：刷新页面、切换桌面服务器、退出应用；
- 后端不可达：显示内置错误页，可点“重新连接”；
- 站外链接使用系统浏览器打开，学习通相关域名留在壳内。

## 当前约束

Android 壳与桌面端共用同一个 `master` 基线和同一套后端/前端；不再维护独立 Android 后端分支。
