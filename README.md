# Yafin

原生 Android Jellyfin 播放器。参考 Yamby 的海报媒体库和观看体验，采用清新明亮与深色双主题界面，媒体库只对接 Jellyfin。

支持 Android 8.0 及以上的手机和平板，使用 Kotlin、Jetpack Compose 和 AndroidX Media3。

## 已实现

- Jellyfin 地址、用户名和密码登录，支持反向代理的 `/jellyfin/` 等路径。
- 首页海报每 5 秒自动轮播，海报右下角的饼图从满到空显示切换倒计时，支持手动切换；继续观看、下一集、最近添加的电影与剧集。
- 媒体库分页浏览、排序、搜索、收藏和看完状态。
- 影片简介、演员、季和集选择。
- 详情页右上角菜单可刷新 Jellyfin 元数据，支持补全缺失信息、重新获取元数据及单独替换图片；需要管理员权限。
- 视频直连、服务器直传、HLS 转码；按失败原因尝试服务器读取、音频转码或视频转码。
- 字幕、音轨、倍速、进度拖动、双击前进/后退十秒、画面比例与控制锁定。
- Jellyfin 播放开始、暂停、进度与结束同步，退出时清理转码会话。
- 系统支持时可使用画中画。
- Jellyfin 媒体库中的 STRM，以及无需登录的本地 STRM 文件播放。

密码不会保存。Jellyfin 访问令牌使用 Android Keystore 加密保存；跨域跳转播放时不会把 Jellyfin 鉴权头发送给外部视频站点。

## 使用

