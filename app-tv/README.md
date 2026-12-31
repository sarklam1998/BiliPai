# BiliPai TV

本 fork 的 Android 构建与发布目标是 `:app-tv`，包名为 `com.android.bilipai.tv`。最低 Android 8.0（API 26），分发包仅含 arm64-v8a。

## 遥控器

| 场景 | 操作 |
| --- | --- |
| 浏览 | 方向键移动，确认打开。首列向左进入侧栏，向右或返回回到内容。菜单键切换侧栏，搜索键打开搜索。 |
| 视频网格 | 长按确认调节列数，左右切换密度，确认或返回退出。 |
| 搜索 | 确认唤起系统输入法，选择联想词或提交关键词。 |
| 播放 | 确认暂停或继续，上下打开控制栏，左右以 10 秒为单位预览，确认跳转，返回取消。控制栏打开时可先选择进度条。 |
| 弹幕 | 播放时按菜单键或在控制栏选择弹幕设置。 |
| 相关推荐连播 | 在设置单独开启，倒计时期间按返回取消。 |

## 构建与发布

使用 JDK 21、Android SDK Platform 37.2 及 Build Tools 36.0.0 和 37.0.0。在仓库根目录运行以下命令。

```bash
bash scripts/ci_verify.sh Debug
bash scripts/ci_verify.sh Release
```

两种构建都会检查 TV 模块边界并运行 TV 单测。Release 输出为 `app-tv/build/outputs/apk/release/app-tv-release-unsigned.apk`。单独构建可执行 `./gradlew --configure-on-demand -PtvArm64Only=true :app-tv:assembleRelease`。

分支与 PR 仅生成调试 APK。发布标签使用 `v*` 或 `tv-v*`，工作流签名后仅上传 TV APK，版本信息嵌入发布说明供更新检查读取。发布前递增 TV 的 versionCode 和 versionName，更新 CHANGELOG.md 第一节。

签名沿用 ABTV 的 PKCS#12 证书。GitHub Actions 需要配置 `RELEASE_KEYSTORE_BASE64`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`。在本地使用同一证书签名后，设置好 ANDROID_HOME 并运行 `bash scripts/release_smoke_gate.sh 已签名的APK路径` 校验签名、对齐、包名、TV 入口、最低 SDK 和 ABI。
