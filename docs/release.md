# Release 发布版本

## Yafin 0.1.8

2026-12-03，应用 ID `dev.yafin`，`versionCode = 9`。

- [GitHub Release](https://github.com/qy-agent/yafin/releases/tag/v0.1.8)：`yafin-v0.1.8-release.apk` 和 `SHA256SUMS`，由 [Android Release](https://github.com/qy-agent/yafin/actions/runs/47117749011) 自动构建并发布。
- STRM 格式探测和 302 跳转结果在播放会话内短时复用，支持取消探测和刷新过期直链。
- 起播并行获取影片详情与播放信息，重试、HDR 和服务器音轨切换复用详情。
- 按失败原因选择服务器读取、音频或视频转码，允许兼容流直接拷贝。
- 根据码率和设备内存保留最多 10 秒后退缓冲，并为当前播放提供上限 128 MiB 的临时磁盘缓存。
- 设置页、Jellyfin 客户端鉴权版本和播放 User-Agent 同步更新为 0.1.8，沿用 v0.1.7 的发布签名。
- 80 项 Release 单元测试通过，Lint 无错误；R8、签名及 16 KiB ZIP 对齐检查通过，安装包确认 `versionCode = 9`、`versionName = 0.1.8`。
- 本地安装包为 `app/build/outputs/apk/release/app-release.apk`；STRM 性能验证见 [验证记录](verification.md#strm-性能改进)。

GitHub 安装包 SHA-256：

```text
8ff3d0927fc4049d44e33642d17714a8c9a5c3c20df2e4326152520759642045
```

## Yafin 0.1.7

2026-12-02，应用 ID `dev.yafin`，`versionCode = 8`。

- [GitHub Release](https://github.com/qy-agent/yafin/releases/tag/v0.1.7)：`yafin-v0.1.7-release.apk` 和 `SHA256SUMS`。
- 首页、媒体库、详情与设置界面已整理，统一字号、间距和中性色背景；[界面对比](screenshots/ui-comparison.png)使用模拟 Jellyfin 数据。
- 57 项 Release 单元测试通过，Lint 无错误；R8、APK 签名及 16 KiB ZIP 对齐检查通过。
- 沿用 v0.1.6 的发布签名，应用 ID 保持一致，版本号递增，支持覆盖升级。
- Android 8.0 / API 26 及以上，目标 API 35。GitHub Actions 从版本标签构建并生成安装包与校验文件。

## XStream 0.1.0（历史记录）

2026-11-15，XStream 0.1.0，应用 ID `dev.xstrm`。

### 安装包

- 文件：`artifacts/xstream-release.apk`，2,949,595 字节，约 3 MB。
- Android 8.0 / API 26 及以上，目标 API 35。
- 独立发布签名，RSA 3072 位，APK Signature Scheme v2 验证通过。
- 关闭调试，开启 R8 代码优化、混淆和资源压缩。
- APK 的 16 KiB ZIP 对齐检查通过。
- 混淆映射保存在 `artifacts/xstream-release-mapping.txt`，供排查此版本的崩溃使用。

APK SHA-256：

```text
a19c01b7ba1b9df1b0872bae434d3870eaedbd9e1e76b8327e53a156aec3a639
```

签名证书 SHA-256：

```text
a637134dc1be66467cd73b4d04c3d4e499a6c37ddea3679121dd84100cc79dcd
```

此前的 Debug 与此 Release 使用不同签名；如果已安装此前的 Debug，需要先卸载再安装 Release。卸载会清除本机登录状态和设置；Jellyfin 服务器上的媒体与观看记录可重新加载。

### 构建与验证

以下命令执行成功：

```bash
./gradlew testReleaseUnitTest lintRelease assembleRelease
```

Release 的 33 项单元测试全部通过；Lint 为 0 个错误、27 个警告，警告涉及依赖与 SDK 版本提示、横屏策略、备份规则和 KTX 写法。APK 签名及非调试标志均已检查。

在 Android 11 / API 30 模拟器上安装本次发布签名 APK，使用模拟 Jellyfin API 与实际生成的 H.264/AAC 视频，验证了登录、媒体库、详情、STRM 302 跳转与请求头、续播、字幕、倍速、快进、停止进度报告、加密登录恢复和直连失败后的 HLS 转码播放。所有流程通过；尚未连接用户实际的 Jellyfin 服务器测试。

结构化记录见 [Release 验证数据](release-verification.json)。模拟器详细事件记录位于 `artifacts/android-release-smoke.json`，截图位于 `artifacts/release-previews/`。

### 发布签名的保存与备份

本机新生成的发布密钥与密码配置保存在：

```text
/home/yqs/.local/share/xstream/signing/xstream-release.jks
/home/yqs/.local/share/xstream/signing/keystore.properties
```

该目录权限为 `0700`，私有文件权限为 `0600`。项目根目录的 `keystore.properties` 是指向上述配置的符号链接。密钥与密码没有放入 APK 或源码 ZIP，也不纳入版本管理。

请单独备份整个 `/home/yqs/.local/share/xstream/signing/` 目录。后续更新需沿用同一密钥；删除或更换密钥后，将无法直接覆盖安装当前 Release。

在另一台机器使用这套签名时，将备份的密钥与配置放在自己的私有目录，把配置中的 `storeFile` 改为实际密钥路径，并将配置复制为新源码根目录的 `keystore.properties`。不要共享或提交这个私有配置。

如果要使用自己的新密钥，可以在新的源码目录中生成，然后根据 `keystore.properties.example` 填写本地配置：

```bash
mkdir -p signing
keytool -genkeypair -keystore signing/xstream-release.jks -storetype JKS \
  -alias xstream-release -keyalg RSA -keysize 3072 -validity 10000
cp keystore.properties.example keystore.properties
# 填入刚生成密钥的路径、别名与密码
./gradlew testReleaseUnitTest lintRelease assembleRelease
```

新密钥不能直接覆盖安装本次交付的 Release。源码包不包含私有签名；未配置 `keystore.properties` 时，会输出需要另行签名的 `app-release-unsigned.apk`。