从 [GitHub Releases](https://github.com/qy-agent/yafin/releases) 下载签名 Release APK，或者自行构建下方的 APK。Debug APK 可从 GitHub Actions 的构建产物下载。

Release 与此前的 Debug 使用不同签名。如果已安装此前的 Debug，需要先卸载再安装 Release；卸载会清除本机登录状态和设置，Jellyfin 服务器上的媒体与观看记录仍可重新加载。

打开应用，输入 `http://192.168.1.10:8096` 或你的 HTTPS Jellyfin 地址，再输入 Jellyfin 用户名和密码。影片、海报和字幕来自自己的服务器。

在局域网中可以使用 HTTP。HTTPS 需要受 Android 系统信任的证书，推荐使用有效的公共证书。

在影片或剧集详情页打开右上角菜单，点击“刷新元数据”，选择补全缺失信息或重新获取元数据，也可单独选择替换现有图片。默认补全缺失信息。Jellyfin 接受请求后在后台处理，完成后点击“重新加载详情”查看结果。首页和媒体库的刷新按钮用于重新读取列表。

设置页按账户、外观、播放和本地播放分组；点击设置项可选择主题、推荐方式、码率或字幕。详情页的“从头播放”和看完标记也在右上角菜单中。

[界面调整前后对比](docs/screenshots/ui-comparison.png)，截图使用模拟 Jellyfin 数据。

## STRM

**媒体库中的 STRM：** 先让 Jellyfin 扫描 `.strm` 文件并识别为电影或剧集。在 Yafin 中打开影片直接播放；如果服务器返回远程媒体地址和 `RequiredHttpHeaders`，播放器会使用它们。

**本地 STRM：** 登录页或“设置 → 打开 STRM 文件”选择文件。文件使用 UTF-8，第一条非空、非注释行填写 HTTP/HTTPS 视频地址。支持 MP4、MKV 等可解码的视频，也支持 HLS、DASH；支持 302 跳转，例如 AList 直链。

```text
https://media.example.com/movie.mkv
```

需要请求头时，可使用 Kodi 常见写法。请求头的值使用 URL 编码，视频地址本身的签名参数保持原样。

```text
https://media.example.com/movie.mkv|User-Agent=Mozilla%2F5.0&Referer=https%3A%2F%2Fmedia.example.com%2F
```

也支持 `#EXTVLCOPT:http-user-agent=` 与 `#EXTVLCOPT:http-referrer=`。`Cookie` 或外部 `Authorization` 只向原始视频地址的源站发送；`User-Agent`、`Referer` 可以随 302 跳转继续使用。文件中的 `Range` 和连接控制头不会覆盖播放器请求。

STRM 文件上限为 64 KiB。设备不能访问 Jellyfin 服务器上的 `/mnt/...`、Windows 盘符等本地路径；这类资源需通过 Jellyfin 的播放接口读取。本地 STRM 没有对应的 Jellyfin 条目，因此不提供服务器转码和进度同步。

播放会话内短时复用格式探测和 302 跳转结果，直链失效时重新访问原始地址。普通视频按码率和设备内存保留最多 10 秒后退缓冲，并使用上限 128 MiB 的临时磁盘缓存复用当前播放已读取的片段；系统可以清理缓存。HLS/DASH 清单继续从网络读取。媒体库起播并行获取影片详情与播放信息，重试、切换 HDR 和服务器音轨时复用详情。

## 构建

需要 JDK 21、Android SDK 35、Build Tools 35.0.0。用 Android Studio 打开此目录即可同步项目，也可以使用命令行：

本机已配置位于项目外的共享环境：`/home/yqs/.local/share/android-toolchain/`。在终端运行 `source "$HOME/.local/share/android-toolchain/env.sh"`，或在项目目录使用 `with-android-env ./gradlew assembleDebug`。其他 Android 项目可复用相同的 JDK、SDK 和 Gradle 缓存，详情见 [本机共享构建环境](docs/build-environment.md)。

```bash
# local.properties 填写自己的 SDK 路径，例如：
# sdk.dir=/home/you/Android/Sdk

./gradlew testDebugUnitTest lintDebug assembleDebug
```

APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。仓库包含 Gradle Wrapper 和 GitHub Actions 构建配置；将代码推送到自己的 GitHub 仓库后，可从 Actions 下载构建产物。

### Release

Release 启用 R8 代码优化、混淆和资源压缩。将 `keystore.properties.example` 复制为 `keystore.properties`，填入自己的密钥路径、别名与密码，然后构建：

```bash
./gradlew testReleaseUnitTest lintRelease assembleRelease
```

配置签名后，APK 位于 `app/build/outputs/apk/release/app-release.apk`；未配置签名时输出 `app-release-unsigned.apk`，需要签名才能安装。相对的密钥路径从项目根目录解析。

`keystore.properties` 和密钥文件不包含在源码包中，也已加入 Git 忽略规则。后续版本需保留相同签名才能覆盖升级。当前 Release 的构建、签名和验证记录见 [发布版本记录](docs/release.md)。

### GitHub Releases 自动发布

普通分支推送和 Pull Request 继续构建 Debug APK。配置发布签名 Secrets 后，推送与 `versionName` 一致的 `v*` 标签（例如 `v0.1.8`），会自动执行 Release 单元测试、Lint、R8 构建和签名验证，再把 APK 与 `SHA256SUMS` 上传到 GitHub Releases。混淆映射保存在对应 Actions 的构建产物中。

也可以在 Actions 中手动运行 **Android Release**，输入已存在的版本标签。签名 Secrets 和发布命令见 [GitHub Releases 配置](docs/github-releases.md)。

## 验证与边界

单元测试覆盖 Jellyfin 登录、分页、元数据刷新参数与权限反馈、转码协商、进度单位、STRM 解析、签名参数、请求头和跨域 302 跳转。真实服务器的格式、转码权限和网盘直链有效期仍会影响实际播放。

80 项单元测试和静态检查已通过。此前的 Android 11 模拟器验证了 STRM 302 播放、请求头、字幕、倍速、续播、进度回写、登录恢复和自动 HLS 转码。详细记录与界面截图见 [验证记录](docs/verification.md)。

Media3 使用设备可用的解码器；HEVC、AV1、HDR 等取决于硬件与 Android 版本。DTS/TrueHD 等不兼容音轨可交由 Jellyfin 转码。ASS 字幕支持基础渲染，PGS 等位图字幕可通过 Jellyfin 转码烧录。此版本不包含 MPV/FFmpeg 软件解码器、蓝光菜单、离线下载或 Android TV 专用界面。

## 代码

`data/` 是 Jellyfin 协议、媒体数据和本地存储；`ui/` 是媒体库与设置界面；`player/` 是 STRM 解析、地址选择、播放控制和进度同步。

Jellyfin API 均通过用户输入的服务器访问，没有预置服务器、账号或影视资源。
