# GitHub Releases 配置

`Android Release` 工作流支持推送 `v*` 标签和手动运行。标签必须与 `app/build.gradle.kts` 的 `versionName` 完全对应，例如 `versionName = "0.1.7"` 对应 `v0.1.7`。

当前仓库为 [qy-agent/yafin](https://github.com/qy-agent/yafin)。用户名改名后，本地远程地址使用 `git remote set-url origin git@github.com:qy-agent/yafin.git` 更新。发布工作流通过 `${{ github.repository }}` 自动识别仓库；现有 Repository Secrets、Android 应用 ID 和发布签名继续沿用。

## 配置发布签名

在仓库的 [Settings → Secrets and variables → Actions](https://github.com/qy-agent/yafin/settings/secrets/actions) 中添加以下 Repository Secrets，沿用本机的发布密钥以支持覆盖升级：

| Secret | 内容 |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | 发布密钥文件的 Base64 编码 |
| `ANDROID_KEYSTORE_PASSWORD` | `keystore.properties` 中的 `storePassword` |
| `ANDROID_KEY_ALIAS` | `keystore.properties` 中的 `keyAlias` |
| `ANDROID_KEY_PASSWORD` | `keystore.properties` 中的 `keyPassword` |

也可以使用有 Actions Secrets 读写权限的 GitHub CLI 配置。密钥内容通过标准输入传入：

```bash
base64 -w0 /path/to/release.jks | gh secret set ANDROID_KEYSTORE_BASE64 --repo qy-agent/yafin
gh secret set ANDROID_KEYSTORE_PASSWORD --repo qy-agent/yafin
gh secret set ANDROID_KEY_ALIAS --repo qy-agent/yafin
gh secret set ANDROID_KEY_PASSWORD --repo qy-agent/yafin
```

后三条命令按提示输入对应值。密钥和密码保存在 GitHub Secrets 中；Runner 将密钥临时恢复到私有文件，并在构建结束后删除。发布工作流使用 GitHub 自动提供的 `GITHUB_TOKEN`，发布 Job 已配置 `contents: write`，无需额外配置发布令牌。

本机构建继续支持 `keystore.properties`。CI 也可通过 `ANDROID_KEYSTORE_FILE`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS` 和 `ANDROID_KEY_PASSWORD` 指定签名；设置环境变量后，四项必须完整，环境配置优先于本地属性文件。

## 发布版本

先更新 `versionCode` 和 `versionName`，提交并推送代码，再推送对应标签：

```bash
git tag v0.1.7
git push origin v0.1.7
```

手动发布时，在 Actions → Android Release → Run workflow 中输入已存在的版本标签。两种方式都从标签所指的提交构建。再次运行同一个标签会更新该 Release 的 APK 和校验文件。

发布前会检查版本标签、签名 Secrets、Release 单元测试、Lint、APK 签名和 16 KiB ZIP 对齐。检查成功后生成：

- GitHub Releases：`yafin-v0.1.7-release.apk`、`SHA256SUMS` 和自动生成的版本说明。
- GitHub Actions：同一安装包、校验文件，以及单独保存的 R8 `mapping.txt`。

Release APK 启用 R8 优化、混淆和资源压缩，支持 Android 8.0 / API 26 及以上。预发布版本的标签可包含后缀（例如 `v0.2.0-rc.1`），并会标记为 GitHub Pre-release。
