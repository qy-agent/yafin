# 验证记录

2026-11-15，XStream 0.1.0。

## 构建

`./gradlew testDebugUnitTest lintDebug assembleDebug` 成功，33 项单元测试全部通过。APK 的 v2 安装签名验证通过，支持 Android 8.0 及以上。

## Android 模拟器

在 Android 11 / API 30 的 x86_64 模拟器上运行最终 APK，使用模拟 Jellyfin API 服务和实际生成的 H.264/AAC 视频进行验证。

通过的流程：

- 输入 Jellyfin 地址、用户名和密码，登录后加载海报媒体库与影片详情。
- Jellyfin STRM 资源经过两个独立源站的 302 跳转，实际解码并显示视频。
- 源站收到正确的 User-Agent、Referer、Cookie 与外部授权头；跳转后保留 User-Agent、Referer 和 Range，移除源站 Cookie、外部授权及 Jellyfin 鉴权。
- 从服务器保存的 6 秒位置续播，播放器按 Jellyfin 的 ticks 单位报告进度。
- 显示中英文字幕轨道，关闭字幕，选择 1.5 倍速，前进十秒。
- 退出播放后发送 Stopped 并回写观看位置。
- 强制结束并重新打开应用后，恢复加密保存的登录状态。
- 让 STRM 源站返回 403 后，自动重新请求服务器转码并实际播放 HLS 视频。

截图中的影片、海报与账号均为模拟数据；应用没有预置媒体或账号。真实 Jellyfin 服务器与网盘资源尚需结合自己的服务器版本、账号权限、解码硬件及直链有效期确认。

## 预览

[登录](screenshots/login.png) · [首页](screenshots/home.png) · [详情](screenshots/details.png) · [播放](screenshots/player.png) · [转码](screenshots/transcode.png)

## Release 发布构建

发布签名的 Release 已通过 33 项单元测试、Lint、签名与 APK 对齐检查，以及使用模拟 Jellyfin 服务的 Android 11 播放流程验证。详情见 [Release 发布版本](release.md)。

## STRM 性能改进

2026-12-03，Yafin 0.1.7 基础上的 STRM 性能优化实现，版本更新前验证。

- 会话内短时复用格式探测和 302 目标，取消准备播放时立即取消探测请求与响应体读取。已识别的清单前缀或视频 Content-Type 可以提前结束探测。
- 缓存目标返回 401、403、404、410 时，重新请求 STRM 原始地址，保留 Range；跨域请求继续移除源站 Cookie、外部授权和 Jellyfin 鉴权。
- 初次并行获取影片详情与 PlaybackInfo。重试、HDR 与服务器音轨切换复用详情，每次重新协商播放会话与所选媒体源。
- 网络失败先尝试服务器读取并允许兼容流直接拷贝；音频失败优先只转音频，视频失败优先保留兼容音频。HLS 拷贝视频时允许兼容的 H.264/HEVC，强制视频转码使用 H.264。自动回退不会重复尝试同一种模式。
- 后退缓冲按码率和设备内存限制大小，最多 10 秒；普通视频使用全应用上限 128 MiB 的 LRU 临时磁盘缓存。缓存键隔离账户、请求头、签名地址与每次播放。HLS/DASH 清单继续读取网络。

`testDebugUnitTest lintDebug assembleDebug` 通过，80 项单元测试无失败；`lintRelease` 无错误，R8 Release 构建、v2 签名和 16 KiB ZIP 对齐检查通过。与模拟器同时构建时发生过系统内存不足，暂停模拟器后使用以下参数完成 Release：

```bash
with-android-env ./gradlew assembleRelease --offline --no-daemon --max-workers=2 \
  -Dorg.gradle.parallel=false -Dorg.gradle.jvmargs=-Xmx1536m \
  -Pkotlin.compiler.execution.strategy=in-process
```

签名 Release 在 Android 11 / API 30 模拟器上使用模拟 Jellyfin、两个独立源站及实际 H.264/AAC 视频验证通过：格式未知的 STRM 探测与播放只访问一次原始跳转站；播放器写入缓存；完整预读后切换 HDR 和后退十秒不再请求视频；HTTP 失败后实际播放服务器 HLS；切换服务器音轨时仅禁止音频拷贝，继续允许视频拷贝，并复用影片详情。

续播或跳到尚未缓存的位置仍会按需补读。上述验证使用模拟服务，未测量真实网盘的首帧耗时；转码参数已验证，真实服务器是否能够直接拷贝还取决于媒体格式和服务器设置。

本地结构化结果、截图和日志位于 `artifacts/strm-performance/`。版本更新前验证的安装包保存在 `artifacts/strm-performance/yafin-v0.1.7-strm-optimized.apk`，SHA-256：

```text
797c9a10d08f8fb881ce6cf5df8f539cca79018239b7581aead94606d5a1dda9
```

## Yafin 0.1.8 版本验证

2026-12-03，版本号更新为 0.1.8，`versionCode = 9`；设置页、Jellyfin 客户端鉴权和播放 User-Agent 同步更新。

`testReleaseUnitTest lintRelease assembleRelease` 通过：80 项 Release 单元测试无失败，Lint 无错误，R8 和 APK 对齐验证成功。检查最终安装包确认应用 ID 为 `dev.yafin`、版本号为 0.1.8、版本编码为 9；签名证书与此前验证的优化包一致，支持覆盖升级。

本地安装包为 `artifacts/strm-performance/yafin-v0.1.8-release.apk`，校验记录为同目录的 `version-verification.json` 与 `SHA256SUMS`。性能播放流程验证见上方版本更新前记录。本次 0.1.8 安装包 SHA-256：

```text
7f4b3a2fbea503d0c778270bb209041c1e0fdf389ecb046f3f06d49197a396cc
```

## GitHub 0.1.8 发布验证

2026-12-03，标签 `v0.1.8` 指向提交 `4d008603c00c17016e2c2a8950c2baeae61cb508`。[Android Release](https://github.com/qy-agent/yafin/actions/runs/47117749011) 的构建与发布均成功，[GitHub Release](https://github.com/qy-agent/yafin/releases/tag/v0.1.8) 已公开，包含 APK、SHA256SUMS 和中文版本说明。

下载 GitHub 安装包后，核对了 SHA256SUMS、v2 签名和 16 KiB ZIP 对齐；签名证书与此前版本一致，应用 ID 为 `dev.yafin`、versionCode 为 9、versionName 为 0.1.8。下载验证记录位于 `artifacts/github-release-v0.1.8/verification.json`，GitHub 安装包 SHA-256：

```text
8ff3d0927fc4049d44e33642d17714a8c9a5c3c20df2e4326152520759642045
```
