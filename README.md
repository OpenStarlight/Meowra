<p align="center">
  <img src="app/src/main/res/drawable-xxxhdpi/ic_launcher_foreground.webp" width="144" height="144" alt="Meowra">
</p>

<h1 align="center">Meowra</h1>

<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat&amp;logo=android&amp;logoColor=white" alt="Android 8.0+">&nbsp;
  <img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?style=flat&amp;logo=kotlin&amp;logoColor=white" alt="Language: Kotlin">&nbsp;
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat&amp;logo=jetpackcompose&amp;logoColor=white" alt="UI: Jetpack Compose">
</p>

<p align="center">一个面向安卓的随机看图软件。添加自己的图片源，刷新发现新图，把喜欢的图片收进相册。</p>

## 功能

### 图片源与加权刷新

添加直接返回图片的网址，或从 JSON 接口响应中提取图片链接。配置页可以按名称或网址搜索，编辑时也可以先测试地址。多个来源可同时启用。打开浏览页和每次刷新时，Meowra 都会重新抽取一个来源，权重越高越容易被抽中。

### 浏览与收藏

左右滑动或点击顶部箭头，可在本次浏览的历史中逐页切换。点击页码可输入目标页并直接跳转。轻点画面可以收起工具栏和系统栏。遇到喜欢的图片，可以保存到 Meowra 的相册，也可以下载到系统相册。浏览器支持禁用缓存，并提供电脑、iPhone 和 iPad 等 UA 预设。

「拓展 → 高清保存」默认关闭。开启后，保存使用 Pixiv `/img-master/` 路径格式的图片时会尝试获取原图，包括采用同一格式的反代链接和带 `/c/.../` 前缀的裁切图；获取失败时仍保存网页已加载的版本。

「拓展 → Pixiv Referer 修复」默认关闭。开启后，应用直接加载或高清下载 `https://i.pximg.net` 的图片时，会补上 `Referer: https://www.pixiv.net/`，帮助图片正常加载。

加载指示器在下载按钮同一行的最左侧淡入淡出，可在浏览器设置中选择「关」「超时」或「始终」。默认等待网页主体超过 2 秒才显示。

翻阅本次会话的历史时会接回原来的页面。如果网页渲染进程退出，浏览器会移除受影响的历史页。当前页面受影响时会提示。

### 相册与图片管理

可以创建相册、从系统相册或文件选择器批量导入图片、自定义封面，也能搜索、置顶、拖动排序和移动图片到其他相册。长按一张照片后再点另一张，即可开始多选。开启敏感内容遮罩后，标记为敏感的相册封面和图片缩略图会模糊。想换个顺序看图，可以开启「随机浏览」。如果希望相册在增删图片时自动重新排序，可以开启「随机相册」。

### 编辑、导出与存储

裁剪或旋转图片后，可以另存为副本。单张图片可分享或保存到指定位置，也可以把整个相册打包导出为 ZIP。图库可以存放在应用内部或共享存储，切换保存位置时会迁移图库。存放在共享存储里的相册可在卸载后保留。

相册可设为私密。开启、关闭私密状态或修改认证时限时，都要重新通过系统认证。认证按相册计时，默认 15 分钟，退出应用后失效。有效期内可打开或编辑已验证的相册，并按图库的遮罩设置显示封面。认证失效后，封面会模糊并显示锁图标。

私密相册的原图和自定义封面以 AES-256-GCM 加密保存，密钥由 Android Keystore 保护。卸载应用或清除应用数据后，保留在共享存储中的私密图片将无法解密。主动分享、另存或导出的副本是普通图片文件，可以用作备份。

有 Root 权限时，可以在「拓展」里把图库迁移到仅 Root 可读写的 `/data/meowra`。启动时如果失去 Root 权限，应用会切回内部图库，原有隐蔽图库保留在原处。

### 主题与外观

支持 Material 3 Expressive、Miuix（OS3）和 Miuix（OS4）三种风格，可自定义配色、背景和底栏。支持壁纸取色、背景裁剪和界面缩放，也可以把自定义背景延伸到浏览页和图片查看页。

第三方项目、作者和许可证可在「设置 → 关于 → 引用」查看。
