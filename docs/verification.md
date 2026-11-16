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
