# Meowra 原生改造计划

**当前要解决的问题**　普通相册在快速滚动时，第一次看到的缩略图跟不上。其次是点进详情后，清晰图片出现得慢。目标是在相同画质、相同缓存容量、相同隐私规则下缩短等待。普通相册含应用内部和共享存储两种位置，这条路径本来就直接读文件。

**当前状态**　方案评估。沿用讨论中的 01–73 编号和推荐等级，尚无真机对照数据。本次记录基于 Meowra 1.9.0（10013）、Git 基点 `9f2a2b0` 及当时工作树中的原生工程、存储统计和缓存清理改动。只检出这个提交可能看不到这些改动。后续先按文中链接和函数名核对当前分支。

**下一步**　先测 [01 缩略图](#nr-01)、[02 取消](#nr-02)、[10 编码调度](#nr-10)，同时独立验证 [03 详情首图](#nr-03)。如果等待集中在排队和压缩争用，先改 Kotlin 调度。如果 JPEG 解码本身占主要时间，再试 [04 区域解码](#nr-04)、[06 重采样](#nr-06)、[07 缓冲复用](#nr-07)。[31–38 隐蔽图库](#group-31) 只能改善已启用 Root 隐蔽存储的场景。

[总表](#overview) · [工程与调用边界](#engineering) · [分期与决策依据](#roadmap) · [性能评估方法](#measurement) · [逐项说明](#details) · [回归检查](#checks) · [后续记录](#record)

<a id="overview"></a>

## 73 项总表

点击编号跳至对应实现。列表左列是长期引用编号，顺序不代表开发排期。新增候选应另编号，避免旧讨论错位。

- **推荐程度**　五星优先做对照实验，四星结合主线验证，三星在对应瓶颈出现时评估，一至二星暂缓。「不推荐」保留现有实现。相邻条目可能共用同一个模块，不能把收益相加。
- **预期收益**　指目标场景的改善潜力。高分项也可能跑输系统实现。40、42、44、45、68 等还包含隐私或正确性价值。
- **实现风险**　涵盖画质、格式、内存安全、权限、旧数据与维护成本，沿用上次估计。风险项不能因性能提升而放宽。低星项的「实现方式」列给出当前选择，详情保留讨论过的原生方案和暂缓原因。

### 01–15　图库 · 图片解码与编辑

| 编号 | 模块 | 改造项目 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [01](#nr-01) | 图库 | JPEG 缩略图解码 | ★★★★★ | 高 | 中高 | libjpeg-turbo 缩小解码 | 新图更快出现在网格 |
| [02](#nr-02) | 图库 | 图片解码中途取消 | ★★★★★ | 高 | 中等 | 按订阅者与扫描行批次取消 | 快速滑动时腾出解码名额 |
| [03](#nr-03) | 图库 | 图片详情解码 | ★★★★☆ | 中高 | 中高 | 转场并行，按视口解码 | 缩短点击到首张清晰图的时间 |
| [04](#nr-04) | 图库 | 图片区域解码 | ★★★★☆ | 高 | 中高 | 中心区域采样和裁切 | 减少长图丢弃区域的计算 |
| [05](#nr-05) | 图库 | 超大图片分块加载 | ★★★★☆ | 高 | 高 | 底图配合视口分块 | 降低放大时的内存峰值 |
| [06](#nr-06) | 图库 | 图片缩放与重采样 | ★★★★☆ | 中高 | 中等 | 合并变换，必要时 SIMD | 减少中间位图与像素遍历 |
| [07](#nr-07) | 图库 | 图片解码缓冲区复用 | ★★★★☆ | 中高 | 中高 | 限定每条解码流的工作内存 | 减少分配和回收抖动 |
| [08](#nr-08) | 图库 | 图片尺寸与格式识别 | ★★★★☆ | 中等 | 较低 | 复用解码头与文件句柄 | 减少重复打开和探测 |
| [09](#nr-09) | 图库 | EXIF 信息提取 | ★★★☆☆ | 中等 | 中等 | 复用方向信息与头部读取 | 降低流式路径准备耗时 |
| [10](#nr-10) | 图库 | JPEG 缩略图编码 | ★★★☆☆ | 中等 | 中等 | 按负载调度，试用原生编码 | 减少后台压缩争用 |
| [11](#nr-11) | 图库 | PNG 编解码 | ★★★☆☆ | 中等 | 中等 | 对照 libpng 或 libspng | 评估透明图与编辑副本耗时 |
| [12](#nr-12) | 图库 | WebP 编解码 | ★★☆☆☆ | 较低 | 中等 | 对照 libwebp 缩放解码 | 加快部分静态 WebP 预览 |
| [13](#nr-13) | 图库 | AVIF、HEIF 解码 | ★★☆☆☆ | 不确定 | 高 | 按设备对照 libavif、libheif | 评估高分辨率图片解码 |
| [14](#nr-14) | 图库 | 图片旋转与镜像 | ★★☆☆☆ | 较低 | 较低 | 合并方向与缩放变换 | 减少中间像素复制 |
| [15](#nr-15) | 图库 | 图片裁剪与导出 | ★★★☆☆ | 中高 | 中等 | 区域解码后输出 PNG | 降低局部编辑内存峰值 |

### 16–20　图库 · 缩略图缓存与视频

| 编号 | 模块 | 改造项目 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [16](#nr-16) | 图库 | 缩略图磁盘缓存读写 | ★★★☆☆ | 中等 | 中等 | 合并小文件元数据访问 | 减少缓存命中时的 I/O |
| [17](#nr-17) | 图库 | 缩略图内存缓存管理 | ★★☆☆☆ | 较低 | 高 | 统一位图和临时区预算 | 降低内存峰值和重复解码 |
| [18](#nr-18) | 图库 | 视频缩略图抽帧 | ★★★☆☆ | 中等 | 高 | 对照系统缩放抽帧与 NDK | 缩短混合网格视频出图时间 |
| [19](#nr-19) | 图库 | 视频元数据提取 | ★★☆☆☆ | 较低 | 中等 | 优先复用已有时长 | 减少批量导入时的探测 |
| [20](#nr-20) | 图库 | 视频播放解码 | ★☆☆☆☆ | 较低 | 很高 | 保留系统播放器 | 避免重复维护播放和音频逻辑 |

### 21–30　图库 · 索引、批处理与导出

| 编号 | 模块 | 改造项目 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [21](#nr-21) | 图库 | 大型相册索引解析 | ★★★★☆ | 中高 | 中等 | 流式读取对照 simdjson | 降低大图库初始化耗时 |
| [22](#nr-22) | 图库 | 相册索引序列化 | ★★★☆☆ | 中等 | 中等 | 流式写入对照 RapidJSON | 减少全库对象树和字符串分配 |
| [23](#nr-23) | 图库 | 大型相册排序 | ★★☆☆☆ | 较低 | 较低 | 保留稳定计数排序 | 减少重排时的附加分配 |
| [24](#nr-24) | 图库 | 文件名搜索与匹配 | ★★☆☆☆ | 较低 | 较低 | 批量匹配前先测过滤耗时 | 减少大量文件筛选等待 |
| [25](#nr-25) | 图库 | 批量文件属性读取 | ★★★★☆ | 中高 | 中等 | 按批读取并复用文件属性 | 减少大型相册校验开销 |
| [26](#nr-26) | 图库 | 批量文件复制与移动 | ★★★★☆ | 中高 | 中高 | 按存储类型选择复制路径 | 提升大批导入和迁移吞吐 |
| [27](#nr-27) | 图库 | 批量文件查重 | ★★★☆☆ | 中等 | 中等 | 大小预筛后分批读取 | 减少候选文件处理时间 |
| [28](#nr-28) | 图库 | SHA-256 计算 | ★★☆☆☆ | 较低 | 中等 | 保留系统摘要作为基线 | 识别大文件摘要计算成本 |
| [29](#nr-29) | 图库 | 文件完整性校验 | ★★★☆☆ | 中等 | 中等 | 复用同一次读写的数据流 | 减少可安全合并的读取 |
| [30](#nr-30) | 图库 | ZIP 打包导出 | ★★☆☆☆ | 较低 | 中等 | 流式导出对照 minizip-ng | 降低大量小条目的开销 |

### 31–38　隐蔽图库 · 文件访问与迁移

| 编号 | 模块 | 改造项目 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [31](#nr-31) | 隐蔽图库 | Linux 原生文件读取 | ★★★★★ | 很高 | 高 | 受限进程直接打开和读取 | 减少隐蔽单图命令启动 |
| [32](#nr-32) | 隐蔽图库 | Linux 原生文件写入 | ★★★★★ | 高 | 很高 | 直接写入并同步临时文件 | 降低隐蔽文件写入开销 |
| [33](#nr-33) | 隐蔽图库 | 视频随机位置读取 | ★★★★★ | 很高 | 高 | 复用描述符并按偏移读取 | 省去每次未命中调用 dd |
| [34](#nr-34) | 隐蔽图库 | 批量文件读取 | ★★★★★ | 很高 | 高 | 在一次会话中顺序处理 | 减少查重与导出的外部命令 |
| [35](#nr-35) | 隐蔽图库 | 文件属性与权限检查 | ★★★★★ | 高 | 高 | 基于已打开对象核验属性 | 减少反复查询与路径歧义 |
| [36](#nr-36) | 隐蔽图库 | Root 进程通信 | ★★★★★ | 高 | 很高 | 限定操作集与请求边界 | 复用会话并明确错误状态 |
| [37](#nr-37) | 隐蔽图库 | 图库迁移 | ★★★★☆ | 高 | 很高 | 批量复制并沿用恢复日志 | 减少迁入迁出等待 |
| [38](#nr-38) | 隐蔽图库 | 原子写入与文件管理 | ★★★★☆ | 中高 | 很高 | 同步后发布，区分新建与替换 | 减少中间操作和半成品 |

### 39–45　私密图库 · 加密、授权与分享

| 编号 | 模块 | 改造项目 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [39](#nr-39) | 私密图库 | 分块加解密数据处理 | ★★★★☆ | 中高 | 高 | 复用缓冲并保留现有密码实现 | 减少私密文件读写分配 |
| [40](#nr-40) | 私密图库 | 敏感数据内存管理 | ★★★★☆ | 中高 | 高 | 缩短明文寿命并清理临时区 | 减少敏感副本与滞留 |
| [41](#nr-41) | 私密图库 | 视频分块随机读取 | ★★★★☆ | 中高 | 高 | 复用认证成功的块 | 降低跳转和反复读取延迟 |
| [42](#nr-42) | 私密图库 | 流式解密与分享 | ★★★☆☆ | 中等 | 高 | 沿用只读流与可定位代理 | 减少明文副本与复制 |
| [43](#nr-43) | 私密图库 | AES 加密算法替换 | ★☆☆☆☆ | 较低 | 很高 | 保留 AES-GCM 与系统实现 | 避免引入第二套密码栈 |
| [44](#nr-44) | 私密图库 | Keystore 密钥管理 | 不推荐 | 极低 | 很高 | 保留 Android Keystore | 保持包装密钥的系统保护 |
| [45](#nr-45) | 私密图库 | 系统身份认证 | 不推荐 | 极低 | 很高 | 保留 AndroidX 认证和授权会话 | 保持系统认证与超时行为 |

### 46–52　浏览器 · 图片提取与历史

| 编号 | 模块 | 改造项目 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [46](#nr-46) | 浏览器 | Base64 SIMD 编解码 | ★★★★★ | 高 | 较低 | 批量解码对照 simdutf | 减少按行分配与解码调用 |
| [47](#nr-47) | 浏览器 | MHTML 归档图片提取 | ★★★★★ | 高 | 中等 | 分块扫描边界与候选资源 | 降低网页保存的 CPU 和内存开销 |
| [48](#nr-48) | 浏览器 | Quoted-printable 解码 | ★★★★☆ | 中高 | 较低 | 按块处理转义与换行 | 减少逐字符处理成本 |
| [49](#nr-49) | 浏览器 | Data URI 图片解析 | ★★★★☆ | 中高 | 较低 | 百分号解码后分块输出 | 降低大内嵌图峰值内存 |
| [50](#nr-50) | 浏览器 | 历史图片压缩 | ★★☆☆☆ | 较低 | 中等 | GZIP 对照 zlib-ng | 减少录制对响应读取的阻塞 |
| [51](#nr-51) | 浏览器 | 历史图片解压 | ★★★☆☆ | 中等 | 较低 | 流式解压与读取复用 | 缩短离线回看和另存时间 |
| [52](#nr-52) | 浏览器 | 历史记录封面生成 | ★★★☆☆ | 中等 | 中等 | 共用缩小解码和 JPEG 编码 | 减少封面生成开销 |

### 53–59　浏览器 · 网络与解析

| 编号 | 模块 | 改造项目 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [53](#nr-53) | 浏览器 | 网络响应缓冲与预读 | ★★☆☆☆ | 较低 | 较高 | 保留有界预读，测复制次数 | 改善大图响应输送 |
| [54](#nr-54) | 浏览器 | JSON 接口解析 | ★★☆☆☆ | 较低 | 中等 | 保留流式提取和提前返回 | 维持首条有效链接尽早可用 |
| [55](#nr-55) | 浏览器 | Pixiv 作品信息解析 | ★★☆☆☆ | 较低 | 中等 | 按字段流式读取并校验 | 减少多图列表解析等待 |
| [56](#nr-56) | 浏览器 | URL 解析与匹配 | ★☆☆☆☆ | 很低 | 中等 | 复用现有规范化与校验 | 避免反复解析同一地址 |
| [57](#nr-57) | 浏览器 | HTTP 网络客户端 | ★☆☆☆☆ | 较低 | 很高 | 保留 OkHttp，共用连接池 | 维持连接复用和请求语义 |
| [58](#nr-58) | 浏览器 | DNS 解析 | ★☆☆☆☆ | 很低 | 高 | 保留 AndroidDns 与预解析 | 减少重复域名查询 |
| [59](#nr-59) | 浏览器 | WebView 交互 | 不推荐 | 极低 | 很高 | 保留 WebView 与页面生命周期 | 避免额外跨语言通信 |

### 60–64　界面 · 图形与背景

| 编号 | 模块 | 改造项目 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [60](#nr-60) | 界面 | 图片 CPU 模糊处理 | ★★★☆☆ | 中等 | 中等 | 必要时对小预览试用 SIMD | 评估旧设备遮罩成本 |
| [61](#nr-61) | 界面 | 背景图片处理 | ★★★☆☆ | 中等 | 中等 | 复用缩小解码和裁切 | 缩短大背景导入时间 |
| [62](#nr-62) | 界面 | 背景颜色量化 | ★☆☆☆☆ | 很低 | 较低 | 保留小样本量化 | 减少少量集合分配 |
| [63](#nr-63) | 界面 | 液态玻璃效果 | ★☆☆☆☆ | 较低 | 高 | 优先调节现有绘制与取样 | 减少重复绘制 |
| [64](#nr-64) | 界面 | Compose 动画与绘制 | 不推荐 | 极低 | 高 | 保留 Compose 的布局和绘制 | 避免重复维护渲染框架 |

### 65–68　系统 · 系统集成与保护

| 编号 | 模块 | 改造项目 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [65](#nr-65) | 系统 | Root 系统壁纸读取 | ★★★☆☆ | 中等 | 中等 | 限制在当前用户的静态壁纸来源 | 减少备用读取路径的命令开销 |
| [66](#nr-66) | 系统 | Root 状态检测 | ★☆☆☆☆ | 很低 | 较低 | 保留授权检查和结果复用 | 避免重复探测 |
| [67](#nr-67) | 系统 | 最近任务模糊设置 | ★☆☆☆☆ | 很低 | 高 | 保留串行名单管理 | 减少重复读写系统设置 |
| [68](#nr-68) | 系统 | 截图与录屏保护 | 不推荐 | 极低 | 高 | 保留系统窗口 API | 保持系统级隐私保护 |

### 69–71　Hook · 宿主适配

| 编号 | 模块 | 改造项目 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [69](#nr-69) | Hook | Pixiv 对象特征识别 | ★☆☆☆☆ | 很低 | 高 | 保留宿主侧 Kotlin 匹配 | 避免 JNI 对象遍历开销 |
| [70](#nr-70) | Hook | 夸克菜单识别 | ★☆☆☆☆ | 很低 | 高 | 保留菜单与作品网址校验 | 减少误匹配和宿主风险 |
| [71](#nr-71) | Hook | Xposed 拦截入口 | 不推荐 | 极低 | 很高 | 保留现代 Xposed API | 维持作用域与动态撤销 |

### 72–73　配置 · 持久化与抽取

| 编号 | 模块 | 改造项目 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [72](#nr-72) | 配置 | 配置持久化 | ★☆☆☆☆ | 很低 | 较低 | 保留现有偏好与 JSON 格式 | 避免小数据跨语言转换 |
| [73](#nr-73) | 配置 | 权重随机抽取 | 不推荐 | 极低 | 较低 | 保留 Kotlin 的累计权重抽取 | 保持低开销与原有概率 |

<a id="engineering"></a>

## 工程与调用边界

### 现有工程

- [app/build.gradle.kts](app/build.gradle.kts) 已通过 `externalNativeBuild` 接入 [native/CMakeLists.txt](native/CMakeLists.txt) 并启用 Prefab。`app/` 是唯一的 Android 模块。沿用仓库根目录的 `native/`，早期讨论中的 `app/src/main/cpp/` 草图已由该结构取代。
- [版本目录](gradle/libs.versions.toml) 锁定 AGP 9.5.3、Kotlin 2.5.0、NDK 28.2.13676358、CMake 3.22.1。工程使用 JDK 21、C++23、最低 API 26、目标 API 37、编译平台 37.2。后续版本以构建脚本为准。
- [Meowra.cpp](native/src/Meowra.cpp) 负责 JNI 核心流程，当前只实现 `JNI_OnLoad`，返回 `JNI_VERSION_1_6`。后续在这里统一初始化和注册 JNI 方法，由 `Bridge/` 转换各调用的参数、转发给对应功能并返回结果。`Feature/<功能名>/` 放具体实现，`Util/` 放通用工具。现有业务没有接入下列原生算法。
- 新增源码放 `native/src/` 并在 `meowra` 目标显式登记，产物为 `libmeowra.so`。带 Prefab 的 AAR 走版本目录、Gradle 和 CMake 的 `find_package`、`target_link_libraries`。先核对供应方式、版本、许可证和安全维护情况，不能假定每个候选库都提供 Prefab。
- [VS 预设](native/CMakePresets.json) 的 ARM64 Debug 用于编辑。Gradle 为各配置和 ABI 准备 Prefab 路径。VS 的 `apk` 和「全部生成」会触发 Gradle，只有明确要求检验时再构建。开发入口见 [README](README.md)。不自行更改构建号。
- 发布前对照原 APK 的 `arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64`，检查原生依赖、64 位设备的 16 KiB 页兼容、Release 混淆后的 JNI 入口和包体增量。32 位目标须验证超过 2 GiB 的文件偏移。[Android ABI](https://developer.android.com/ndk/guides/abis)、[页大小兼容](https://developer.android.com/guide/practices/page-sizes)、[Bionic 大文件说明](https://android.googlesource.com/platform/bionic/+/main/docs/32-bit-abi.md)

### 三条调用路径

| 场景 | 当前方式 | 候选边界 |
| :--- | :--- | :--- |
| 普通相册 | 应用内部目录和共享存储都由 Kotlin 直接打开本地文件，交给 Android 图像框架解码，不经 Shell | 在应用进程内通过 JNI 处理一次完整解码任务。读文件用应用自身权限，无需 Root |
| 隐蔽图库 | 通过已授权的 `su` 会话执行 Shell 文件命令，数据经管道返回 | 独立、受限的已授权进程调用 Linux 文件 API。应用侧继续负责鉴权、解密、解码和 UI |
| 浏览器保存 | WebView 选图并生成归档，Kotlin 提取已加载资源 | 在应用进程批量处理归档字节。WebView 生命周期、网络策略、目标选择和保存流程留在 Kotlin |

**私密**描述相册的认证和加密属性，**隐蔽**描述文件位置，二者可以叠加。**敏感**决定预览遮罩等策略。JNI 仍受应用 UID 和沙箱约束，加载共享库不会取得 Root。一般 Linux 文件访问并不要求 C++，有现成 Android 接口时先评估其成本。[Android 应用沙箱](https://source.android.com/docs/security/app-sandbox)、[android.system.Os](https://developer.android.com/reference/android/system/Os)

### 原生接口的共同约束

1. Kotlin 管理权限、任务优先级、取消、缓存键、索引提交和 UI。C++ 只接收已验证的输入，按任务或大块传输。避免每个扫描行、字符串或文件属性都来回 JNI。明确描述符由谁关闭、缓冲何时失效、位图何时发布。[JNI 指南](https://developer.android.com/ndk/guides/jni-tips)
2. 普通解码可区分成功、不支持、已取消和失败。不支持的格式交还系统。用户取消后立即结束，不能再次启动解码。认证失败、路径校验失败或数据不完整时拒绝发布。写入状态不确定先查日志，不能自动再写一次。进程内原生崩溃无法靠 Kotlin 异常捕获恢复。
3. 对外部图片、归档和索引都检查尺寸、长度、乘法溢出、行跨度、偏移、内存预算和截断。资源在成功、取消和失败路径都要释放。日志只记任务类别、大小分档、时间和错误类别，不记私密内容、密钥、Cookie 或完整 URL。优先采用维护中的库，保留更新渠道和许可证。[Android 原生代码安全说明](https://developer.android.com/privacy-and-security/risks/use-of-native-code)
4. 原图、普通保存、查重与迁移按字节验证。展示位图按尺寸、裁切、方向、透明度、色彩和最终画质验证。编辑副本、历史封面和压缩缓存分别按各自格式与语义验证。不能用牺牲清晰度、改变文件格式或扩大缓存制造性能提升。
5. 候选名称只表达职责。`ImageCodec` 可覆盖 01–15 中已证实值得做的部分，`BrowserImageArchive` 覆盖 46–49。Root 辅助程序若获采用需另行设计独立目标、可信打包及生命周期，当前共享库并不提供该能力。不要提前加入全部依赖或改变两个 Hook 宿主进程的加载行为。

<a id="roadmap"></a>

## 分期与决策依据

| 顺序 | 范围 | 首先要回答的问题 | 继续条件 |
| :--- | :--- | :--- | :--- |
| A | 01、02、03、10 | 可见项在排队、解码、等待绘制还是与后台编码争用资源？ | 有分阶段真机记录，能复现空白或详情等待 |
| B | 01–09、14，按需 11–13、15 | 同样的图和输出，系统区域解码、调度优化和 C++ 哪种更快？ | 端到端改善可复现，画质与内存达标。05 仅随放大问题立项 |
| C | 46–49 | WebView 归档生成和生成后的字节提取分别耗时多少？ | 输出与旧实现一致，提取占比值得引入依赖 |
| D | 35、36 → 31、33、34 → 32、38、37 | 已授权隐蔽图库能否减少外部命令且保持隔离？ | 先完成只读对照，写入和迁移另做故障恢复验证 |
| E | 39–42 | 现有分块、分享临时文件和缓冲区寿命是否造成实际问题？ | 优先复用现有系统密码实现，旧文件和分享兼容 |
| F | 16–30、50–59 等 | 规模增大后，时间花在解析、文件检查、压缩还是 I/O？ | 只对有证据的部分开展原生试验，其余保留现状 |

<a id="measurement"></a>

## 性能评估方法

### 先测普通相册首次加载

- **固定输入**　建立独立测试相册，包含普通 JPEG、渐进 JPEG、透明 PNG、WebP、手机竖拍、超长插画、广色域图和少量视频。分别测试应用内部与共享存储。记录分辨率、文件大小和格式分布。约束设备温度、刷新率、屏幕方向、主题、构建类型和滚动轨迹，交替测新旧版本。
- **区分冷热**　分开记录首次解码、只有磁盘缩略图、内存压缩数据、完整位图命中。用未访问的测试文件或隔离测试目录和新进程做冷测，注明系统页缓存未必冷。设置里的清缓存同时涉及浏览器，`GalleryThumbnailCache.clear` 不清进程内所有位图缓存。不要通过清除应用数据测试，私密图库密钥可能丢失。
- **统一时间点**　从网格项首次进入视口计时，区分排队、文件校验和打开、读取与解码、位图就绪、首次实际绘制、完全显现。已经预读完的项等待计零。记录整个可见期都未出图的比例，不能只统计最终解码成功的图片。当前异步到图还有 150 ms 淡入，不能把整段动画归为解码耗时。
- **滑动轨迹**　冷开首屏、匀速向下、连续快速甩动、突然反向、停稳再回滑。按每帧可见空白项数、可见项总数统计空白比例，同时记可见等待 P50/P95、每秒可用图数、过期任务占用时间、长帧和帧耗时。区分真正空白与已有小预览但还未清晰。
- **详情轨迹**　点开、连续翻页、旋转、双击或捏合、立即返回。分别记点击到首帧、清晰图、放大图的耗时。私密相册另记认证完成后的耗时。记录总 CPU 时间、Java 与原生峰值内存、GC、读写量、重复解码数和取消延迟。
- **对照组**　A 用当前实现。B 只改 Kotlin 调度和压缩时机。C 在 B 上试系统区域解码。D 只在适用 JPEG 上改用原生实现。保持同一组缓存上限、目标尺寸、动画、质量和并发配置，另做并发实验时仅改变一个条件。记录每组样本数和波动，低频格式单独统计。
- **判断**　若 B 已消除主要等待就保留 B。若 C 或 D 的整段滚动和点击体验在多轮对照中稳定改善，且没有兼容或资源回退，再选维护成本低的方案。单次最快结果、独立解码库跑分和猜测的倍数都不能代替实测。[Android 基准测试](https://developer.android.com/topic/performance/benchmarking/benchmarking-overview)

### 当前流水线中应保持的行为

- 照片四列，边长按窗口宽度的四分之一向上取整至 10 像素一档，范围 192–384。封面按卡片比例，目标高按 64 像素分档，范围 384–1024。首屏、滚动预取与实际显示共用尺寸。`previewScale` 不放大源图，并限制极长图的缩放后长边。遮罩预览使用独立的 12 像素目标。
- `GalleryDecodeQueue` 有五个队列。普通预览 4、受保护预览 2、视频预览 2，三者各为可见项保留 1 个名额。详情 2，压缩预览恢复 2。它们可能同时运行。已开始的同步解码可能继续占用名额，取消排队请求与停止正在运行的解码要分开统计。
- `GalleryPhotoPrefetch` 随方向预取并取消远处请求。常规照片网格停稳 200 ms 后才额外预热更远的压缩预览。隐蔽相册不走同一套滚动方向预取。压缩和写盘已释放解码名额，但仍会争用 CPU、内存带宽或存储。
- `GalleryBitmapCache.load` 合并同键请求。`GalleryPhoto` 有小图时可能等停稳后再取清晰图。详情走独立缓存和队列，不能直接拿方形裁切结果当完整大图。进入私密相册的预读在授权后启动，锁定封面仍按独立遮罩规则显示。

<a id="details"></a>

## 逐项说明

编号与上方总表一致。每项先说明当前代码，再说明可选改法、风险和验证条件。源码链接指向文件，按文中的函数名定位，避免行号随迭代失效。

<a id="group-01"></a>

## 01–15　图库 · 图片解码与编辑详解

[返回总表](#overview)

<a id="nr-01"></a>

### 01 JPEG 缩略图解码

**★★★★★**　预期收益 高　·　实现风险 中高　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt)

- **现状**　`decodeImageBitmap` 在 API 28+ 对普通本地图片走软件 `ImageDecoder`，已有目标缩放和裁切。API 26–27、加密或隐蔽文件走流式 `BitmapFactory`。系统 JPEG 路径已有原生实现。[Skia 源码](https://skia.googlesource.com/skia/+/main/src/codec/SkJpegCodec.cpp)
- **方案**　先限定到可直接读取、颜色与方向明确的常规静态 JPEG。复用 Kotlin 算出的目标尺寸和裁切框，用 `libjpeg-turbo` 选取足以覆盖目标的缩小解码档位，然后精确缩放并居中裁切。只在格式和缓冲区兼容时直接写入目标位图。对比 04 的系统区域方案。
- **风险与边界**　换库本身未必提速。渐进式、CMYK、特殊 ICC、广色域或带增益图的文件先走系统。尺寸、步幅和总内存检查必须早于分配。JPEG 库的错误返回和资源释放不能导致整个进程退出。
- **验证**　用同一相册比冷首屏、快速滚动 P95 和空白比例。覆盖小图、奇数边、长图、八种方向、损坏输入及窗口旋转。核对裁切边缘与色彩，记录走系统的比例。若只在微基准占优，保持系统默认。

<a id="nr-02"></a>

### 02 图片解码中途取消

**★★★★★**　预期收益 高　·　实现风险 中等　·　[GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt) · [GalleryScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryScreen.kt)

- **现状**　`GalleryDecodeQueue.startNext` 已优先挑可见项，`GalleryPhotoPrefetch` 能取消远处的协程。`load` 在同步解码前后检查取消，正在执行的调用可能仍占着名额。可见项和预取任务可以共用同一张图的解码结果。
- **方案**　先在打开文件、开始解码之前复查请求是否仍然有效。将取消信号绑定到合并后的请求，在最后一个有效消费者离开后才停止。若使用原生 JPEG，按一批扫描行或输入块检查取消，避免每行回调 Kotlin。取消后清理半成品并唤醒队列。
- **风险与边界**　取消预取时可能仍有可见项在等。信号必须能在阻塞调用期间发出，不能只靠返回后的检查。旧任务结束不得移除同键新请求，队列名额只归还一次。渐进解码的可中断点可能较少。[协程取消语义](https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/ensure-active.html)
- **验证**　快速甩动、急停反向、预取转可见、旋转、离开相册和同图重入。测取消到归还名额的时间、过期任务消耗的 CPU 时间和新可见项的等待时间。不得因取消出现失败占位、缓存半图或转入系统重解。

<a id="nr-03"></a>

### 03 图片详情解码

**★★★★☆**　预期收益 中高　·　实现风险 中高　·　[MeowraScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/MeowraScreen.kt) · [GalleryImageScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryImageScreen.kt) · [GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　`MeowraScreen` 完成授权后压入详情路由。`ZoomableGalleryImage` 得到实际布局约束后才调用 `rememberGalleryBitmap`。详情按视口解码，当前页优先，前后各预加载两页。
- **方案**　第一步只改启动时机。授权成功后，若能确定扣除系统栏与工具栏的最终视口，就与转场并行请求同一个详情键。视口不确定时只准备可复用信息。之后再对照 01 的原生路径，保留适宽计算。
- **风险与边界**　错估视口会重复解码。详情用完整构图，网格正方形不能充当详情尺寸依据。保留放大目标长边 `max(3072, 视口宽, 视口高)` 和已达到原尺寸时的复用规则。授权撤销或快速返回后不得发布旧图。
- **验证**　分别测点击至首帧、清晰帧和单张解码次数。验证横竖屏、超长图、同一张连续打开、随机浏览、查重组、视频邻页、编辑副本跳转和快速退出。若提前启动已解决等待，无需替换详情解码器。

<a id="nr-04"></a>

### 04 图片区域解码

**★★★★☆**　预期收益 高　·　实现风险 中高　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt)

- **现状**　`previewScale` 决定缩放上限，`centerCrop` 选居中的矩形。`ImageDecoder.setCrop` 裁的是缩放后的输出，不能据此推断源图只解码了中心部分。[Android 裁切说明](https://developer.android.com/reference/android/graphics/ImageDecoder#setCrop(android.graphics.Rect))
- **方案**　把最终区域按原有取整和 EXIF 方向反算回源图。先测 [BitmapRegionDecoder](https://developer.android.com/reference/android/graphics/BitmapRegionDecoder)，再对照 libjpeg-turbo 的行跳过和横向裁剪。按解码对齐要求扩边，最后精裁，复用 06 的缩放。
- **风险与边界**　JPEG 跳行仍可能要扫描前面的压缩数据。横裁边界、色度插值、旋转后宽高交换及极长图的分辨率上限都会影响输出。接近整图时省下的计算可能小于额外探测成本。[局部解码说明](https://github.com/libjpeg-turbo/libjpeg-turbo/blob/main/doc/libjpeg.txt)
- **验证**　对照接近方形、极宽、极高、旋转长图和相册封面，核对中心点、边缘、尺寸和实际读取字节。仅在受益的图形类别启用，其他仍按旧算法。

<a id="nr-05"></a>

### 05 超大图片分块加载

**★★★★☆**　预期收益 高　·　实现风险 高　·　[GalleryImageScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryImageScreen.kt) · [GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt)

- **现状**　详情放大当前用更大整张位图，长边目标见 03。超大图和频繁翻页可能使多个大位图同时驻留。
- **方案**　保持原有整图作为底图，仅在放大后按可见源区域解码局部块，保留少量相邻块。平移、缩放、换页时丢弃无关请求。先用系统区域解码验证，只有调度或解码已证实受限才写原生实现。
- **风险与边界**　拼缝、比例跳变、重复读取和块长期滞留都可能抵消收益。保持原来的最大缩放、目标画质和手势，不借此新增超分辨率模式。私密流不能为了随机访问落地明文。
- **验证**　以超长插画和大尺寸照片测连续放大平移的帧耗时、峰值内存与重复读取量。反复缩回、旋转、退出后检查图块释放。普通网格慢不单独触发此项。

<a id="nr-06"></a>

### 06 图片缩放与重采样

**★★★★☆**　预期收益 中高　·　实现风险 中等　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt)

- **现状**　普通本地文件已在 `ImageDecoder` 设置目标尺寸。流式路径按 `inSampleSize` 采样后用 `Matrix` 合并部分变换。视频帧和 96 像素预览也会缩放。
- **方案**　只优化仍有大中间位图或重复缩放的路径。将裁切、方向、缩放尽量合为一次输出，复用成熟库的向量化内核。保留标量或系统实现覆盖不支持的设备。
- **风险与边界**　按真实行跨度访问，保留预乘透明度与颜色空间。缩放滤波不能悄悄改为更粗糙的最近邻。小图的转换与 JNI 成本可能更高。
- **验证**　比较透明边缘、细线、渐变、棋盘、奇数宽度及缩小后只剩一行的情况。统计峰值临时字节与单张 CPU 时间，同时对比网格清晰度。

<a id="nr-07"></a>

### 07 图片解码缓冲区复用

**★★★★☆**　预期收益 中高　·　实现风险 中高　·　[GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　`GalleryBitmapCache` 已有结果缓存与同键合并，但未直接控制系统解码器内部工作区。此项仅针对新增原生路径或可明确归属的临时分配。
- **方案**　让每个并发任务独占有限的行缓冲和解码上下文，按容量复用并在归还时重置。大图异常扩容后及时释放。统计所有队列合计的峰值，不额外建立一套长期原图缓存。
- **风险与边界**　仍由 Compose 显示的 Bitmap 不得归还工作池。取消、异常、内存紧张时释放锁、引用和超额内存。保护内容的临时区与普通任务隔离并在复用前清理，见 40。
- **验证**　交替解码大图、小图、损坏图，重复取消和并发翻页。观察原生分配、Java 分配、GC、常驻内存及退出后是否回落，排查错图或旧像素。

<a id="nr-08"></a>

### 08 图片尺寸与格式识别

**★★★★☆**　预期收益 中等　·　实现风险 较低　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt) · [BrowserHistoryRecording.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserHistoryRecording.kt)

- **现状**　普通 `ImageDecoder` 回调已提供尺寸。`decodeImageStream` 需要边界、EXIF 和像素三个步骤，复用 256 KiB 的 mark/reset 窗口，头太大才可能重开。编辑另有尺寸探测。历史录制用前 512 字节辅助识别格式。
- **方案**　优先复用同一次打开时得到的尺寸、类型和方向，记录重开次数。只在重复解析可测时引入有界头部探测。流不可回退时保留已读前缀交给真正解码器，维持历史和普通图各自的判定规则。
- **风险与边界**　文件名、声明 MIME 或头部签名都不足以确认整图有效。限制元数据长度与像素乘积，未知格式、超长头和信息矛盾交回原路径。
- **验证**　区分普通文件、加密流、隐蔽流和历史 GZIP。比较每张打开次数及首个像素等待，覆盖扩展名错误、伪装为图片的错误页、缺失尺寸和巨大元数据。

<a id="nr-09"></a>

### 09 EXIF 信息提取

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　`decodeImageStream` 通过 AndroidX `ExifInterface` 获取方向，交换轴后重新算目标和裁切。普通 `ImageDecoder` 已处理方向。
- **方案**　仅在 08 证实 EXIF 成本高时复用原生库已有的方向信息。定义清楚输出像素是否已转正，保持所有 EXIF 方向映射。没有必要为单一字段引入全量元数据解析器。
- **风险与边界**　重复旋转、镜像顺序、大小端、缺失方向或异常字段会导致错误构图。不要保留定位等与预览无关的元数据。
- **验证**　用四角标号且宽高不等的样图覆盖方向 1–8、无 EXIF、损坏 EXIF、大头部。封面、缩略图、详情和编辑结果朝向必须一致。

<a id="nr-10"></a>

### 10 JPEG 缩略图编码

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt) · [GalleryThumbnailCache.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryThumbnailCache.kt)

- **现状**　`packPreview` 对不透明位图用 JPEG 质量 95，有透明通道则用 PNG。普通异步管线会生成 96 像素小图，编码通道容量 64，满时丢最旧的任务。停稳后的 `packOnly` 另有调用路径。
- **方案**　先在快速滑动时给新可见项让出 CPU，对新编码限速或短暂推迟，停稳再补。若编码本身仍占主要时间，复用 01 的库比较直接输出方案，保留尺寸、质量和现有缓存发布逻辑。
- **风险与边界**　不能阻塞显示队列、无限堆积位图或挤掉所有后续缓存。相同质量数字不保证不同编码器结果相同。透明图不能强制转 JPEG，受保护预览不能写入磁盘。
- **验证**　比较冷滚动、随即回滑和停稳后的恢复速度。记录编码排队、压缩后大小、磁盘写量、内存峰值及回读画质，避免把成本简单推到下一次浏览。

<a id="nr-11"></a>

### 11 PNG 编解码

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt)

- **现状**　PNG 同时用于透明缩略图、自定义封面和编辑副本。`addEditedImage` 与 `setAlbumCover` 需要保留编辑或裁切后的完整结果。
- **方案**　分别测解码与编码。候选为 libpng 或 libspng，流式处理受支持的格式，优先在内存缩略图试验。编辑仍按既有输出规格写 PNG，不直接替换原图。
- **风险与边界**　透明度预乘、调色板、隔行 PNG、色彩配置及动画的首帧选择都需兼容。压缩参数可能改变输出字节进而影响编辑副本查重。
- **验证**　用半透明边、调色板、16 位图和异常输入比较回读像素、耗时、大小及重复保存行为。跨版本字节要求不能满足时保留系统编码。

<a id="nr-12"></a>

### 12 WebP 编解码

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt)

- **现状**　WebP 目前共用系统解码和预览缓存，未见独立的逐像素处理。
- **方案**　仅在静态 WebP 占比高且耗时明显的设备，对照 libwebp 的缩放与裁切解码。动态、特殊色彩、无法确认语义的输入继续交给系统。
- **风险与边界**　透明通道、无损模式、动画首帧和色彩管理容易出现差异。额外解码库带来包体与持续更新成本。
- **验证**　按有损、无损、透明和动态分组，比较首图、最终画质、CPU 和每 ABI 包体。无稳定端到端收益则不打包。

<a id="nr-13"></a>

### 13 AVIF、HEIF 解码

**★★☆☆☆**　预期收益 不确定　·　实现风险 高　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　AVIF、HEIF 的实际解码能力依赖 Android 版本和设备。历史记录能识别某个文件头，并不说明当前设备能完整解码该格式。
- **方案**　先按设备统计支持与解码时间。只有在既有可显示内容确实慢时才对照 libavif 或 libheif 及其所需后端。扩展原本不支持的格式要单独决定。
- **风险与边界**　多图容器、旋转、HDR、色彩转换、解码后端、许可与包体都影响选择，软件实现也可能慢于设备现有路径。
- **验证**　按设备测试普通、宽色域与高位深样图，比较颜色、首帧、耗时、发热和内存。支持范围或显示行为变化时不要默认切换。

<a id="nr-14"></a>

### 14 图片旋转与镜像

**★★☆☆☆**　预期收益 较低　·　实现风险 较低　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [Background.kt](app/src/main/kotlin/cn/starlight/meowra/ui/Background.kt)

- **现状**　流式路径已经用 `Matrix` 合并 EXIF 与缩放，裁剪编辑另有用户指定的四分之一圈旋转。
- **方案**　只在 01、04 或 15 的同一次输出中顺带处理旋转与镜像。先还原照片方向，再应用用户旋转。已经转正的输入不再重复处理。
- **风险与边界**　转置和横向镜像先后顺序会改变输出，90°、270° 时要交换宽高和裁切坐标。
- **验证**　核对不对称标尺图的四角，覆盖八种 EXIF 和四个编辑角度。若额外变换导致再分配整图，优先保留原矩阵实现。

<a id="nr-15"></a>

### 15 图片裁剪与导出

**★★★☆☆**　预期收益 中高　·　实现风险 中等　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt) · [Background.kt](app/src/main/kotlin/cn/starlight/meowra/ui/Background.kt) · [BackgroundCropScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/BackgroundCropScreen.kt)

- **现状**　`addEditedImage` 根据可用内存与源尺寸设像素预算，解码后由 `BackgroundCrop.drawArea` 绘制，另存 PNG。自定义封面独立保存。
- **方案**　将可见裁切框按缩放、平移、方向和旋转反算到源图，仅解码含滤波边界的区域，输出尺寸沿用原像素预算。先只在普通可定位文件试验。
- **风险与边界**　选区外扩、越界和一像素偏移会造成导出与预览不符。保留查重确认、敏感标记以及临时文件保护，不能覆盖原件或允许视频进入图片编辑。
- **验证**　核对自由比例、固定比例、贴边、旋转、重复保存、取消、空间不足和私密相册。解码新 PNG 比较选区与尺寸，确认索引仅新增目标副本。

<a id="group-16"></a>

## 16–20　图库 · 缩略图缓存与视频详解

[返回总表](#overview)

<a id="nr-16"></a>

### 16 缩略图磁盘缓存读写

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryThumbnailCache.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryThumbnailCache.kt) · [GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt) · [StorageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/StorageUtil.kt)

- **现状**　`GalleryThumbnailCache` 管理 `gallery-thumbnails-v1`。容量 128 MiB，单条限 1 MiB，按 4 KiB 计占用。启动按使用时间恢复，查询命中不刷新顺序，成功读取后同文件最多每 6 小时更新一次时间记录。
- **方案**　先拆开测属性读取、查找、读文件、解码压缩数据和写入。若小文件开销明显，再做批量元数据读取或每任务一次原生读。保留按位置、文件名、尺寸区分的键和原图大小、修改时间校验。
- **风险与边界**　只允许应用内部或共享存储的常规非敏感预览落盘。封面也受相册及来源限制。临时文件发布前重查资格和源文件属性。新实现要与 `clear`、缓存统计和删除受保护条目的逻辑共用状态。
- **验证**　测冷索引恢复、首次写盘、回滑命中。并发切换敏感或私密、修改原件、清缓存、删除相册和迁移位置，检查没有过期图复现，也没有改变淘汰顺序。

<a id="nr-17"></a>

### 17 缩略图内存缓存管理

**★★☆☆☆**　预期收益 较低　·　实现风险 高　·　[GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt)

- **现状**　`gallerySmallPreviews`、`galleryPackedPreviews`、`galleryPreviewCache`、`galleryViewerCache` 分别保存小图、压缩字节、网格位图和详情位图。上限随运行时内存变化，封顶分别为 6、24、32、40 MiB。
- **方案**　保留 Kotlin 的键、合并和淘汰策略。把 07 的原生工作区、在途解码和页面仍持有的图一起纳入测量。只在原生分配确有问题时考虑受限池，避免同时存相同像素两份。
- **风险与边界**　LRU 淘汰不代表渲染完成。不得释放仍在显示或合成的像素。遮罩、清晰图和私密数据要分开管理。把数组移到原生堆也占进程内存。
- **验证**　低内存设备连续进退、快速回滑、切换相册、旋转及前后台切换，检查总内存、重复解码、错图和失效引用。只看 Java 堆下降不能判定有效。

<a id="nr-18"></a>

### 18 视频缩略图抽帧

**★★★☆☆**　预期收益 中等　·　实现风险 高　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [util/gallery/GalleryVideo.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryVideo.kt) · [GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt)

- **现状**　`videoMetadata` 使用 `MediaMetadataRetriever`。API 27+ 按目标和旋转信息请求缩放帧，API 26 使用普通抽帧。封面与详情时间点不同，之后按目标比例处理。
- **方案**　先区分打开媒体、定位同步帧、解码和裁切。确有瓶颈再小范围对照 NDK MediaExtractor 与 MediaCodec 组合。仅对可安全定位的普通视频试验，沿用独立视频队列。
- **风险与边界**　频繁创建解码器可能抢占正在播放的视频资源。保留旋转、宽高、取帧时刻、异常降级及受保护数据源。不能把私密视频先解密到磁盘。
- **验证**　混合网格中测试横竖视频、旋转元数据、短片、首帧黑屏、无尺寸和损坏文件。比较首帧等待、并发图片延迟及播放资源是否释放。

<a id="nr-19"></a>

### 19 视频元数据提取

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt) · [util/gallery/GalleryVideo.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryVideo.kt)

- **现状**　`importMedia` 会尝试从内容提供者查询时长。未获得有效时长时，`copyMedia` 才调用 `videoDuration` 探测。索引按毫秒保存。
- **方案**　先统计已有时长命中率。若大量视频都要重开，尝试在同一次可信元数据读取中取齐所需信息，再对照 NDK 提取器。
- **风险与边界**　不同来源单位和时长可用性不同。不能因无法识别时长就误删视频。加密或隐蔽来源必须保留原有数据源约束。
- **验证**　检查未知时长、时长小于一秒、长视频、提供者已返回时长和迁移后重读。比每个视频打开次数、总导入时间、网格显示与索引值。

<a id="nr-20"></a>

### 20 视频播放解码

**★☆☆☆☆**　预期收益 较低　·　实现风险 很高　·　[ui/widget/GalleryVideo.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryVideo.kt) · [util/gallery/GalleryVideo.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryVideo.kt) · [GalleryImageScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryImageScreen.kt)

- **现状**　`GalleryVideoPlayer` 使用系统 MediaPlayer，`GalleryVideo` 结合页面状态管理画面、音频焦点、进度和手势。普通文件直接交播放器，其他文件通过 `MediaDataSource`。
- **方案**　保留系统播放器。先用 33、41 排除供数问题。只有平台解码器无法满足明确需求时才另案评估 MediaCodec 或 FFmpeg，包含体积与许可证成本。
- **风险与边界**　原生重写还要承担音画同步、输出表面、暂停恢复、音频焦点和硬件兼容，风险远高于单帧解码。
- **验证**　检查前台当前页才播放，横滑回弹不丢手动暂停，翻离后保留 5 秒进度。静音不抢焦点，旋转、倍速、亮度、音量、双击跳转和相邻页预览保持一致。

<a id="group-21"></a>

## 21–30　图库 · 索引、批处理与导出详解

[返回总表](#overview)

<a id="nr-21"></a>

### 21 大型相册索引解析

**★★★★☆**　预期收益 中高　·　实现风险 中等　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt)

- **现状**　`readIndexContent` 取完整字节，`readIndex` 转字符串和 `JSONArray`，`readImage` 还做文件属性、路径验证与模型构造。启动耗时可能主要在 25。
- **方案**　分别计时读盘、JSON、逐文件校验、构造与排序。先试 Kotlin 流式读取，再对照 [simdjson](https://github.com/simdjson/simdjson) 的批量字段提取。把跨 JNI 字符串和模型创建算进结果。
- **风险与边界**　保留 `importedCover` 旧字段、`customCover`、时长、敏感、置顶、随机与 `imageOrder`。即使私密标志缺失，也要根据密文图片或封面恢复私密属性。不能略过路径校验或把解析失败解释为空库并覆盖。
- **验证**　用空库、旧版、千张和万张合成索引对照全模型、顺序、默认值和失败行为。分别测正常加载和严格迁移校验，比较峰值内存、临时分配及首次可交互时间。

<a id="nr-22"></a>

### 22 相册索引序列化

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt)

- **现状**　`encodeIndex` 建完整 JSON 对象树再转 UTF-8。普通提交原子写 `albums.json`，迁移和加密转换日志还依赖索引摘要，有时还需保留源端剩余索引内容。
- **方案**　先对照 Kotlin 流式写和 RapidJSON 写入器。将同一份确定的字节用于计算摘要与实际发布。普通提交、迁移和转换分别评估，保留旧文件格式。
- **风险与边界**　转义、字段遗漏、数字精度、空值与键顺序都可能改变实际字节。已有日志引用的旧索引不能通过重新序列化来验证。提交成功后才更新内存状态。
- **验证**　覆盖重命名、置顶、敏感批改、跨册移动与特殊字符。新旧读取器交叉读，在日志写入、文件同步与索引替换前后模拟中断，确认可恢复且不会丢相册。

<a id="nr-23"></a>

### 23 大型相册排序

**★★☆☆☆**　预期收益 较低　·　实现风险 较低　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt) · [GalleryImageScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryImageScreen.kt)

- **现状**　`GalleryAlbum.images` 无显式顺序和置顶时复用原列表，否则按置顶分组或用整数映射与稳定计数排序。详情的随机浏览顺序单独维护。
- **方案**　保留现有线性实现。若超大列表重排确有成本，先复用未变结果，最后才比较原生整数位置数组，返回排列索引即可。
- **风险与边界**　不能混淆存储顺序、网格显示顺序、随机相册和本次随机浏览。未排入顺序的新图要在组内靠前且彼此稳定。
- **验证**　用 GalleryAlbumTest 和混合置顶、缺失顺序项、增删、旋转、随机打开锚点回归。测构造相册的时间和附加分配。

<a id="nr-24"></a>

### 24 文件名搜索与匹配

**★★☆☆☆**　预期收益 较低　·　实现风险 较低　·　[GalleryScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryScreen.kt)

- **现状**　`GalleryAlbumScreen` 的 `photoGroups` 按相册、重排、搜索词等状态计算，文件名用忽略大小写的子串匹配。查重结果独立于当前搜索。
- **方案**　先测输入到网格更新的时间。必要时在 Kotlin 复用可比较数据，丢弃过时的搜索结果。若有稳定的大批量瓶颈再比较按批返回命中位置的原生匹配。
- **风险与边界**　简单按 UTF-8 字节转小写可能改变匹配结果。搜索不应改变选中项处理顺序、查重范围和原相册排序。
- **验证**　用中文、英文大小写、重音、表情、同名文件和快速删改搜索词对照结果及顺序，验证多选仅处理当前显示的勾选项。

<a id="nr-25"></a>

### 25 批量文件属性读取

**★★★★☆**　预期收益 中高　·　实现风险 中等　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt) · [GalleryThumbnailCache.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryThumbnailCache.kt) · [StorageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/StorageUtil.kt)

- **现状**　`readImage` 使用不跟随符号链接的属性查询及规范路径检查，同时记录已知大小。`SharedImageObserver` 负责共享目录变动。`albumBytes` 也读取文件大小。
- **方案**　先复用同一次检查已获得的属性。若大量跨层调用是瓶颈，再批量返回存在性、类型、大小、时间及逐项错误。普通相册直接使用应用权限，隐蔽目录见 35。
- **风险与边界**　批处理不一定减少每个文件需要的系统调用。保留普通加载与迁移严格校验的差别，权限失败不能当作真实零字节，不能把密文长度当明文长度。
- **验证**　对照缺失、被替换、符号链接、共享目录移动、监听不可用和权限丢失。分开测属性查询与 JSON，确认索引、查重预筛、存储统计一致。

<a id="nr-26"></a>

### 26 批量文件复制与移动

**★★★★☆**　预期收益 中高　·　实现风险 中高　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　`moveImages` 在相同保护属性下通常只需提交两册索引，跨私密边界才转换文件。`moveAlbums` 是跨存储位置迁移，`importMedia` 还要支持内容提供者。
- **方案**　只对确实搬运字节的普通文件评估原生批量复制。源和目标为可用文件描述符时才选择适用的文件 API。管道、不可定位 URI、需要加密或逐字节校验时保留流式路径。
- **风险与边界**　不可绕开内容授权、查重确认、转换日志和旧文件清理顺序。跨文件系统不能假设可以直接重命名。取消或失败只处理本次创建的文件。
- **验证**　覆盖多选顺序、重复跳过后留在源册、源册封面、跨私密边界、混合图片视频、空间不足、中途取消。比较真实复制字节数和端到端耗时。

<a id="nr-27"></a>

### 27 批量文件查重

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryFingerprints.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryFingerprints.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt)

- **现状**　`findDuplicates` 对全明文普通相册先按文件大小分组。`checkedWrite` 用 `GallerySizeIndex` 优先筛选候选，`GalleryFingerprints.read` 复用 64 KiB 缓冲计算明文长度与 SHA-256。
- **方案**　先统计候选比例、实际读取量和等待图库锁的时间。只对同类普通文件尝试批量读取，保持有界并发。私密流在应用内解密，隐蔽流走 34。
- **风险与边界**　同批保留第一份，未知大小仍须比对。仅图片写入排除视频，不能用弱摘要替代最终判断。确认弹窗期间释放图库锁，回来后重新核对目标。
- **验证**　回归 GalleryFingerprintsTest。覆盖同大小不同内容、同内容不同名、跨缓冲边界、不可读、重复移动、手动全册查重、取消和共享目录改动，核对分组、顺序与不可读计数。

<a id="nr-28"></a>

### 28 SHA-256 计算

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[GalleryFingerprints.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryFingerprints.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt)

- **现状**　当前通过 `MessageDigest` 计算 SHA-256，系统已有原生密码提供者。查重保存十六进制，迁移保存 Base64，隐蔽文件检查也会转换摘要表示。[Conscrypt](https://source.android.com/docs/core/ota/modular-system/conscrypt)
- **方案**　默认保留系统实现。分开测只读、内存摘要与读写加摘要。只有 CPU 占比足够大，才对照受维护的标准实现，并计入 JNI 复制和包体。
- **风险与边界**　不能更换算法、截短摘要或改动既有日志表示。错误和取消后不得把上个文件的状态带到下一个文件。
- **验证**　用固定样本和不同分块长度交叉验证完整摘要及编码。统计相同读盘条件下的总体时间，只在摘要确为瓶颈时继续。

<a id="nr-29"></a>

### 29 文件完整性校验

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt) · [RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/RootGalleryFiles.kt)

- **现状**　`moveAlbums` 在规划时取得源和目标摘要，普通目标写入时已经用 `DigestInputStream` 校验。`recoverMigration` 和 `clearMigratedSource` 在不同时间点重新判断状态。
- **方案**　只合并同一阶段、同一可信数据流上的重复工作。迁移对存储字节校验，私密文件原样复制密文。相册查重比较明文。两者不可互换。
- **风险与边界**　不能删除写入前、恢复时或清理源文件前的独立复核。输入流摘要也不能单独证明落盘后的文件从未发生变化。
- **验证**　分别模拟复制截断、目标已存在但不同、来源在确认后改变、索引改变及重启恢复。应拒绝错误发布并保留可恢复副本，记录实际省下的读取次数。

<a id="nr-30"></a>

### 30 ZIP 打包导出

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[GalleryZip.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryZip.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt)

- **现状**　`GalleryZip` 采用 DEFLATED 的零压缩级别，保留 CRC，并非 STORED 条目。读写块为 128 KiB，外层输出缓冲 512 KiB。整册导出按存储顺序打 ZIP，多选保存逐个输出原文件。
- **方案**　先测小文件条目管理占比。若值得再对照 [minizip-ng](https://github.com/zlib-ng/minizip-ng) 的流式输出。沿用 `GalleryExportNames`、时间戳、进度、私密解密和隐蔽批量读。
- **风险与边界**　文档提供者可能无法回退定位。保留 Unicode 规范化、同名编号、保留名称处理、CRC 和大文件兼容。导出 ZIP 仍为未加密的原文件包。
- **验证**　用 GalleryZipTest 及不可定位输出、混合视频、同名、超大条目验证。解包逐个比字节、顺序和文件名，取消只删除本次未完成的输出。

<a id="group-31"></a>

## 31–38　隐蔽图库 · 文件访问与迁移详解

[返回总表](#overview)

<a id="nr-31"></a>

### 31 Linux 原生文件读取

**★★★★★**　预期收益 很高　·　实现风险 高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/RootGalleryFiles.kt) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　`RootGalleryFiles.openFile` 针对隐蔽位置的单文件启动授权会话，校验后先报长度，再由 cat 输出内容。索引可区分文件缺失与读取失败。普通相册不会走这里。
- **方案**　依赖 35 和 36，先做只读原型。在已授权的受限进程中打开文件，验证已打开对象后按需读取，沿用应用侧 InputStream。分别计时授权、会话、打开、传输和图像解码。
- **风险与边界**　共享库自身无额外权限。不得接受任意文件路径或让解码器持有 Root。区分权限拒绝、文件不存在、短读、提前关闭和意外 EOF。保留旧路径的超时与资源回收。
- **验证**　比较首张和连续多张的 P95、会话数与进程启动次数。读完整文件逐字节比较，读取头部后退出应及时关闭。拒绝授权时保留隐蔽数据，不能当作空库覆盖。

<a id="nr-32"></a>

### 32 Linux 原生文件写入

**★★★★★**　预期收益 高　·　实现风险 很高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/RootGalleryFiles.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt)

- **现状**　`writeAtomically` 先写随机临时文件并同步，待写入回调与命令都成功后才在另一阶段发布。普通文件有单独的应用内路径。
- **方案**　在只读路径稳定后才设计写操作。由原生端限定目标，循环处理短写，完成同步与属性复核后等待明确的提交决定。由应用保留成功、取消和回滚的控制权，发布动作见 38。
- **风险与边界**　写完管道不表示调用方成功。通信中断、回调异常、空间不足、权限改变或同步失败不能发布半成品。提交结果未知时先确认存储状态，不能盲重试。
- **验证**　用隔离图库覆盖空文件策略、短写、取消、空间耗尽、同步失败、提交前后断连。已存在目标必须完整可用，重启后无错误覆盖。记录进程数与写入吞吐。

<a id="nr-33"></a>

### 33 视频随机位置读取

**★★★★★**　预期收益 很高　·　实现风险 高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/RootGalleryFiles.kt) · [util/gallery/GalleryVideo.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryVideo.kt)

- **现状**　`openVideo` 在一次会话内循环执行 dd，底层块为 512 KiB，最近两块可复用。连续完整读取 1 GiB 的普通隐蔽视频，理想单遍约触发 2048 次 dd，授权会话仍只有一次。
- **方案**　保持 `GalleryVideoFile` 不变，复用只读描述符并按 64 位偏移 `pread`。按请求补足短读，正确处理尾块，空闲时暂停超时、真实读取时恢复。对叠加私密的视频只返回相应密文字节。
- **风险与边界**　位置、长度、相加和乘块大小都要检查。不能把读取错误报成正常 EOF。拖动、退出、播放器与分享并发时要避免关闭后继续使用描述符。
- **验证**　以头尾交替、顺播、连续拖动、跨 2 GiB 和短尾块对照原字节。测首帧、跳转 P95、读放大和进程数。回归 GalleryVideoFileTest，比较 41 的双层缓存情形。

<a id="nr-34"></a>

### 34 批量文件读取

**★★★★★**　预期收益 很高　·　实现风险 高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/RootGalleryFiles.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt)

- **现状**　`readFiles` 已经每批最多 32 项共用会话，仍需逐文件查询属性和读取。`inspectFiles` 与批量删除也已分批。当前查重与 ZIP 等场景都依赖顺序。
- **方案**　沿用批次和文件次序，一次只流出当前文件的长度与内容，消费完后再继续。先按原批量比较，避免同时改变批次和传输方案。若要支持网格随机取消需单独设计，不能强制所有图片排队等整批。
- **风险与边界**　上个文件没读完时不能把剩余字节当成下一条。中途失败时查重已有逐项重试逻辑，导出则必须沿用失败清理语义。不能因重试重复写已完成条目。
- **验证**　测试 1、31、32、33 项和混合大小文件。分别在头部、正文、尾部中断，核对顺序、大小、摘要、不可读数量、取消延迟和进度回调。

<a id="nr-35"></a>

### 35 文件属性与权限检查

**★★★★★**　预期收益 高　·　实现风险 高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/RootGalleryFiles.kt) · [StorageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/StorageUtil.kt)

- **现状**　`checkedPath` 限定 `/data/meowra/albums.json` 和 `images/` 下格式受限的 UUID 文件。目录与普通文件的属主和属组均须为 Root，权限分别为 `0700` 和 `0600`。普通文件的硬链接计数必须为 1，拒绝符号链接。临时文件另有规则。
- **方案**　建议先做原生对象校验。以可信目录描述符定位受限子项，禁止跟随链接，打开后再核对对象类型、属主、权限和链接数。读取和校验复用同一描述符。禁止把接口扩展为通用文件浏览器。
- **风险与边界**　保留 `storageBytes` 对隐蔽目录使用 `du -sk` 再乘 1024 的占用口径。普通位置 `albumBytes` 统计索引和媒体逻辑长度。权限不足与真实占用为零要区分。
- **验证**　覆盖合法文件、缺失、非法名称、链接、权限或所有权异常、目录被替换及存储统计。不能触及图库外内容。用 StorageUsageTest 和隔离设备复核。

<a id="nr-36"></a>

### 36 Root 进程通信

**★★★★★**　预期收益 高　·　实现风险 很高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/RootGalleryFiles.kt)

- **现状**　`RootCommand` 管理 `su`、超时、等待退出和清理。默认操作时限 25 秒，部分文件操作为 120 秒。现有 CMake 只登记共享库，尚无独立辅助程序。
- **方案**　先验证可信二进制的打包、版本一致性与设备可运行性。按任务复用有明确结束条件的受限进程。协议限定操作、请求标识、对象标识、长度、状态和取消，输入输出有上限，优先保持现有流式背压。
- **风险与边界**　不开放任意命令、任意路径或对外服务，不维持无限期的高权限常驻进程。图片解码、密钥、网络和业务逻辑留在应用。尊重用户授权与系统限制，不兼容时保留原有已授权实现。
- **验证**　比较不同管理环境的启动与复用成本。检查权限被拒、协议版本不同、响应截断、异常退出、超时、切后台和快速取消。确保会话结束后无残留进程、描述符或敏感日志。

<a id="nr-37"></a>

### 37 图库迁移

**★★★★☆**　预期收益 高　·　实现风险 很高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/RootGalleryFiles.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt)

- **现状**　`moveAlbums` 与 `recoverMigration` 统筹位置切换和手动转移。`copyFrom` 在工具支持按字节计数时最多 32 项、通常每批不超过 64 MiB，大于此值的单文件单独处理。旧工具逐个迁入。
- **方案**　只替换批量传输部分。保留源和目标检查、迁移日志、临时文件、每个文件的 SHA-256 核验和目标索引提交。位置切换先保存新位置再清理源。手动转移保留当前设置、跳过同名相册、提交两端索引再清理。
- **风险与边界**　密文原样搬运，自定义封面和相册次序一起转移。切换时的重名处理不同于手动跳过。位置已切换而清理未完成需保留日志。失去 Root 时不能删除或覆盖隐蔽库。
- **验证**　在批中、目标索引发布前后、位置保存后和源清理中断开，再启动恢复。核对目标完整、来源保留范围、同名重编号、旧位置不可用时的回退及每个文件摘要。

<a id="nr-38"></a>

### 38 原子写入与文件管理

**★★★★☆**　预期收益 中高　·　实现风险 很高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/RootGalleryFiles.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GalleryStore.kt)

- **现状**　原有单文件更新允许有条件替换索引。迁入新文件要求不覆盖既有对象。`prepare` 还会检查受管临时文件，删除操作按批校验。
- **方案**　将创建、同步、复核、发布、失败清理分开。临时文件限定同一可信目录，区分允许替换和必须新建的调用。按设备能力验证原子发布和目录持久化，保留原方案可恢复性。
- **风险与边界**　重命名成功与整笔迁移提交成功不同。断连后须借助日志或目标状态判断。只清理归属本次任务且仍匹配约束的文件，绝不能递归清空图库。
- **验证**　在发布前后模拟异常、目标同名并发出现、旧临时文件及清理失败。对照 32、37 的故障矩阵，确认读者只能得到完整版本，重试不覆盖他人文件。

<a id="group-39"></a>

## 39–45　私密图库 · 加密、授权与分享详解

[返回总表](#overview)

<a id="nr-39"></a>

### 39 分块加解密数据处理

**★★★★☆**　预期收益 中高　·　实现风险 高　·　[GalleryEncryption.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryEncryption.kt) · [util/gallery/GalleryVideo.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryVideo.kt)

- **现状**　`GalleryEncryption` 的 `.meowraenc` v1 由 Keystore 包装每文件随机密钥，使用 AES-256-GCM、最多 256 KiB 数据块与认证空终块。顺序流会分配密文和明文数组。
- **方案**　先测每块创建上下文、分配、复制和真实 I/O 的成本。优先在 Kotlin 侧复用每条流独占的临时区。只有应用内数据搬运仍占比高时，再考虑小范围原生复用，保持现有密码提供者。
- **风险与边界**　保持文件头、包裹格式、顺序、长度、附加认证数据和终块语义。当前块认证成功前不交付明文。禁止扩大明文落盘范围或将密钥交给辅助进程。视频必须连续写满块后再写尾块。
- **验证**　用同一安装下的旧样本做双向兼容。覆盖块边界前后、整倍数、短尾、截断、认证失败、关闭和取消。核对正常文件还原字节，异常不能发布半份结果，记录每 MiB 分配量。

<a id="nr-40"></a>

### 40 敏感数据内存管理

**★★★★☆**　预期收益 中高　·　实现风险 高　·　[GalleryEncryption.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryEncryption.kt) · [GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt) · [util/gallery/GalleryVideo.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryVideo.kt)

- **现状**　代码已清理部分原始密钥数组、写缓冲及关闭时的块。顺序流、视频缓存、图片位图、分享管道的实际持有期不同，不能由单个清零动作推断所有副本已消失。
- **方案**　先列出拥有者和最后使用点，减少中间副本。对自有敏感缓冲在替换、异常、取消和关闭时执行可靠清理。不要让明文进入通用原生池、磁盘缩略图、调试转储或日志。
- **风险与边界**　仍由播放器或 UI 使用的数据不能提前覆写。JNI、系统提供者、Bitmap 和 GC 可能有不可控副本。不能承诺全进程无残留。`albums.json` 仍含名称等元数据，改索引加密属于独立格式设计。
- **验证**　用非敏感标记样本检查可控缓冲回收、失败路径、授权过期和缓存资格切换。核对释放后无后续消费者拿到旧内容，内存峰值和分配次数不恶化。

<a id="nr-41"></a>

### 41 视频分块随机读取

**★★★★☆**　预期收益 中高　·　实现风险 高　·　[GalleryEncryption.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryEncryption.kt) · [util/gallery/GalleryVideo.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryVideo.kt) · [RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/RootGalleryFiles.kt)

- **现状**　`openVideo` 检查密钥封装和认证终块，按 256 KiB 明文块定位记录。`BufferedGalleryVideoFile` 每条流复用两块，隐蔽私密视频外层还叠加 33 的 512 KiB 原始读取。
- **方案**　分开统计原始读取和已认证明文命中率。优先复用密文记录区，目标槽在填充前失效，验证通过再发布。按实际访问模式评估是否值得调整读取跨度。
- **风险与边界**　禁止共享不同文件或认证会话的明文块。跨块读取、短尾、读取失败和关闭不得泄漏上一块内容。不能绕开 `MediaDataSource` 的位置、并发和结束语义。
- **验证**　覆盖首尾交替、跨多块、失败后重读、边播放边分享与退出。用真实加密文件测试，逐字节比对解密结果和原视频的相同区间，记录解密次数、实际读取量与请求量的比值及定位延迟。

<a id="nr-42"></a>

### 42 流式解密与分享

**★★★☆☆**　预期收益 中等　·　实现风险 高　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryPrivateShareProvider.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryPrivateShareProvider.kt) · [StorageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/StorageUtil.kt)

- **现状**　`galleryShareIntent` 对私密媒体签发只读 URI。`GalleryPrivateShareProvider` 图片走可靠管道，视频走可定位代理。普通原件走 FileProvider。未加密的隐蔽单图会复制到 `gallery-share`，隐蔽多图和视频使用限时入口。
- **方案**　优先评估复用现有只读机制减少隐蔽单图明文副本。需要定位时对照系统可定位代理，确认接收端需要的名称、类型、大小、重复打开和读取行为。只有拷贝负担可测时才尝试原生缓冲。
- **风险与边界**　5 分钟限制新打开 URI，不保证中断已打开的描述符。缓存副本超过 1 小时才符合清理条件，并非到点必删。改变有效期、定位能力或接收方兼容性都需另行确认。
- **验证**　分别测试单图、多图、视频和混合分享，验证只读授权、重复打开、过期、接收方提前关闭、清缓存和进程退出。私密分享不能新增明文临时文件。

<a id="nr-43"></a>

### 43 AES 加密算法替换

**★☆☆☆☆**　预期收益 较低　·　实现风险 很高　·　[GalleryEncryption.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryEncryption.kt)

- **现状**　现有 `blockCipher` 使用系统 `Cipher` 的 AES/GCM/NoPadding。Android 的 Conscrypt 使用原生 BoringSSL，实际提供者与设备相关。[AOSP 说明](https://source.android.com/docs/core/ota/modular-system/conscrypt)
- **方案**　不引入另一套 OpenSSL 或手写 AES。先处理 39–41 的分配与流式读写。只有独立测量确认标准密码调用是主要成本时，才另行评估成熟实现的兼容性。
- **风险与边界**　更换实现可能改变认证失败处理、旧文件读取和密钥生命周期。绝不以减弱认证、缩短标签或跳过完整性检查换速度。
- **验证**　保持既有文件可读、异常块拒绝输出、应用重启与跨位置密文迁移后行为一致。无明确兼容性和性能证据就维持现状。

<a id="nr-44"></a>

### 44 Keystore 密钥管理

**不推荐**　预期收益 极低　·　实现风险 很高　·　[GalleryEncryption.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/GalleryEncryption.kt)

- **现状**　`wrappingKey` 使用 AndroidKeyStore 和已有别名 `meowra.gallery.files.v1`。系统保护用于封装的密钥。每个文件的数据密钥解包后仍会由应用使用，二者生命周期不同。
- **方案**　保留 Android Keystore 和现有创建、取回、失败处理。不要把包装密钥搬到本地文件、字符串或 C++ 常量。是否由安全硬件支持取决于设备。[Keystore 说明](https://developer.android.com/privacy-and-security/keystore)
- **风险与边界**　找不到原密钥时不能用新密钥冒充旧密钥。卸载或清除应用数据后，共享存储中的原密文可能无法再解密。单独引入每次用钥认证也会改变现有会话体验。
- **验证**　仅在隔离测试环境验证正常重启、旧相册、密钥不可用与读取失败后的文件保留。禁止通过清除用户真实数据模拟丢钥。

<a id="nr-45"></a>

### 45 系统身份认证

**不推荐**　预期收益 极低　·　实现风险 很高　·　[PrivateAlbumAuthentication.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/PrivateAlbumAuthentication.kt) · [PrivateAlbumAuthTimeout.kt](app/src/main/kotlin/cn/starlight/meowra/util/gallery/PrivateAlbumAuthTimeout.kt) · [MeowraScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/MeowraScreen.kt)

- **现状**　`PrivateAlbumAuthentication` 使用 AndroidX 系统认证。`PrivateAlbumSession` 按相册在内存记录授权，以单调时钟判断是否过期。授权默认有效 15 分钟，可选立即、5、15、30、60 分钟或本次会话不过期。
- **方案**　保留系统认证和页面授权。变更私密状态或修改超时时间强制重新认证。打开、编辑、保存和移入在该相册允许时复用授权。退出应用或修改超时后清除授权。
- **风险与边界**　后台任务持有文件或位图不能作为授权凭据。未授权封面仍要遮罩并显示锁。授权时钟独立于 42 的 URI 与缓存清理时间，不得相互延长。
- **验证**　分别验证普通入口、保存弹窗、移动、取消认证、超时、立即模式、旋转、退出重进、系统凭据回退和 Pixiv 保存窗口。相册 A 的授权不得放行相册 B。

<a id="group-46"></a>

## 46–52　浏览器 · 图片提取与历史详解

[返回总表](#overview)

<a id="nr-46"></a>

### 46 Base64 SIMD 编解码

**★★★★★**　预期收益 高　·　实现风险 较低　·　[BrowserImageArchive.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserImageArchive.kt) · [BrowserImage.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserImage.kt)

- **现状**　`extractBrowserArchiveImage` 对 WebView 生成的 MHTML 正文逐行 `readLine`，再用 `Base64.getDecoder().decode(body)`。按 Chromium 每行 76 个编码字符计算，一张 10 MiB 原图约有 183,961 行。该数是调用量估算，不能换算成提速倍数。[Chromium 归档实现](https://chromium.googlesource.com/chromium/src/+/main/third_party/blink/renderer/platform/mhtml/mhtml_archive.cc)
- **方案**　先对照 Kotlin 复用字节缓冲的批量方案，再试 [simdutf](https://github.com/simdutf/simdutf) 的有界输出接口 `base64_to_binary_safe`。按块跨 JNI，按已写长度输出并检查进度。当前热点是解码，不必增加通用编码 API。
- **风险与边界**　Java 基本解码器按行拒绝非字母表字符。原生库的空白、填充和尾组处理可能更宽松。批量拼接不得使原来无效的行变成有效，也不能将下一段边界读入正文。错误时丢弃部分输出。[Java Base64 规则](https://developer.android.com/reference/java/util/Base64)
- **验证**　准备大小不同的 Chromium 样本、填充与无填充尾组、非法字符、跨缓冲换行、空正文和截断。对照成功或拒绝行为、原始字节与内存峰值，分别统计归档生成、提取和保存时间。

<a id="nr-47"></a>

### 47 MHTML 归档图片提取

**★★★★★**　预期收益 高　·　实现风险 中等　·　[BrowserImageArchive.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserImageArchive.kt) · [BrowserImage.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserImage.kt) · [BrowserRuntime.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserRuntime.kt)

- **现状**　`captureBrowserImage` 先用页面脚本挑选资源，普通网页保存可走 `saveWebArchive`，`extractBrowserArchiveImage` 再从文件取图。`captureHistoryImage` 对网页内嵌图复用该路径，主文档直传见 50。
- **方案**　保留选图、超时和导航检查。只将本地归档扫描改成有界字节状态机，区分顶层头、分段头、正文、普通边界与终止边界。按 `Content-Location` 去片段后的候选优先级选择，首选匹配才能提前返回。
- **风险与边界**　不能默认取第一张图片。保留折行 Content-Type、大小写、候选次序、两种编码与空数据处理。不能为了提速补发普通网络请求。保留已启用的高清下载和已知 Pixiv 原图回退，以及取消、换页时删除临时文件。
- **验证**　测试多图、同源不同片段、picture、多候选倒序、边界跨块、同名非图片、残缺归档和选图中途切页。比较 MIME、文件名、字节和请求次数。若主要时间在 WebView 生成归档，只优化扫描的收益有限。

<a id="nr-48"></a>

### 48 Quoted-printable 解码

**★★★★☆**　预期收益 中高　·　实现风险 较低　·　[BrowserImageArchive.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserImageArchive.kt)

- **现状**　quoted-printable 分支逐字符处理 `=XX`、行末等号和行间硬换行。它只影响使用该传输编码的段。
- **方案**　与 47 共用缓冲。批量写连续普通字符，跨缓冲保留未完成转义和换行状态。严格复制当前软换行拼接、硬换行补 CRLF、边界前不额外补行的行为。
- **风险与边界**　错误的十六进制、短转义、空行与末尾等号容易导致单字节损坏。不要把 URL 的百分号解码规则套在这里。非 ASCII 输入及边界情况要和现有实现逐字节比对。
- **验证**　逐字节切分固定样本，验证大小写十六进制、多个软换行、空行、硬换行、截断和坏输入。统计实际归档中该编码占比，过低时保留 Kotlin 分支。

<a id="nr-49"></a>

### 49 Data URI 图片解析

**★★★★☆**　预期收益 中高　·　实现风险 较低　·　[BrowserImage.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserImage.kt)

- **现状**　`captureBrowserImage` 对 `data:` 用首个逗号分隔，校验图片 MIME，去正文里的字面片段，先 `URLUtil.decode`，再按头部决定是否移除空白和 Base64 解码。当前会创建多个大对象。
- **方案**　先减少字符串切片与转换。确有大输入时把百分号解码和 46 的输出串接，复用小块缓冲。区分直接字节与 Base64 正文，不能调用面向表单的解码器把加号当空格。
- **风险与边界**　字面井号和百分号编码的井号语义不同。必须保留转义顺序、当前空白规则与 MIME 校验。JavaScript 回传的完整字符串依然存在，不能承诺端到端零拷贝。
- **验证**　覆盖含加号、百分号、编码逗号、编码井号、空白、非 Base64 二进制、错误头和损坏转义。比文件内容、峰值内存和失败清理，确认不会新发网络请求。

<a id="nr-50"></a>

### 50 历史图片压缩

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[BrowserHistoryRecording.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserHistoryRecording.kt) · [BrowserHistory.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserHistory.kt) · [BrowserPageRequest.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserPageRequest.kt)

- **现状**　`BrowserHistoryRecording.capture` 在主文档读取时同步写 GZIP，图片用 BEST_SPEED，文件和压缩缓冲分别为 64、32 KiB。`BrowserHistory.publish` 另写版本 1 的 `index.gz` 和单独封面。默认 5 个会话，每个 512 MiB。
- **方案**　先测录制开启与关闭对 WebView 读速的差异。只对图片流比较 [zlib-ng](https://github.com/zlib-ng/zlib-ng) 的兼容 GZIP 输出，保留索引结构、逐页边界和完整性确认。不要改为 ZIP、裸 DEFLATE 或另一种存档格式。
- **风险与边界**　已压缩图片的空间收益可能很低。压缩后字节数会影响按页截断，容量还包含封面和索引。并发预载后到先到均按浏览顺序计算。超限或写盘失败不能截断正常网页读取。
- **验证**　回归 BrowserHistoryTest。比较临界容量附近保留的页面、完整响应、未知长度、超限后继续显示、切后台与重启恢复。若更换实现改变可回看的页集合则保留原压缩器。

<a id="nr-51"></a>

### 51 历史图片解压

**★★★☆☆**　预期收益 中等　·　实现风险 较低　·　[BrowserHistory.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserHistory.kt) · [BrowserImage.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserImage.kt) · [BrowserRuntime.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserRuntime.kt)

- **现状**　`BrowserHistoryImage.open` 创建 GZIP 输入流。重看本地图片拦截读取，`copyForGallery` 流式解压到临时文件。历史链接页另走正常链接行为。
- **方案**　优先复用输入缓冲并测解压与 WebView 渲染的占比，再考虑 zlib-ng。保持流式、可关闭和可取消，避免先把整张图解压到内存。
- **风险与边界**　旧会话必须继续可读。完整读取时保留尾部校验和截断错误处理。保留当前页前后各三页优先预载。历史本地图另存绝不补发请求或尝试高清下载。
- **验证**　关闭网络回看旧版图片会话、前后翻页、逐字节验证另存、取消清理、损坏文件和链接与图片混排。分别测首帧、另存耗时与峰值内存。

<a id="nr-52"></a>

### 52 历史记录封面生成

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[BrowserHistory.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserHistory.kt) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　`createCover` 用 `decodeImageStream(240, …)` 从压缩图片取封面，JPEG 质量 82。尺寸、方向和像素探测可能分别打开 GZIP 流。只存链接时也可能临时生成封面。
- **方案**　先记录每张封面的打开次数和实际解压量。尝试像图库流式路径一样复用有界头部，再决定是否复用 01 和 10。保留按页面顺序寻找第一张可用封面的机制。
- **风险与边界**　不能抽到错误页面、改变旋转和缩放语义、持久化本应只存链接的原图或增加额外网络访问。编码大小变化也会影响 50 的容量计算。
- **验证**　首图损坏、无分辨率、旋转 JPEG、透明图片、纯链接模式、后台再次提交和容量临界时，核对封面、索引、临时文件与加载时间。

<a id="group-53"></a>

## 53–59　浏览器 · 网络与解析详解

[返回总表](#overview)

<a id="nr-53"></a>

### 53 网络响应缓冲与预读

**★★☆☆☆**　预期收益 较低　·　实现风险 较高　·　[BrowserPageRequest.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserPageRequest.kt) · [BrowserNetwork.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserNetwork.kt)

- **现状**　`responseStream` 先直传。仅已知长度至少 256 KiB 的图片，在两次请求超过 8192 字节且实际正数短读后，才有机会进入 `ImageReadAhead`。最多两路，各用 128 KiB Okio Pipe。
- **方案**　先记录开启比例、复制次数、等待和队列饱和情况。若确实为拷贝瓶颈才对照有界原生环形缓冲。沿用同一响应、背压、首块直传和协程中止，不再启动另一请求。
- **风险与边界**　网络、WebView 与 Kotlin 之间额外 JNI 可能更慢。未知长度依赖 EOF，关闭、取消、读取错误及已知长度最后一个字节各有不同语义。不能重复通知完成或让写满的管道挂起。
- **验证**　沿用 BrowserNetworkTest 的偏移、大小、满缓冲取消、失败和未知长度用例。核对首块、整图完成与首帧三个时间点及两路名额释放。

<a id="nr-54"></a>

### 54 JSON 接口解析

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[BrowserJson.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserJson.kt)

- **现状**　`browserJsonInput` 限制解压后 1 MiB。`readBrowserJsonLinks` 使用 JsonReader，兼容 BOM、顶层字符串与嵌套匹配，递归收集深度达到 64 时拒绝，前两条可通知预览，达到 N 可提前返回。
- **方案**　保留按需读取。即使 21 引入 simdjson，也不要强迫网络接口先读完整个响应。只有解析时间确实明显、且可保留提前回调时才对照增量方案。
- **风险与边界**　空键按响应顺序选链接。末端数组、省略中间下标与显式下标的结果不同。保持重复项、数量不足提示和提前结束语义，接口地址本身不写成图片历史。
- **验证**　比较首条回调、前两张预览和最终顺序。覆盖多层数组、显式下标、BOM、超限压缩响应、慢尾部、已拿足 N 后的多余数据和取消。

<a id="nr-55"></a>

### 55 Pixiv 作品信息解析

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[PixivLookup.kt](app/src/main/kotlin/cn/starlight/meowra/browser/PixivLookup.kt) · [BrowserSession.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserSession.kt)

- **现状**　`resolvePixivOriginalLinks` 流式读取作品页数组。若 body 先到则暂存，确认 error 表示成功后才按序通知前两张。每个 `urls.original` 必须通过原图校验，最终检查完整列表与文档结束。
- **方案**　保留 Kotlin。若多图作品的解析耗时明显，再评估能否在流式读取时跳过无关字段。对照时也要记录预览回调时机。保持同 PID 刷新、预备页复用、失败关闭及失效原图可重试。
- **风险与边界**　403/404 返回空列表，网络或协议异常通常返回 null。字段重复、原图地址不合法或后续页损坏不能留下误判为完整的列表。保留 Referer 与禁止自动重定向。
- **验证**　测试两种字段顺序、布尔与字符串标志、空数组、重复字段、尾部损坏、首两张可用而后页失败、取消及刷新。对照首图时间和请求总数。

<a id="nr-56"></a>

### 56 URL 解析与匹配

**★☆☆☆☆**　预期收益 很低　·　实现风险 中等　·　[ConfigurationUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ConfigurationUtil.kt) · [BrowserJson.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserJson.kt) · [BrowserImage.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserImage.kt) · [PixivLookup.kt](app/src/main/kotlin/cn/starlight/meowra/browser/PixivLookup.kt)

- **现状**　`normalizeConfigurationUrl`、`browserJsonHttpUri`、`pixivArtworkPidFromUrl`、`isPixivOriginal` 和 `imageReferer` 分属不同入口，允许的协议、用户信息、端口和域名规则不同。
- **方案**　保留 Kotlin 解析，在一个请求内复用已校验的结果。只在确认批量纯字符串扫描是瓶颈时才考虑原生实现，安全决策仍由各入口分别完成。
- **风险与边界**　仅配置可补缺失协议。保留多层斜杠转义、裸竖线编码与已有百分号转义。严格作品地址、分享文本、原图和支持反代的高清转换不能互用宽松匹配。
- **验证**　用 ConfigurationUrlTest 和 PixivLinkTest 比较合法、非法及转义样本，覆盖用户名、非默认端口、重定向参数、路径、查询和片段。

<a id="nr-57"></a>

### 57 HTTP 网络客户端

**★☆☆☆☆**　预期收益 较低　·　实现风险 很高　·　[BrowserNetwork.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserNetwork.kt) · [BrowserPageRequest.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserPageRequest.kt) · [StorageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/StorageUtil.kt)

- **现状**　OkHttp 共享连接池，JSON 手动跟随重定向，Pixiv 查询和原图下载不自动跟随，页面按目标重算 Referer。HTTP 缓存 64 MiB，测试、禁用缓存和含 Cookie 的请求绕过，设置 Cookie 的响应不缓存。
- **方案**　保留 OkHttp。讨论过用 libcurl 替换，但仅在可重复定位到客户端自身瓶颈时才重新评估。先分开测连接、服务器等待、传输和解码。保留 `browserPageCache` 供存储统计和清理。
- **风险与边界**　请求自动重试可能再次抽取随机结果。维持 503 重试处理、跨站请求头隔离、Cookie 回传、原始超时、取消时中断读取和安全校验。HTTP 缓存与历史会话分开。
- **验证**　以 BrowserNetworkTest 验证连接复用、跨源跳转、Referer、Cookie、取消、重试和缓存。清 HTTP 缓存后原历史应能离线打开。只有网络库总体有净收益才继续。

<a id="nr-58"></a>

### 58 DNS 解析

**★☆☆☆☆**　预期收益 很低　·　实现风险 高　·　[BrowserNetwork.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserNetwork.kt) · [BrowserWarmup.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserWarmup.kt)

- **现状**　`warmDns` 限定无用户信息的直连 HTTPS 站点，最近主机有 10 秒去重窗口和数量上限。Android 10 起用 AndroidDns 合并进行中的查询，IP 有效期交系统。
- **方案**　保留现状。统计域名查询与实际建连重叠程度，避免重复预热。原生解析器会多出一套网络状态管理，预计性价比低。
- **风险与边界**　预解析不能变为提前访问随机接口。不能绕过代理、系统网络策略或把预热去重窗口当作 DNS 地址有效期。
- **验证**　测试代理、非 HTTPS、用户信息、网络切换、失败恢复、同域并发。核对正式请求前只有允许的预解析，没有多余 HTTP 请求。

<a id="nr-59"></a>

### 59 WebView 交互

**不推荐**　预期收益 极低　·　实现风险 很高　·　[BrowserRuntime.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserRuntime.kt) · [BrowserSession.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserSession.kt) · [BrowserPageRequest.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserPageRequest.kt)

- **现状**　`BrowserRuntime` 管理视图挂载、页面是否可见、历史捕获和渲染状态。`BrowserSession` 负责顺序、复用和预加载。只有当前和相邻预览页挂载，远页暂停。
- **方案**　保持 WebView 与路由控制在 Kotlin。原生模块可以处理已经交付的本地字节，避免跨 JNI 持有 Activity、WebView 或操作视图树。
- **风险与边界**　保持预加载总上限 2，当前页占名额。主文档读完与首帧展示分开。仅接管应用主动打开、地址匹配的主文档 GET，不能吞掉页面脚本、表单或子资源行为。
- **验证**　逐项覆盖跳页、系统返回、横滑、离开前台、保存、刷新、路由覆盖、渲染进程退出和历史重看。确认无重复请求、错误重绘、悬挂任务或泄漏。

<a id="group-60"></a>

## 60–64　界面 · 图形与背景详解

[返回总表](#overview)

<a id="nr-60"></a>

### 60 图片 CPU 模糊处理

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt) · [BackgroundWidgets.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/BackgroundWidgets.kt)

- **现状**　`GalleryPhoto.previewKey` 的遮罩目标为 12 像素，绘制时应用 `blur(14.dp)`。背景还通过 `BackgroundArtwork` 使用 Compose 模糊。当前没有单独的全分辨率 CPU 像素模糊循环。
- **方案**　只有确认某设备确需软件路径且能保持既定效果时，才比较小图预处理或 NEON 内核。低版本新增视觉效果应单独决定。常规情况下先查取样层、合成与绘制次数。
- **风险与边界**　不得在锁定或敏感遮罩期间短暂闪出清晰图，不得混用两种缓存键或将受保护结果落盘。遮罩不能取代认证和系统内容保护。
- **验证**　核对锁定、解锁、授权过期、遮罩切换、应用内选册和不同系统版本。比较帧耗时、功耗与图片可辨识程度，视觉变化未经确认不合入。

<a id="nr-61"></a>

### 61 背景图片处理

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[BackgroundUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/BackgroundUtil.kt) · [Background.kt](app/src/main/kotlin/cn/starlight/meowra/ui/Background.kt) · [BackgroundWidgets.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/BackgroundWidgets.kt)

- **现状**　`importBackground` 保留原图并用 256 像素预览做可读性检查。`rememberBackgroundBitmap` 异步取图，`BackgroundCrop.draw` 根据裁切和视口绘制。
- **方案**　可复用 01 的普通静态 JPEG 解码或 06 的缩放，优先减少导入检查与首次展示之间的重复工作。原图继续支持重新裁剪，背景和遮罩保持在导航外统一绘制。
- **风险与边界**　不能替换为只存裁后位图。视口变化、透明度、昼夜主题和实际可见区域会影响构图与取色。图库的中心裁切不能直接套用到任意背景选区。
- **验证**　测试横竖屏、自由裁剪、重新裁剪、导入失败、应用重启、切换主题和系统壁纸。比较首次出现时间、峰值内存及可见区域与 62 取色的一致性。

<a id="nr-62"></a>

### 62 背景颜色量化

**★☆☆☆☆**　预期收益 很低　·　实现风险 较低　·　[BackgroundUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/BackgroundUtil.kt)

- **现状**　`backgroundColor` 从实际可见区域取长边 112 的样本，筛选 alpha 至少 128 的像素并转为不透明，`QuantizerCelebi` 量化到 32 色后由 Score 选一个颜色。
- **方案**　保留现有 Material 取色。若分析发现临时集合成本，先在 Kotlin 中单遍压紧像素数组，并保持顺序。原生颜色聚类只作为被暂缓的候选。
- **风险与边界**　样本最多约 1.25 万个像素，调用频率低。改变样本顺序、透明度阈值或聚类结果会使整套主题偏色。
- **验证**　比较全透明、单色、低对比、边界 alpha 与不同裁切比例的最终色值。颜色有差异或无可测耗时改善就维持原实现。

<a id="nr-63"></a>

### 63 液态玻璃效果

**★☆☆☆☆**　预期收益 较低　·　实现风险 高　·　[FloatingGlass.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/FloatingGlass.kt) · [MeowraBottomBar.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/MeowraBottomBar.kt)

- **现状**　`FloatingGlass.refract` 对应折射着色效果，`MeowraBottomBar` 根据主题、系统能力、悬浮、模糊和液态玻璃偏好选择绘制路径。
- **方案**　先用帧跟踪定位背景重复取样、过度绘制和图层合成。只调整已确认的重复工作。另建 OpenGL ES 或 Vulkan 渲染路径会扩大兼容负担，当前暂缓。
- **风险与边界**　保留 Android 13+ 的玻璃与模糊调用限制、低版本常规控件。OS4 悬浮导航关闭液态玻璃用 GlassNavigationBar，开启沿用 VerticalFloatingBar。不能更改原有偏好组合。
- **验证**　在 Material、OS3、OS4 和低版本设备比较开关组合、手势、遮罩、背景和滚动长帧。界面外观或输入区域变化时撤回方案。

<a id="nr-64"></a>

### 64 Compose 动画与绘制

**不推荐**　预期收益 极低　·　实现风险 高　·　[MeowraScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/MeowraScreen.kt) · [HomePostcardScene.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/HomePostcardScene.kt)

- **现状**　`HomePostcardScene` 根据页面可见状态和系统动画倍率决定动效，图库与浏览器也依赖 Compose 生命周期、状态和绘制层。
- **方案**　保留 Compose。分开测重组、测量、绘制、位图上传和渲染线程等待。只有确定独立的批量计算占用显著，才拆出该计算。不将页面或动画生命周期搬入 JNI。
- **风险与边界**　持有页面对象容易造成泄漏和跨线程访问。把简单的每帧参数更新变成两套渲染管线，可能增加同步成本。
- **验证**　验证主页不可见时停动画、系统关闭动画、主题切换、无障碍和旋转。图库应单独记录图片已就绪到首次绘制的时间，避免误判解码瓶颈。

<a id="group-65"></a>

## 65–68　系统 · 系统集成与保护详解

[返回总表](#overview)

<a id="nr-65"></a>

### 65 Root 系统壁纸读取

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[SystemUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/SystemUtil.kt) · [BackgroundUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/BackgroundUtil.kt)

- **现状**　`captureBackgroundWallpaper` 先尝试 WallpaperManager 的系统桌面壁纸。无法得到可读预览时，才检查当前用户的系统与 HyperOS 固定来源，取可用的新静态壁纸并用 256 像素预览验证。
- **方案**　保留 Android 系统入口。若 36 已成熟且确有必要，只评估一项单独授权、限定来源的只读操作。不要为了壁纸扩大图库文件接口的目录范围或开放自选高权限路径。
- **风险与边界**　维持功能的 Root 条件、当前用户隔离和桌面静态壁纸语义。读取失败、超时或取消时删除本次临时文件，不能替换原背景。
- **验证**　分别测系统入口成功与备用路径。验证多用户、权限拒绝、文件更新、动态壁纸、无有效源和超时。导入后仍须能重新裁剪。

<a id="nr-66"></a>

### 66 Root 状态检测

**★☆☆☆☆**　预期收益 很低　·　实现风险 较低　·　[SystemUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/SystemUtil.kt)

- **现状**　`hasRoot` 用 Mutex 合并检测并在进程内缓存结果，通过授权命令检查有效身份与退出码，等待上限 25 秒。
- **方案**　保留现有检测。只有必须执行实际特权操作时才确认对应操作的权限和结果，不能把普通 JNI 中读取到的应用 UID 当成已授权的辅助进程身份。
- **风险与边界**　存在相关工具、历史检测成功或加载共享库均不代表当前仍有权限。额外探测可能增加授权弹窗或启动等待。
- **验证**　检查无工具、用户拒绝、超时、多处同时触发和授权撤回。普通图库不应依赖 Root，失去权限不能导致隐蔽数据被清除。

<a id="nr-67"></a>

### 67 最近任务模糊设置

**★☆☆☆☆**　预期收益 很低　·　实现风险 高　·　[SystemUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/SystemUtil.kt) · [MeowraScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/MeowraScreen.kt)

- **现状**　`MiuiRecentsBlur` 在 MIUI 或 HyperOS 且有 Root 时按设置启用。串行维护当前用户的名单，记录是否由本应用临时添加，变更前后复核，异常退出后恢复。
- **方案**　保留现有平台适配。优先减少重复请求，沿用多窗口引用和旋转交接逻辑。系统设置涉及系统服务与用户选择，不能简单替换为直接读写普通文件。
- **风险与边界**　禁止清除用户预先配置的条目或覆盖其他应用的并发变更。进入后台保留需要的保护，离开保护范围时才恢复。模糊失败继续原有隐藏预览逻辑。
- **验证**　测试既有名单、初次添加、多窗口、旋转、切后台、进程终止后重启、Root 失效和外部变更。确认只移除本应用临时添加的包名。

<a id="nr-68"></a>

### 68 截图与录屏保护

**不推荐**　预期收益 极低　·　实现风险 高　·　[SystemUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/SystemUtil.kt) · [GallerySettings.kt](app/src/main/kotlin/cn/starlight/meowra/ui/GallerySettings.kt) · [MeowraScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/MeowraScreen.kt)

- **现状**　`GallerySettings.protects` 判断保护范围，`showAlbumAccess` 根据转场实际可见性通知 `WindowProtection.enter/leave`。默认只保护私密相册，开启禁止截图录屏，关闭禁止最近任务预览。
- **方案**　保留平台窗口 API。截图和录屏沿用 FLAG_SECURE。仅隐藏最近任务预览时，API 33+ 用系统预览开关，旧设备在暂停时临时保护。
- **风险与边界**　相册、单图、裁剪转场可能同时可见，最后一个受保护页面离开后才能恢复。敏感与私密按任一命中。67 的模糊偏好不应削弱原截图策略。
- **验证**　按保护范围与两个开关组合验证进入、转场、旋转、后台、返回、授权过期和旧系统恢复。任何短暂暴露或普通页面持续受限都应阻止发布。

<a id="group-69"></a>

## 69–71　Hook · 宿主适配详解

[返回总表](#overview)

<a id="nr-69"></a>

### 69 Pixiv 对象特征识别

**★☆☆☆☆**　预期收益 很低　·　实现风险 高　·　[PixivArtwork.kt](app/src/main/kotlin/cn/starlight/meowra/hook/pixiv/PixivArtwork.kt) · [PixivHook.kt](app/src/main/kotlin/cn/starlight/meowra/hook/pixiv/PixivHook.kt) · [PixivSaveActivity.kt](app/src/main/kotlin/cn/starlight/meowra/hook/pixiv/PixivSaveActivity.kt)

- **现状**　`pixivSaveIndex` 定位唯一保存项。`pixivArtwork` 根据回调对象引用、作品号、页码和图片地址识别长按对象。`PixivSaveActivity` 核对调用包、开关、PID、页码及原图 URL。
- **方案**　保留宿主内 Kotlin 逻辑。匹配不明确就维持原菜单。优先使用当前页合法原图，缺失时按 PID 与页码由 Meowra 查询。若后续保存走 46 等优化，限于 Meowra 进程。
- **风险与边界**　避免依赖混淆类名、字段名和固定菜单下标。JNI 反复访问 Java 对象可能增加开销和宿主崩溃风险。不能让宿主持有选册、授权或图库读写能力。
- **验证**　用 PixivArtworkTest 验证改名字段、多页、预览图、冲突事件和多语言菜单。检查关闭开关、无授权、来源不符时保留安全退出路径。

<a id="nr-70"></a>

### 70 夸克菜单识别

**★☆☆☆☆**　预期收益 很低　·　实现风险 高　·　[QuarkHook.kt](app/src/main/kotlin/cn/starlight/meowra/hook/quark/QuarkHook.kt) · [PixivLookup.kt](app/src/main/kotlin/cn/starlight/meowra/browser/PixivLookup.kt)

- **现状**　`QuarkHook.addParseAction` 从可见菜单匹配唯一完整作品 URL 和「复制链接」图文项，添加入口，点击时重新核对 PID 与开关。
- **方案**　保留 Kotlin 控件遍历和 `pixivArtworkPidFromUrl` 的全网址校验。仅向主界面传递 PID。若有性能问题，先缩小无关弹窗的匹配工作。
- **风险与边界**　不能用分享文本的模糊提取替代严格匹配，也不能改变原菜单点击回调。布局、语言变化或多个候选时应放弃插入。
- **验证**　用 PixivLinkTest 及宿主样例验证地区路径、无关站点、重定向、非作品路径、多个网址、开关变化和点击后返回目标。

<a id="nr-71"></a>

### 71 Xposed 拦截入口

**不推荐**　预期收益 极低　·　实现风险 很高　·　[MeowraHook.kt](app/src/main/kotlin/cn/starlight/meowra/hook/MeowraHook.kt) · [HookSettings.kt](app/src/main/kotlin/cn/starlight/meowra/hook/HookSettings.kt)

- **现状**　`MeowraHook.onPackageReady` 只在 Pixiv 和夸克各自主进程处理首次目标包。`onSharedPreferenceChanged` 按开关装载或撤销拦截。模块要求现代 Xposed API 101，依赖版本由版本目录管理。
- **方案**　保留现代 Xposed 入口与 `HookSettings`。仅同步开关和菜单文案。原生图片、存储与浏览器库应在 Meowra 确有需要时加载，不给目标宿主增加原生依赖。
- **风险与边界**　宿主 ABI、类加载器、框架版本与进程生命周期均可能不同。不能因缺少 JNI 库导致宿主启动失败或对作用域外进程生效。
- **验证**　检查默认关闭、未选作用域、仅选作用域、独立切换两项、重复启停、宿主子进程和原菜单行为。既有参考版本为 Pixiv 6.208.0（71335）和夸克 10.23.5.1210（1210），不代表新版本已验证。

<a id="group-72"></a>

## 72–73　配置 · 持久化与抽取详解

[返回总表](#overview)

<a id="nr-72"></a>

### 72 配置持久化

**★☆☆☆☆**　预期收益 很低　·　实现风险 较低　·　[ConfigurationUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ConfigurationUtil.kt) · [Configurations.kt](app/src/main/kotlin/cn/starlight/meowra/ui/Configurations.kt)

- **现状**　`readConfigurations` 与 `writeConfigurations` 把配置和启用 ID 序列化到 SharedPreferences 的 `image_configurations`。读取时兼容旧 `activeId`，校验 ID、地址、权重和返回类型。
- **方案**　保持 Kotlin 数据模型和现有持久化。若大量配置确实导致延迟，先测序列化、磁盘提交和状态更新，再评估减少重复写。不要因 21 试用原生 JSON 就迁移这类小数据。
- **风险与边界**　显式空启用列表表示全部停用，不能和旧字段缺失混淆。首个配置自动启用，后续新增保留原选择。保持数量、JSON 键和禁用缓存偏好。
- **验证**　用旧版配置、空列表、全部停用、重复 ID、非法 URL、权重和数量边界做读写往返。重启后顺序、启用项和测试行为保持一致。

<a id="nr-73"></a>

### 73 权重随机抽取

**不推荐**　预期收益 极低　·　实现风险 较低　·　[Configurations.kt](app/src/main/kotlin/cn/starlight/meowra/ui/Configurations.kt)

- **现状**　`ConfigurationState` 在配置状态变化时计算启用项与 Long 总权重。`pickEnabled` 对空列表或单项直接返回，其余从总权重范围取随机数后按顺序扣减。
- **方案**　保留现有 Kotlin 实现。只在配置数量与抽取频率均显著增加时，才有理由比较预计算累计权重表。当前不为一次抽取跨 JNI。
- **风险与边界**　改变整数边界、重复抽取或纳入停用项会改变概率或随机接口访问次数。每个权重范围 1–100，默认 100。
- **验证**　测试空列表、单项、停用、编辑权重和极端比例。用确定的边界抽样值核对区间归属。首次打开和每次刷新各抽一次，配置测试不随机抽取。

<a id="checks"></a>

## 回归检查与交付条件

### 现有测试可以复用的部分

以下是当前工作树里可用的测试入口。这里只核对了源码，未运行测试。接入新实现时，让旧路径与候选路径读取同一组输入，并分别断言输出和副作用，避免测试仍只调用旧实现。

| 范围 | 测试入口 | 已有用例涉及的行为 |
| :--- | :--- | :--- |
| 21–23 | [GalleryAlbumTest](app/src/test/kotlin/cn/starlight/meowra/ui/GalleryAlbumTest.kt) | 无自定义顺序时复用原列表，置顶和未列入顺序的照片保持稳定 |
| 25–29 | [GalleryFingerprintsTest](app/src/test/kotlin/cn/starlight/meowra/util/gallery/GalleryFingerprintsTest.kt) | 大小索引增量更新、同批去重、受保护文件明文比对、视频筛选、跨缓冲区与取消 |
| 26、30 | [GalleryZipTest](app/src/test/kotlin/cn/starlight/meowra/util/gallery/GalleryZipTest.kt) | 原字节和顺序、同名处理、图片视频混合导出、取消后停止读取 |
| 18–20、33、41 | [GalleryVideoFileTest](app/src/test/kotlin/cn/starlight/meowra/util/gallery/GalleryVideoFileTest.kt) | 随机读取、跨块与短末块、双缓冲复用、填充失败和关闭时清理。播放器与抽帧需真机另测 |
| 16、25、38 | [StorageUsageTest](app/src/test/kotlin/cn/starlight/meowra/util/StorageUsageTest.kt) | 统计口径、目录缺失、清理时保护近期传输和受管理目录、跳过指向缓存外的链接 |
| 50–52、59 | [BrowserHistoryTest](app/src/test/kotlin/cn/starlight/meowra/browser/BrowserHistoryTest.kt) | 保存模式、图片类型、重定向、按页截断、后台快照恢复、清理与顺序 |
| 53–59 | [BrowserNetworkTest](app/src/test/kotlin/cn/starlight/meowra/browser/BrowserNetworkTest.kt) | 预读和取消、解压后大小限制、缓存隔离、重定向、请求头和避免重复请求 |
| 54–56、72 | [ConfigurationUrlTest](app/src/test/kotlin/cn/starlight/meowra/util/ConfigurationUrlTest.kt) | 配置与 JSON 链接转义、缺省协议、非法地址和原图地址限制 |
| 55、56、70 | [PixivLinkTest](app/src/test/kotlin/cn/starlight/meowra/browser/PixivLinkTest.kt) | 作品路径、站点限制、作品号校验以及文本入口和网址入口的区别 |
| 69 | [PixivArtworkTest](app/src/test/kotlin/cn/starlight/meowra/hook/pixiv/PixivArtworkTest.kt) | 菜单顺序和资源变化、被按下的页、预览与原图、歧义拒绝 |

### 仍需补齐的验证

- **图库冷加载**　用同一批原图、相同视口和相同滚动轨迹跑[性能对照](#measurement)。逐张保留系统基准输出，覆盖八种 EXIF 方向、透明图、广色域、长图、极小图、渐进图、截断文件和异常尺寸。加入多个请求共用解码时只有其中一个取消、全部取消后立即重新请求的场景。
- **缓存与隐私**　在预取、压缩、写盘、分享和播放过程中切换保护标记、让授权过期或删除文件。检查界面、应用缓存、临时文件、分享 URI 和日志。核对普通、敏感、私密相册与隐蔽位置的组合，确保不能从旧任务取回失效内容。
- **存储与恢复**　只在隔离测试副本上模拟磁盘满、读取短缺、授权中断和进程退出。分别在写新文件后、提交索引后、清理来源前重启。核对明文内容、相册顺序、位置设置与日志恢复，确认重复恢复不会覆盖唯一可用副本。旧版数据须可继续读写。
- **归档与历史**　为 46–49 建立脱敏的真实 WebView 归档样本，包含不同换行、折行、多个候选资源、相对地址、内嵌图片和损坏内容。记录旧版选择的资源、原始字节和失败行为。另测历史容量恰好跨页的边界，重看与另存不得补发网络请求。
- **原生可靠性**　对实际引入的解码器、解析器和文件协议测试非法长度、截断、异常偏移、内存分配失败、并发关闭及反复取消。用可用的内存检查工具排查越界、释放后使用和泄漏。最低支持版本、主力真机、不同 ABI、低内存和 16 KiB 页设备分别记录结果。
- **界面和系统**　对涉及的页面比对手势、旋转、切后台、系统栏、夜间主题和不同 Android 版本的保护行为。涉及 Hook 时另测宿主版本、作用域、动态开关和未命中原菜单的情况。纯图库改造无需修改宿主加载逻辑。

### 何时采用，何时回退

1. 每轮只改变一个可解释的因素，先记录原实现。以用户可见的等待和空白比例为主，结合内存、长帧、功耗与包体判断。没有稳定收益时保留更简单的现有路径。
2. 画质、原文件、旧数据兼容、授权边界、异常恢复任一项不符合预期，暂停采用该方案。只在输入仍可信、调用可安全重试且没有副作用时回退旧路径。认证失败、主动取消和写入结果不确定分别按原有语义处理。
3. 第一轮保持原文件、索引和缓存格式可用，让旧版路径能直接接手。若未来确需改格式，先单独评审兼容读写、迁移中断及降级方案，不能附带在性能改造里发布。

<a id="record"></a>

## 后续记录

目前 01–73 都是候选评估，尚未因这份计划启用新的 C++ 业务路径。接续工作时先确认分支、工作树和目标编号，再看逐项说明里的函数名。若实现已变化，以最新源码和可复现数据修正结论，同时留下变更理由。

| 编号 | 基线与状态 | 下一步 | 决策依据 |
| :--- | :--- | :--- | :--- |
| 01、02、10 | `9f2a2b0` 加当时工作树，待测 | 分解普通相册冷滑动的排队、解码、压缩与绘制时间 | 优先看可见空白比例、等待 P95 与过期任务占用 |
| 03 | 同上，待测 | 单独测点击到首帧、清晰图和放大图 | 确认详情解码、相邻页预加载和位图复用各自开销 |
| 其他编号 | 已记录建议，未排期 | 按对应场景复现后决定是否试验 | 以每项的风险边界和验证结果为准 |

后续每次试验记录日期、编号、基线与候选提交、设备和系统、数据集、缓存状态、样本量、新旧指标、兼容性结果及最终决定。只写脱敏信息。沿用原编号，明确标记「待测」「试验中」「采用」「暂缓」或「撤回」，便于下一次直接从结论继续。

[返回总表](#overview) · [回到性能评估方法](#measurement) · [回到逐项说明](#details)
