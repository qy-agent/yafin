# 本机共享构建环境

2026-11-16，通用工具已从 `/home/yqs/.cache/xstrm-toolchain/` 迁至 `/home/yqs/.local/share/android-toolchain/`，Gradle 缓存迁至 `/home/yqs/.cache/android-gradle/`。工具位于项目目录外，可以供其他 Android 项目使用。

## 使用

```bash
source "$HOME/.local/share/android-toolchain/env.sh"
./gradlew testReleaseUnitTest lintRelease assembleRelease
```

也可以在任意项目目录中使用一条命令：

```bash
with-android-env ./gradlew assembleDebug
```

脚本位置是 `/home/yqs/.local/share/android-toolchain/env.sh`，启动器位置是 `/home/yqs/.local/bin/with-android-env`。

## 配置

- JDK：`/home/yqs/.local/share/android-toolchain/jdk-21`。
- Android SDK：`/home/yqs/.local/share/android-toolchain/sdk`。
- Gradle 缓存：`/home/yqs/.cache/android-gradle/`。
- 各项目使用自己的 Gradle Wrapper，共享环境同时提供 Gradle 8.13 命令。
- 如果项目的 `local.properties` 已配置 `sdk.dir`，将它改为共享 SDK 的实际路径；没有该项时可使用环境中的 `ANDROID_HOME`。

此项目的 `local.properties` 已更新。迁移使用原目录移动，没有复制一套工具；原路径保留兼容符号链接，SDK 已安装包、许可证和 Gradle 下载缓存均保留。

环境脚本在当前终端生效，启动器只影响它所运行的命令。完整说明位于 `/home/yqs/.local/share/android-toolchain/README.md`。XStream 发布签名继续保存在 `/home/yqs/.local/share/xstream/signing/`。

## 验证

迁移后检查了 Java、Gradle 和 SDK 管理命令，以及旧路径链接和模拟器脚本路径。使用共享环境执行 `./gradlew assembleRelease --offline` 验证 XStream 构建。构建日志保存在 `artifacts/toolchain-build.log`。
