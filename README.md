# GenshinWeeklyPlan

《原神》角色养成材料的一周排期工具，Android 版。从角色图鉴中多选角色，汇总特产、怪物、BOSS、周本材料，并按周一至周六列出天赋秘境的入口。

## 功能

- 124 位角色，固定 4 列图鉴；武器类型与元素筛选可组合
- 已选角色横向回显，点击可移除；筛选不改变已选集合
- 计划区分四类材料，并按秘境开放日归入周一至周六
- 三个独立显示开关：对应角色、秘境名、特产定位角色
- 中文 / English 切换；启动固定中文，选角从本地存档恢复
- 可拖动悬浮按钮：计划区可见时回顶部，否则跳到计划区

## 构建

需要 JDK 21、Android SDK（compileSdk 37，minor API 2）以及对应的 Build Tools。设置 `ANDROID_HOME`，或在项目根目录创建只含本机 SDK 路径的 `local.properties`。

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
.\gradlew.bat assembleRelease
```

Linux / macOS 使用 `./gradlew`。

构建产物：

- debug：`app/build/outputs/apk/debug/app-debug.apk`
- release：`app/build/outputs/apk/release/app-release.apk` 或 `app-release-unsigned.apk`

需要发布签名时，在项目根目录放一个 `keystore.properties`，指向本机的 keystore：

```properties
storeFile=/absolute/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

没有该文件时 release 构建照常进行，但产物未签名。

## 自动发布

将形如 `v1.1.0` 的版本标签推送到远端后，GitHub Actions 会自动运行单元测试、构建签名的 release APK，并创建同名 GitHub Release，附上 APK 与 `SHA256SUMS.txt`。`versionName` 取自标签，`versionCode` 按 `主版本 × 10000 + 次版本 × 100 + 修订号` 计算。

发行说明自动生成，无需在网页手工填写。说明会读取当前数据版本，并列出上一个版本标签以来的提交标题：`feat:`、`fix:`、`perf:`、`data:` 等前缀会归入对应分类（可写 `fix(plan): ...` 这样的范围），其余提交归入“更新内容”。

远端签名使用仓库的 Actions Secrets：`ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`。密钥与密码不进入仓库。

## 项目结构

- `app/`：单 Activity、Jetpack Compose + Material 3 的 Android 应用
- `app/src/main/java/dev/ysd/genshinplan/data/`：JSON 解析、计划生成、存档和文案
- `app/src/main/java/dev/ysd/genshinplan/ui/`：图鉴、筛选、计划、悬浮按钮与头像加载
- `data-source/data/`：角色、秘境、材料、武器、区域和版本元数据
- `data-source/locales/`：中英文界面文案
- `data-source/assets/avatars/`：角色头像

`data-source` 是构建时 `syncWebAssets` 的输入。

## 数据

当前数据：124 位角色，暂不包括各元素形态的主角以及千星奇域人偶、8 个秘境入口 × 3 个关卡、148 个敌人材料系列；部分敌人名称暂无英文，英文界面按设计回退中文。

## 说明

游戏数据、角色名称与头像版权归米哈游（miHoYo）所有。本仓库仅用于非商业性的学习、数据整理与工具开发。

本项目原创的代码、构建脚本与说明文档以 CC BY-NC-SA 4.0 协议发布，详见 `LICENSE`；完整的素材归属、使用限制与免责声明见 `DISCLAIMER`。
