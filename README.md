<p align="center">
  <img src="app/src/main/res/drawable-xxxhdpi/ic_launcher_foreground.webp" width="144" height="144" alt="Meowra">
</p>

<h1 align="center">Meowra</h1>

<p align="center">一款 Android 随机看图应用。随手拆个盲盒，把喜欢的图收进相册。</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-21865B?logo=android&amp;logoColor=3DDC84" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&amp;logoColor=white" alt="Language: Kotlin">
  <img src="https://img.shields.io/badge/Language-C%2B%2B-00599C?logo=cplusplus&amp;logoColor=white" alt="Language: C++">
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose-2563EB?logo=jetpackcompose&amp;logoColor=white" alt="UI: Jetpack Compose">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-B45309?logo=apache&amp;logoColor=white" alt="License: Apache 2.0"></a>
</p>

## 功能介绍

- **随机看图**　可以启用多个图片源，支持按权重随机抽取、JSON 直接解析为图片等功能。
- **图片查询**　用 Pixiv UID、链接或分享文本查看原图，多图作品可以逐页翻看和保存。
- **历史记录**　每次浏览单独保存。可以只记链接更省空间，保存图片则能离线回看。
- **本地图库**　用相册整理图片和视频，支持查重、批量移动、私密相册和整册导出。
- **存储管理**　在查看各类数据占用的空间，还可以清理应用产生的缓存。
- **外观主题**　支持 Material 和 Miuix，也有精心设计的自定义主题。
- **应用联动**　配合 Xposed，可以在其他应用里快捷使用软件的功能。

## 使用教程

### 拆开第一个盲盒

1. 在主页点「添加图片源」，给它起个名字，比如「随机照片」。
2. 在「链接」里填入你喜欢的图片源地址。如果网址直接返回图片，「返回类型」选「图片」。如果返回 JSON，可以参考下面的例子。
3. 点「保存」，第一个图片源会自动启用。回到主页点「拆开盲盒」，再点「刷新」就能换图。
4. 左右滑动可以翻页。遇到喜欢的图，点右下角的保存按钮，选择或新建一个相册。

如果已经有 Pixiv 作品链接，直接点主页的「Pixiv 查询」粘贴即可，无需添加图片源。

### 一次看多张图

在「配置」页点右下角的「＋」可以添加更多图片源。以 [api.lolicon.app](https://docs.api.lolicon.app/#/setu) 的 JSON 接口为例，想一次看 3 张随机插画，可以这样填。

| 配置项 | 示例值 |
| --- | --- |
| 名称 | 随机插画 |
| 链接 | `https://api.lolicon.app/setu/v2?r18=0&num=3` |
| 返回类型 | JSON |
| 图片链接键 | `data.urls.original` （或不写，可以自动检测）|
| 数量 | 3 |

在这个例子里，`num=3` 表示向图源请求 3 张图，「数量」决定 Meowra 打开几张。想每次只看一张，可以把 `num=3` 改为 `num=1`，再把「数量」改为 1。

换用其他图源时，「链接」和「图片链接键」按对应图源的说明填写即可。

### 回看与备份

忘了保存某张图？打开主页的「历史记录」，按时间找到那次浏览，就能重新翻看。

想离线回看，可以把「设置 → 浏览器设置 → 历史记录 → 保存方式」改为「仅保存图片」。之后浏览时，Meowra 会把加载完成的图片保存在本地。

要备份整个相册，点相册右上角的「更多 → 导出相册」，选择文件夹即可得到 ZIP 压缩包。

> **卸载或清除应用数据前，请先导出重要的私密相册。** 即使文件留在共享存储里，之后也无法解密。导出的 ZIP 没有加密，请妥善保管。

## 开发指引

[`app/`](app/) 是 Kotlin 和 Jetpack Compose 应用，Xposed 模块声明和保留规则集中在 [`app/xposed/`](app/xposed/)。[`native/`](native/) 是 C++23 工程。Gradle 通过 CMake 和 Android NDK 编译 `libmeowra.so` 和隐蔽图库的独立辅助程序 [RootAccess](native/src/Feature/RootAccess/)，一并打包进 APK。

准备好 JDK 21，通过 Android SDK Manager 安装 SDK Platform 37.2、Build-Tools 37.0.0、NDK (Side by side) 28.2.13676358 和 CMake 3.22.1。设置 `ANDROID_HOME` 或在项目根目录的 `local.properties` 中指定 `sdk.dir`。

在项目根目录使用自带的 Gradle Wrapper 构建调试版。

| 系统 | 命令 |
| --- | --- |
| Windows | `.\gradlew.bat :app:assembleDebug` |
| macOS / Linux | `./gradlew :app:assembleDebug` |

生成的 APK 位于 `app/build/outputs/apk/debug/`。阅读源码可以从 [MainActivity.kt](app/src/main/kotlin/cn/starlight/meowra/activity/MainActivity.kt) 开始，依赖版本见 [gradle/libs.versions.toml](gradle/libs.versions.toml)。

[MeowraApplication](app/src/main/kotlin/cn/starlight/meowra/MeowraApplication.kt) 在进程启动时加载必需的 `libmeowra.so`，加载或 JNI 注册失败会导致应用启动崩溃。`RootAccess` 以 `libmeowra_root.so` 文件名安装，隐蔽图库按需通过 `su` 授权启动。普通相册无需 Root。

### 用 Visual Studio 2026 开发 C++

首次开发或升级原生依赖后，先在项目根目录运行上面的 Gradle 调试版构建命令，准备依赖的头文件。VS 已打开时，重新配置 CMake 即可读取新路径，无需另装 NuGet 或 vcpkg 包。

在 VS 中选择「文件 → 打开 → 文件夹」，打开 `native/`，选择 `Android ARM64 · Debug` 预设。在「解决方案资源管理器」切到「CMake 目标视图」即可查看 `meowra` 和 `RootAccess`。选择「全部生成」会调用 Gradle 构建调试版 APK，ARM64 预设仅用于编辑配置，不限制 APK 支持的架构。

在「文件夹视图」中可以浏览完整的 [src 目录](native/src/)，包括预留的功能目录。各目录的分工见[原生改造计划](NativeRewritePlan.md#engineering)。新增源文件时更新 [CMakeLists.txt](native/CMakeLists.txt)。

使用带 Prefab 的 AAR 时，在 `app` 中声明 Gradle 依赖，再通过 CMake 的 `find_package` 和 `target_link_libraries` 引用。

遇到问题或有改进建议，欢迎到 [GitHub Issues](https://github.com/OpenStarlight/Meowra/issues) 反馈。

## 许可证

本项目的源代码采用 [Apache License 2.0](LICENSE)。

第三方依赖、字体和图标的许可信息见「设置 → 关于 → 引用」及[随附的许可文件](app/src/main/assets/licenses)。

喜欢主页的插画？可以去[画师的 Pixiv 主页](https://www.pixiv.net/users/1688603)看看更多作品。

<p align="center">
  <img src="app/src/main/assets/astra.svg" width="480" alt="Accelerated by GPT-6.3 Astra">
</p>

<p align="center">
  <a href="https://www.star-history.com/?repos=OpenStarlight%2FMeowra&amp;type=date&amp;legend=top-left">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=OpenStarlight/Meowra&amp;type=date&amp;theme=dark&amp;legend=top-left">
      <img src="https://api.star-history.com/chart?repos=OpenStarlight/Meowra&amp;type=date&amp;legend=top-left" width="640" alt="Meowra 的 GitHub Star 历史趋势">
    </picture>
  </a>
</p>
