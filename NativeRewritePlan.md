# Meowra 原生改造计划

优先缩短普通相册快速滚动时的缩略图等待，以及点开详情到清晰图出现的时间。保持画质、缓存容量和隐私规则不变。

[总表](#overview) · [工程与调用边界](#engineering) · [优先级](#roadmap) · [性能评估](#measurement) · [原生方案](#further) · [候选库](#libraries) · [逐项说明](#details) · [回归检查](#checks) · [后续记录](#record)

<a id="overview"></a>

## 85 项总表

点击编号查看详情。01–04、11、12、14、15、17、22、27、28、30、31、35、40–48 在 Debug 和 Release 中均启用。40–48 仅在隐蔽图库按需申请 Root。

- **实现层**　C++ 重写核心逻辑，C++ 调库复用现有算法，局部 C++ 只处理指定环节，Java/Kotlin 沿用应用层和系统能力。
- **推荐程度**　五星优先验证，四星结合主线，三星按瓶颈评估，一至二星暂缓。「不推荐」保留现状。
- **收益与风险**　按适用场景预估，相关项的收益不能相加。风险包括画质、安全、兼容性和维护成本。

### 01–21　图库 · 图片解码与编辑

| 编号 | 模块 | 改造项目 | 建议实现层 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 | 状态 | 备注 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [01](#nr-01) | 图库 | JPEG 缩略图解码 | **C++ 调库** | ★★★★★ | 高 | 中高 | 用 libjpeg-turbo 缩小解码常规 JPEG | 新图更快出现在网格 | <span style="color: lime">完美实现</span> |  |
| [02](#nr-02) | 图库 | 图片解码中途取消 | **局部 C++** | ★★★★★ | 高 | 中等 | Kotlin 跟踪请求，C++ 按批检查取消信号 | 快速滑动时腾出解码名额 | <span style="color: lime">完美实现</span> |  |
| [03](#nr-03) | 图库 | JPEG 扫描行直接生成最终缩略图 | **C++ 重写** | ★★★★★ | 高 | 中高 | 在 01 内按行缩放、精裁并写最终位图 | 省掉整张中间图及二次绘制 | <span style="color: lime">完美实现</span> |  |
| [04](#nr-04) | 图库 | 小型渐进 JPEG 可取消解码 | **C++ 调库** | ★★★☆☆ | 中高 | 很高 | 复用现有库，为多扫描单设内存预算 | 减少渐进图密集时的过期工作 | <span style="color: lime">完美实现</span> |  |
| [05](#nr-05) | 图库 | 图片详情解码 | Java/Kotlin | ★★★★☆ | 中高 | 中高 | 授权后与转场并行，按视口请求详情图 | 缩短点击到首张清晰图的时间 |  |  |
| [06](#nr-06) | 图库 | 详情翻页时中断过期的 JPEG 解码 | **局部 C++** | ★★★★☆ | 高 | 高 | Kotlin 管优先级，C++ 只解完整视口图并响应取消 | 减少旧页挤占两个详情名额的时间 |  |  |
| [07](#nr-07) | 图库 | 图片区域解码 | Java/Kotlin | ★★★★☆ | 高 | 中高 | 先用系统区域解码器取中心区域再精裁 | 减少长图丢弃区域的计算 |  |  |
| [08](#nr-08) | 图库 | 超大图片分块加载 | Java/Kotlin | ★★★★☆ | 高 | 高 | Kotlin 调度可见分块，系统解码局部区域 | 降低放大时的内存峰值 |  |  |
| [09](#nr-09) | 图库 | 图片缩放与重采样 | **C++ 调库** | ★★★★☆ | 中高 | 中等 | 在原生解码时用 SIMD 库合并缩放与裁切 | 减少中间位图与像素遍历 |  |  |
| [10](#nr-10) | 图库 | 图片解码缓冲区复用 | **C++ 重写** | ★★★★☆ | 中高 | 中高 | 在原生解码器内按任务复用行缓冲 | 减少分配和回收抖动 |  |  |
| [11](#nr-11) | 图库 | 图片尺寸与格式识别 | Java/Kotlin | ★★★★☆ | 中等 | 较低 | 复用解码头与文件句柄 | 减少重复打开和探测 | <span style="color: lime">完美实现</span> |  |
| [12](#nr-12) | 图库 | EXIF 信息提取 | Java/Kotlin | ★★★☆☆ | 中等 | 中等 | 有界读取 JPEG、PNG、WebP 方向 | 降低流式路径准备耗时 | <span style="color: lime">完美实现</span> |  |
| [13](#nr-13) | 图库 | 单段 EXIF 的快速判定 | **C++ 重写** | ★★★☆☆ | 中等 | 高 | 仅在可严格验证的布局中读取必要字段 | 减少元数据跨 JNI 复制和 Java 对象分配 |  |  |
| [14](#nr-14) | 图库 | JPEG 缩略图编码 | Java/Kotlin | ★★★☆☆ | 中等 | 中等 | 快滑按积压时长让行，单线程复用压缩缓冲 | 减少编码分配并控制排队 | <span style="color: lime">完美实现</span> |  |
| [15](#nr-15) | 图库 | PNG 编解码 | Java/Kotlin | ★★★☆☆ | 中等 | 中等 | 满足条件的完整选区直接写 PNG，保留系统编解码 | 省去同尺寸中间图和绘制 | <span style="color: lime">完美实现</span> |  |
| [16](#nr-16) | 图库 | 大型静态 PNG 按行生成缩略图 | **C++ 调库** | ★★★☆☆ | 中高 | 高 | 仅对非交错图对照逐行解码与缩放 | 限制工作区并增加取消机会 |  |  |
| [17](#nr-17) | 图库 | WebP 编解码 | Java/Kotlin | ★★☆☆☆ | 较低 | 中等 | 按目标尺寸取样，快滑时优先就近的小图 | 让小 WebP 更早出图 | <span style="color: lime">完美实现</span> |  |
| [18](#nr-18) | 图库 | AVIF、HEIF 解码 | Java/Kotlin | ★★☆☆☆ | 不确定 | 高 | 沿用系统解码，分设备统计支持与耗时 | 评估高分辨率图片解码 |  |  |
| [19](#nr-19) | 图库 | 图片旋转与镜像 | Java/Kotlin | ★★☆☆☆ | 较低 | 较低 | 在已有缩放或裁切中合并方向变换 | 减少中间像素复制 |  |  |
| [20](#nr-20) | 图库 | 手机竖拍 JPEG 的方向适配 | **局部 C++** | ★★★★☆ | 中高 | 中高 | Kotlin 计算方向，C++ 解码并按需转置 | 减少方向导致的双重探测，扩大可取消范围 |  |  |
| [21](#nr-21) | 图库 | 图片裁剪与导出 | Java/Kotlin | ★★★☆☆ | 中高 | 中等 | 区域解码后输出 PNG | 降低局部编辑内存峰值 |  |  |

### 22–26　图库 · 缩略图缓存与视频

| 编号 | 模块 | 改造项目 | 建议实现层 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 | 状态 | 备注 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [22](#nr-22) | 图库 | 缩略图磁盘缓存读写 | Java/Kotlin | ★★★☆☆ | 中等 | 中等 | 合并文件属性访问，按描述符读写并重验发布资格 | 减少命中时的查找与读写开销 | <span style="color: lime">完美实现</span> |  |
| [23](#nr-23) | 图库 | 缩略图内存缓存管理 | Java/Kotlin | ★★☆☆☆ | 较低 | 高 | 统一位图和临时区预算 | 降低内存峰值和重复解码 |  |  |
| [24](#nr-24) | 图库 | 视频缩略图抽帧 | Java/Kotlin | ★★★☆☆ | 中等 | 高 | 优先用系统缩放抽帧，分开测定位与解码 | 缩短混合网格视频出图时间 |  |  |
| [25](#nr-25) | 图库 | 视频元数据提取 | Java/Kotlin | ★★☆☆☆ | 较低 | 中等 | 优先复用已有时长 | 减少批量导入时的探测 | <span style="color: red">不考虑</span> | 仅补查缺失时长，收益小 |
| [26](#nr-26) | 图库 | 视频播放解码 | Java/Kotlin | ★☆☆☆☆ | 较低 | 很高 | 保留系统播放器 | 避免重复维护播放和音频逻辑 | <span style="color: red">不考虑</span> | 播放器重写难，维护成本高 |

### 27–39　图库 · 索引、批处理与导出

| 编号 | 模块 | 改造项目 | 建议实现层 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 | 状态 | 备注 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [27](#nr-27) | 图库 | 大型相册索引解析 | Java/Kotlin | ★★★★☆ | 中高 | 中等 | 流式解析并分两路校验文件 | 降低大图库初始化耗时 | <span style="color: lime">完美实现</span> |  |
| [28](#nr-28) | 图库 | 相册索引序列化 | Java/Kotlin | ★★★☆☆ | 中等 | 中等 | 流式写入并复用用于摘要的字节 | 减少全库对象树和字符串分配 | <span style="color: lime">完美实现</span> |  |
| [29](#nr-29) | 图库 | 小改动复用未变索引片段 | Java/Kotlin | ★★★★☆ | 高 | 中高 | 只重新编码变更块，仍完整原子提交 | 减少锁内重复构造 JSON 和字符串 |  |  |
| [30](#nr-30) | 图库 | 大型相册排序 | Java/Kotlin | ★★☆☆☆ | 较低 | 较低 | 复用未变顺序，按整数位置稳定排序 | 缩短重排时间，减少仅改元数据时的分配 | <span style="color: lime">完美实现</span> |  |
| [31](#nr-31) | 图库 | 文件名搜索与匹配 | Java/Kotlin | ★★☆☆☆ | 较低 | 较低 | 复用上次命中，按查询内容选择匹配方式 | 减少大量文件筛选等待 | <span style="color: lime">完美实现</span> |  |
| [32](#nr-32) | 图库 | 批量文件属性读取 | **局部 C++** | ★★★★☆ | 中高 | 中等 | Kotlin 复用已有属性，C++ 批量查询缺项 | 减少大型相册校验开销 |  |  |
| [33](#nr-33) | 存储 | 大目录容量汇总 | **C++ 重写** | ★★★☆☆ | 中高 | 中等 | 原生只读遍历，按目录返回总量和错误 | 减少海量路径、属性对象和逐项回调 |  |  |
| [34](#nr-34) | 图库 | 批量文件复制与移动 | **局部 C++** | ★★★★☆ | 中高 | 中高 | Kotlin 选择路径，C++ 只批量复制普通文件 | 提升大批导入和迁移吞吐 |  |  |
| [35](#nr-35) | 图库 | 批量文件查重 | Java/Kotlin | ★★★☆☆ | 中等 | 中等 | 两路查询普通文件大小，分批校验候选 | 减少候选文件处理时间 | <span style="color: lime">完美实现</span> |  |
| [36](#nr-36) | 图库 | 同大小大文件的保存前预筛 | **局部 C++** | ★★★☆☆ | 高 | 中高 | Kotlin 保留完整摘要，C++ 批量比对少量区间 | 同大小但内容不同的候选可少读大量字节 |  |  |
| [37](#nr-37) | 图库 | SHA-256 计算 | Java/Kotlin | ★★☆☆☆ | 较低 | 中等 | 保留系统摘要作为基线 | 识别大文件摘要计算成本 | <span style="color: red">不考虑</span> | 系统已有原生实现，收益小 |
| [38](#nr-38) | 图库 | 文件完整性校验 | Java/Kotlin | ★★★☆☆ | 中等 | 中等 | 复用同一次读写的数据流 | 减少可安全合并的读取 |  |  |
| [39](#nr-39) | 图库 | ZIP 打包导出 | Java/Kotlin | ★★☆☆☆ | 较低 | 中等 | 沿用流式 ZIP，先测小文件条目开销 | 降低大量小条目的开销 | <span style="color: red">不考虑</span> | 已关闭二次压缩，提速空间小 |

### 40–48　隐蔽图库 · 文件访问与迁移

| 编号 | 模块 | 改造项目 | 建议实现层 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 | 状态 | 备注 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [40](#nr-40) | 隐蔽图库 | Linux 原生文件读取 | **C++ 重写** | ★★★★★ | 很高 | 高 | 在已授权的受限进程中直接打开和读取 | 减少隐蔽单图命令启动 | <span style="color: lime">完美实现</span> |  |
| [41](#nr-41) | 隐蔽图库 | Linux 原生文件写入 | **C++ 重写** | ★★★★★ | 高 | 很高 | 直接写入并同步临时文件 | 降低隐蔽文件写入开销 | <span style="color: lime">完美实现</span> |  |
| [42](#nr-42) | 隐蔽图库 | 视频随机位置读取 | **C++ 重写** | ★★★★★ | 很高 | 高 | 复用描述符，按偏移调用 pread | 省去每次未命中调用 dd | <span style="color: lime">完美实现</span> |  |
| [43](#nr-43) | 隐蔽图库 | 批量文件读取 | **C++ 重写** | ★★★★★ | 很高 | 高 | 在一次会话中顺序处理 | 减少查重与导出的外部命令 | <span style="color: lime">完美实现</span> |  |
| [44](#nr-44) | 隐蔽图库 | 文件属性与权限检查 | **C++ 重写** | ★★★★★ | 高 | 高 | 基于已打开对象核验属性 | 减少反复查询与路径歧义 | <span style="color: lime">完美实现</span> |  |
| [45](#nr-45) | 隐蔽图库 | Root 进程通信 | **局部 C++** | ★★★★★ | 高 | 很高 | Kotlin 管理会话，C++ 受限进程处理请求 | 复用会话并明确错误状态 | <span style="color: lime">完美实现</span> |  |
| [46](#nr-46) | 隐蔽图库 | 图库迁移 | **局部 C++** | ★★★★☆ | 高 | 很高 | C++ 批量传输，Kotlin 管理日志与提交 | 减少迁入迁出等待 | <span style="color: lime">完美实现</span> |  |
| [47](#nr-47) | 隐蔽图库 | 跨私密边界批量转换会话 | **局部 C++** | ★★★★☆ | 高 | 很高 | C++ 批量读写，Kotlin 负责转换、日志与提交 | 减少逐文件启动授权进程的次数 | <span style="color: lime">完美实现</span> |  |
| [48](#nr-48) | 隐蔽图库 | 原子写入与文件管理 | **C++ 重写** | ★★★★☆ | 中高 | 很高 | 同步后发布，区分新建与替换 | 减少中间操作和半成品 | <span style="color: lime">完美实现</span> |  |

### 49–55　私密图库 · 加密、授权与分享

| 编号 | 模块 | 改造项目 | 建议实现层 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 | 状态 | 备注 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [49](#nr-49) | 私密图库 | 分块加解密数据处理 | Java/Kotlin | ★★★★☆ | 中高 | 高 | 复用缓冲并保留现有密码实现 | 减少私密文件读写分配 |  |  |
| [50](#nr-50) | 私密图库 | 敏感数据内存管理 | Java/Kotlin | ★★★★☆ | 中高 | 高 | 缩短明文寿命并清理临时区 | 减少敏感副本与滞留 |  |  |
| [51](#nr-51) | 私密图库 | 视频分块随机读取 | Java/Kotlin | ★★★★☆ | 中高 | 高 | 仅复用认证成功的块，隐蔽文件读取见 42 | 降低跳转和反复读取延迟 |  |  |
| [52](#nr-52) | 私密图库 | 流式解密与分享 | Java/Kotlin | ★★★☆☆ | 中等 | 高 | 沿用只读流与可定位代理 | 减少明文副本与复制 |  |  |
| [53](#nr-53) | 私密图库 | AES 加密算法替换 | Java/Kotlin | ★☆☆☆☆ | 较低 | 很高 | 保留 AES-GCM 与系统实现 | 避免引入第二套密码栈 | <span style="color: red">不考虑</span> | 密码库维护和旧文件兼容成本高 |
| [54](#nr-54) | 私密图库 | Keystore 密钥管理 | Java/Kotlin | 不推荐 | 极低 | 很高 | 保留 Android Keystore | 保持包装密钥的系统保护 | <span style="color: red">不考虑</span> | 自行保管密钥风险高 |
| [55](#nr-55) | 私密图库 | 系统身份认证 | Java/Kotlin | 不推荐 | 极低 | 很高 | 保留 AndroidX 认证和授权会话 | 保持系统认证与超时行为 | <span style="color: red">不考虑</span> | 无法缩短用户认证等待时间 |

### 56–64　浏览器 · 图片提取与历史

| 编号 | 模块 | 改造项目 | 建议实现层 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 | 状态 | 备注 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [56](#nr-56) | 浏览器 | Base64 SIMD 编解码 | **C++ 调库** | ★★★★★ | 高 | 较低 | 用 simdutf 批量解码 Base64 | 减少按行分配与解码调用 |  |  |
| [57](#nr-57) | 浏览器 | MHTML 归档图片提取 | **C++ 重写** | ★★★★★ | 高 | 中等 | 只扫描本地归档，保留 WebView 选图流程 | 降低网页保存的 CPU 和内存开销 |  |  |
| [58](#nr-58) | 浏览器 | Quoted-printable 解码 | **C++ 重写** | ★★★★☆ | 中高 | 较低 | 按块处理转义与换行 | 减少逐字符处理成本 | <span style="color: red">不考虑</span> | 常规图片很少用这种编码 |
| [59](#nr-59) | 浏览器 | Data URI 图片解析 | **局部 C++** | ★★★★☆ | 中高 | 较低 | Kotlin 解析头部，C++ 分块解码大图正文 | 降低大内嵌图峰值内存 |  |  |
| [60](#nr-60) | 浏览器 | 缓存临时图交给内部相册 | Java/Kotlin | ★★★★☆ | 高 | 高 | 在同一文件系统内安全移交本次保存的文件 | 避免完整复制大图 |  |  |
| [61](#nr-61) | 浏览器 | 历史图片压缩 | Java/Kotlin | ★★☆☆☆ | 较低 | 中等 | 沿用 GZIP，先测录制对响应读取的影响 | 减少录制对响应读取的阻塞 |  |  |
| [62](#nr-62) | 浏览器 | 网页内嵌图直接写入历史归档 | **局部 C++** | ★★★★☆ | 高 | 中高 | C++ 分块提取，Kotlin 向现有 GZIP 流写入 | 省去整张临时图的一次写入与读回 |  |  |
| [63](#nr-63) | 浏览器 | 历史图片解压 | Java/Kotlin | ★★★☆☆ | 中等 | 较低 | 流式解压与读取复用 | 缩短离线回看和另存时间 |  |  |
| [64](#nr-64) | 浏览器 | 历史记录封面生成 | Java/Kotlin | ★★★☆☆ | 中等 | 中等 | 减少重复解压，复用已有解码与编码流程 | 减少封面生成开销 |  |  |

### 65–71　浏览器 · 网络与解析

| 编号 | 模块 | 改造项目 | 建议实现层 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 | 状态 | 备注 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [65](#nr-65) | 浏览器 | 网络响应缓冲与预读 | Java/Kotlin | ★★☆☆☆ | 较低 | 较高 | 保留有界预读，测复制次数 | 改善大图响应输送 |  |  |
| [66](#nr-66) | 浏览器 | JSON 接口解析 | Java/Kotlin | ★★☆☆☆ | 较低 | 中等 | 保留流式提取和提前返回 | 维持首条有效链接尽早可用 | <span style="color: red">不考虑</span> | 已能提前返回，提速空间小 |
| [67](#nr-67) | 浏览器 | Pixiv 作品信息解析 | Java/Kotlin | ★★☆☆☆ | 较低 | 中等 | 按字段流式读取并校验 | 减少多图列表解析等待 | <span style="color: red">不考虑</span> | 已按需解析，换库收益小 |
| [68](#nr-68) | 浏览器 | URL 解析与匹配 | Java/Kotlin | ★☆☆☆☆ | 很低 | 中等 | 复用现有规范化与校验 | 避免反复解析同一地址 | <span style="color: red">不考虑</span> | 两套网址校验规则容易不一致 |
| [69](#nr-69) | 浏览器 | HTTP 网络客户端 | Java/Kotlin | ★☆☆☆☆ | 较低 | 很高 | 保留 OkHttp，共用连接池 | 维持连接复用和请求语义 | <span style="color: red">不考虑</span> | 重定向和缓存策略迁移成本高 |
| [70](#nr-70) | 浏览器 | DNS 解析 | Java/Kotlin | ★☆☆☆☆ | 很低 | 高 | 保留 AndroidDns 与预解析 | 减少重复域名查询 | <span style="color: red">不考虑</span> | 重复维护解析与缓存，收益小 |
| [71](#nr-71) | 浏览器 | WebView 交互 | Java/Kotlin | 不推荐 | 极低 | 很高 | 保留 WebView 与页面生命周期 | 避免额外跨语言通信 | <span style="color: red">不考虑</span> | 仍依赖 WebView，回调更复杂 |

### 72–76　界面 · 图形与背景

| 编号 | 模块 | 改造项目 | 建议实现层 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 | 状态 | 备注 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [72](#nr-72) | 界面 | 图片 CPU 模糊处理 | Java/Kotlin | ★★★☆☆ | 中等 | 中等 | 保留小图遮罩，先测 Compose 取样与合成 | 评估旧设备遮罩成本 | <span style="color: red">不考虑</span> | 遮罩图很小，额外处理收益低 |
| [73](#nr-73) | 界面 | 背景图片处理 | Java/Kotlin | ★★★☆☆ | 中等 | 中等 | 复用已有解码，减少导入与展示的重复处理 | 缩短大背景导入时间 |  |  |
| [74](#nr-74) | 界面 | 背景颜色量化 | Java/Kotlin | ★☆☆☆☆ | 很低 | 较低 | 保留小样本量化 | 减少少量集合分配 | <span style="color: red">不考虑</span> | 取色样本小，调用少 |
| [75](#nr-75) | 界面 | 液态玻璃效果 | Java/Kotlin | ★☆☆☆☆ | 较低 | 高 | 优先调节现有绘制与取样 | 减少重复绘制 | <span style="color: red">不考虑</span> | 另建渲染路径，适配成本高 |
| [76](#nr-76) | 界面 | Compose 动画与绘制 | Java/Kotlin | 不推荐 | 极低 | 高 | 保留 Compose 的布局和绘制 | 避免重复维护渲染框架 | <span style="color: red">不考虑</span> | 逐帧跨语言同步增加开销 |

### 77–80　系统 · 系统集成与保护

| 编号 | 模块 | 改造项目 | 建议实现层 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 | 状态 | 备注 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [77](#nr-77) | 系统 | Root 系统壁纸读取 | Java/Kotlin | ★★★☆☆ | 中等 | 中等 | 优先走系统接口，备用读取限定当前用户静态壁纸 | 减少备用读取路径的命令开销 | <span style="color: red">不考虑</span> | 使用少，扩展特权范围风险高 |
| [78](#nr-78) | 系统 | Root 状态检测 | Java/Kotlin | ★☆☆☆☆ | 很低 | 较低 | 保留授权检查和结果复用 | 避免重复探测 | <span style="color: red">不考虑</span> | 已复用结果，仍需核验授权 |
| [79](#nr-79) | 系统 | 最近任务模糊设置 | Java/Kotlin | ★☆☆☆☆ | 很低 | 高 | 保留串行名单管理 | 减少重复读写系统设置 | <span style="color: red">不考虑</span> | 名单恢复逻辑复杂，重写收益小 |
| [80](#nr-80) | 系统 | 截图与录屏保护 | Java/Kotlin | 不推荐 | 极低 | 高 | 保留系统窗口 API | 保持系统级隐私保护 | <span style="color: red">不考虑</span> | 依赖系统窗口接口，重写收益小 |

### 81–83　Hook · 宿主适配

| 编号 | 模块 | 改造项目 | 建议实现层 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 | 状态 | 备注 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [81](#nr-81) | Hook | Pixiv 对象特征识别 | Java/Kotlin | ★☆☆☆☆ | 很低 | 高 | 保留宿主侧 Kotlin 匹配 | 避免 JNI 对象遍历开销 | <span style="color: red">不考虑</span> | 频繁通过 JNI 读取字段，开销大 |
| [82](#nr-82) | Hook | 夸克菜单识别 | Java/Kotlin | ★☆☆☆☆ | 很低 | 高 | 保留菜单与作品网址校验 | 减少误匹配和宿主风险 | <span style="color: red">不考虑</span> | 控件匹配简单，重写收益小 |
| [83](#nr-83) | Hook | Xposed 拦截入口 | Java/Kotlin | 不推荐 | 极低 | 很高 | 保留现代 Xposed API | 维持作用域与动态撤销 | <span style="color: red">不考虑</span> | 宿主加载原生库有兼容风险 |

### 84–85　配置 · 持久化与抽取

| 编号 | 模块 | 改造项目 | 建议实现层 | 推荐程度 | 预期收益 | 实现风险 | 实现方式 | 收益说明 | 状态 | 备注 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| [84](#nr-84) | 配置 | 配置持久化 | Java/Kotlin | ★☆☆☆☆ | 很低 | 较低 | 保留现有偏好与 JSON 格式 | 避免小数据跨语言转换 |  |  |
| [85](#nr-85) | 配置 | 权重随机抽取 | Java/Kotlin | 不推荐 | 极低 | 较低 | 保留 Kotlin 的累计权重抽取 | 保持低开销与原有概率 | <span style="color: red">不考虑</span> | 单次抽取计算量小 |

<a id="engineering"></a>

## 工程与调用边界

### 现有工程

- [app/build.gradle.kts](app/build.gradle.kts) 已通过 `externalNativeBuild` 接入 [native/CMakeLists.txt](native/CMakeLists.txt) 并启用 Prefab。`app/` 是唯一的 Android 模块。
- [版本目录](gradle/libs.versions.toml) 锁定 AGP 9.5.3、Kotlin 2.5.0、NDK 28.2.13676358、CMake 3.22.1。工程使用 JDK 21、C++23、最低 API 26、目标 API 37、编译平台 37.2。后续版本以构建脚本为准。
- [Meowra.cpp](native/src/Meowra.cpp) 在 `JNI_OnLoad` 调用各模块的注册入口。`Bridge/` 只保留 [NativeBridge](native/src/Bridge/NativeBridge.cpp)，统一查找类、执行绑定回调和注册原生方法。具体 JNI 签名和调用转接归各自的 `Feature/` 模块，`Util/` 放通用工具。
- [MeowraApplication](app/src/main/kotlin/cn/starlight/meowra/MeowraApplication.kt) 在 `attachBaseContext` 中加载一次 `libmeowra.so`，在分享 Provider 创建前完成注册。库加载或 JNI 注册失败时保留原始异常，终止应用启动。
- [ImageCodec.cpp](native/src/Feature/ImageCodec/ImageCodec.cpp) 绑定图库的 JNI 成员、转换参数并管理位图锁，[JpegThumbnail.cpp](native/src/Feature/ImageCodec/JpegThumbnail.cpp) 负责 JPEG 解码。[JpegThumbnail.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/JpegThumbnail.kt) 持有文件描述符和位图，负责尺寸、裁切与取消信号。单张图片不支持时仍交回系统解码。
- [RootAccess](native/src/Feature/RootAccess/) 独立编译为 PIE 可执行文件，随 APK 以 `libmeowra_root.so` 安装。应用只记录系统原生库目录，由 [RootAccess.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootAccess.kt) 按任务启动并校验协议。
- 新源码在 `native/CMakeLists.txt` 中按用途显式登记到 `meowra` 或 `RootAccess`。Prefab 依赖通过 Gradle 声明，再由 CMake 的 `find_package`、`target_link_libraries` 引用。
- [VS 预设](native/CMakePresets.json) 用于 ARM64 Debug 编辑。`apk` 和「全部生成」会触发 Gradle，构建说明见 [README](README.md)。
- 发布前对照原 APK 的 `arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64`，检查原生依赖、64 位设备的 16 KiB 页兼容、Release 混淆后的 JNI 入口和包体增量。32 位目标须验证超过 2 GiB 的文件偏移。[Android ABI](https://developer.android.com/ndk/guides/abis)、[页大小兼容](https://developer.android.com/guide/practices/page-sizes)、[Bionic 大文件说明](https://android.googlesource.com/platform/bionic/+/main/docs/32-bit-abi.md)

### 三条调用路径

| 场景 | 当前方式 | 候选边界 |
| :--- | :--- | :--- |
| 普通相册 | 内部和共享存储都由应用直接打开文件，不经 Shell。符合 01 的缩略图先走原生 JPEG，其余走 Android 框架 | 仅扩展确有收益的图像处理任务，保留应用权限与系统回退，不需要 Root |
| 隐蔽图库 | 经 `su` 授权的独立 `RootAccess` 进程使用 Linux 文件 API，按请求传输数据 | 仅在发出请求前因辅助程序不可用或协议版本不兼容回退旧授权流程。鉴权、加解密、解码和界面留在应用 |
| 浏览器保存 | WebView 选图并生成归档，Kotlin 提取已加载资源 | 在应用进程批量处理归档字节。WebView 生命周期、网络策略、目标选择和保存流程留在 Kotlin |

**私密**决定认证与加密，**敏感**决定遮罩，**隐蔽**指定存储位置，三者可叠加。JNI 仍受应用 UID 和沙箱约束，不会取得 Root。[Android 应用沙箱](https://source.android.com/docs/security/app-sandbox) · [android.system.Os](https://developer.android.com/reference/android/system/Os)

### 原生接口的共同约束

1. Kotlin 管理权限、任务优先级、取消、缓存键、索引提交和 UI。C++ 只接收已验证的输入，按任务或大块传输。避免每个扫描行、字符串或文件属性都来回 JNI。明确描述符由谁关闭、缓冲何时失效、位图何时发布。[JNI 指南](https://developer.android.com/ndk/guides/jni-tips)
2. 普通解码可区分成功、不支持、已取消和失败。不支持的格式交还系统。用户取消后立即结束，不能再次启动解码。认证失败、路径校验失败或数据不完整时拒绝发布。写入状态不确定先查日志，不能自动再写一次。进程内原生崩溃无法靠 Kotlin 异常捕获恢复。
3. 对外部图片、归档和索引都检查尺寸、长度、乘法溢出、行跨度、偏移、内存预算和截断。资源在成功、取消和失败路径都要释放。日志只记任务类别、大小分档、时间和错误类别，不记私密内容、密钥、Cookie 或完整 URL。优先采用维护中的库，保留更新渠道和许可证。[Android 原生代码安全说明](https://developer.android.com/privacy-and-security/risks/use-of-native-code)
4. 原图、普通保存、查重与迁移按字节验证。展示位图按尺寸、裁切、方向、透明度、色彩和最终画质验证。编辑副本、历史封面和压缩缓存分别按各自格式与语义验证。不能用牺牲清晰度、改变文件格式或扩大缓存制造性能提升。
5. `ImageCodec` 负责图片处理，浏览器归档提取见 56–59。`RootAccess` 独立打包，任务结束时释放会话。两个 Hook 宿主不加载这些原生模块。

<a id="roadmap"></a>

## 优先级与停止条件

| 场景 | 先验证 | 何时暂缓 C++ 改造 |
| :--- | :--- | :--- |
| 普通相册冷加载 | 分开测 [01 解码](#nr-01)、[02 取消](#nr-02) 和 [14 后台编码](#nr-14)。分开统计 [03 扫描行直写](#nr-03) 与 [04 渐进解码](#nr-04) | 主要耗时在排队、存储等待，或多数图片已能直接返回位图 |
| 详情首图和快速翻页 | 分开测 [05 提前发起](#nr-05) 和 [06 中断旧页解码](#nr-06)。仅在放大受限时评估 [08 分块](#nr-08) | 等待主要来自列表构造或布局，旧任务很少占用队列 |
| 网页保存和历史 | 先试 [57 归档扫描](#nr-57)，再试 [56 Base64 批量解码](#nr-56)。内嵌图历史另看 [62](#nr-62) | 主要耗时在 WebView 生成归档，或 Kotlin 分块已解决等待 |
| 大相册读写 | 首次读取看 [32 批量核验](#nr-32)，重复提交看 [29 按块复用](#nr-29) | 主要耗时在同步落盘、文件系统等待或界面更新 |
| 隐蔽图库 | [44 校验](#nr-44)、[45 会话](#nr-45) → 40、42、43 读取 → 41、48 写入 → 46、47 迁移和转换 | 无法保持权限边界或故障恢复语义。普通图库不涉及此路径 |
| 私密图库 | 49–52 先对照分配、数据复制和分享流程，保留系统密码实现 | 没有可复现的耗时或内存问题 |

手机竖拍看 [20](#nr-20)，复杂元数据看 [13](#nr-13)，渐进 JPEG 和大 PNG 分别看 [04](#nr-04)、[16](#nr-16)。统计时区分未尝试原生、系统接手成功、主动取消和解码失败。

<a id="measurement"></a>

## 性能评估方法

### 先测普通相册首次加载

2027-01-01 的真机基线使用共享相册的 600 张图片，记录两档滚动速度、缓存冷热、画质、内存和稳定性。该轮数据采集于调整可见项调度和释放 Canvas 引用之前。01–04 的后续验收使用同机更新后的 605 张样本，见[验收记录](#thumb-review)。测试包独立安装，不清理正式应用数据。

- **固定输入**　建立独立测试相册，包含普通 JPEG、渐进 JPEG、透明 PNG、WebP、手机竖拍、超长插画、广色域图和少量视频。分别测试应用内部与共享存储。记录分辨率、文件大小和格式分布。约束设备温度、刷新率、屏幕方向、主题、构建类型和滚动轨迹，交替测新旧版本。
- **区分冷热**　分开记录首次解码、只有磁盘缩略图、内存压缩数据、完整位图命中。用未访问的测试文件或隔离测试目录和新进程做冷测，注明系统页缓存未必冷。设置里的清缓存同时涉及浏览器，`GalleryThumbnailCache.clear` 不清进程内所有位图缓存。不要通过清除应用数据测试，私密图库密钥可能丢失。
- **统一时间点**　从网格项首次进入视口计时，区分排队、文件校验和打开、读取与解码、位图就绪、首次实际绘制、完全显现。已经预读完的项等待计零。记录整个可见期都未出图的比例，不能只统计最终解码成功的图片。当前异步到图还有 150 ms 淡入，不能把整段动画归为解码耗时。
- **滑动轨迹**　冷开首屏、匀速向下、连续快速甩动、突然反向、停稳再回滑。按每帧可见空白项数、可见项总数统计空白比例，同时记可见等待 P50/P95、每秒可用图数、过期任务占用时间、长帧和帧耗时。区分真正空白与已有小预览但还未清晰。
- **详情轨迹**　点开、连续翻页、旋转、双击或捏合、立即返回。分别记点击到首帧、清晰图、放大图的耗时。私密相册另记认证完成后的耗时。记录总 CPU 时间、Java 与原生峰值内存、GC、读写量、重复解码数和取消延迟。
- **对照组**　A 沿用 `11cbca0` 的请求处理。B 采用当前 Kotlin 调度和系统解码。C 预留给系统区域解码。D 初版启用 01、02。复测 01–04 时另设 P 组，保留优化前的完整实现。固定缓存、尺寸、质量、动画和并发，记录各组样本数和波动。
- **判断**　以多轮端到端表现为准，同时核对画质、内存和兼容性。收益相近时选择维护成本低的方案。[Android 基准测试](https://developer.android.com/topic/performance/benchmarking/benchmarking-overview)

### 当前流水线中应保持的行为

- 照片四列，边长按窗口宽度的四分之一向上取整至 10 像素一档，范围 192–384。封面按卡片比例，目标高按 64 像素分档，范围 384–1024。首屏、滚动预取与实际显示共用尺寸。`previewScale` 不放大源图，并限制极长图的缩放后长边。遮罩预览使用独立的 12 像素目标。
- `GalleryDecodeQueue` 有五个队列。普通预览 4、受保护预览 2、视频预览 2、详情 2，各为可见项或当前页保留 1 个名额。压缩预览恢复 2。它们可能同时运行。已开始的同步解码可能继续占用名额，取消排队请求与停止正在运行的解码要分开统计。
- `GalleryPhotoPrefetch` 上报网格可见范围和滚动方向，`prefetchGalleryPhotos` 按方向预取并取消远处请求。预计半秒内滑过一屏时，前方最多预取约四分之一屏。常规照片网格停稳 200 ms 后才额外预热更远的压缩预览。隐蔽相册不走同一套滚动方向预取。预热和普通缩略图共用低优先级编码线程，压缩和写盘不占解码名额。
- `GalleryBitmapCache.load` 合并同键请求。`GalleryPhoto` 有小图时可能等停稳后再取清晰图。普通预览快滑时只在最近入屏附近比较预计耗时，最多让行一次，保留区内的格子仍可等待已有解码，最后一个订阅者退出时才取消。详情走独立缓存和队列，不能直接拿方形裁切结果当完整大图。进入私密相册的预读在授权后启动，锁定封面仍按独立遮罩规则显示。

<a id="further"></a>

## 何时采用 C++

ART 可以通过 JIT 或 AOT 编译热点代码。编译后仍需关注字符串分配、跨层复制与重复读取。[ART 编译机制](https://source.android.com/docs/core/runtime/jit-compiler) · [Baseline Profiles](https://developer.android.com/topic/performance/baselineprofiles/overview)

1. 分开测首次执行和热身后执行，使用等价的未访问图片。用混合调用栈区分应用逻辑、平台解码、JNI、分配与文件等待。[Simpleperf 官方指南](https://android.googlesource.com/platform/system/extras/+/master/simpleperf/doc/android_application_profiling.md) · [Android 编译模式](https://developer.android.com/codelabs/android-baseline-profiles-improve)
2. 依次比较原实现、优化后的 Kotlin、相同算法的 C++、SIMD 或第三方库。重点看能整批处理的字节、像素和同类文件。
3. 串行环节若占总耗时的 20%，该环节提速一倍只节省总时间的 10%，还需扣除 JNI 和复制开销。并发网格另看空白比例和取消延迟。

### 重点方案的成本分析

**01、03、09　缩放档位与内存流量**　当前 [Jpeg.cmake](native/cmake/Jpeg.cmake) 链接 `jpeg-static` 并关闭 TurboJPEG 包装接口。锁定版提供的缩小 IDCT 中，1/4 与 1/2 有 SIMD 加速。[libjpeg-turbo 3.2.2 说明](https://github.com/libjpeg-turbo/libjpeg-turbo/blob/3.2.2/README.md)

例如 1200×900 → 270×270，现有最小覆盖档为 3/8，产生 450×338。改为 4/8 则为 600×450，多出约 78% 的中间像素。03 已保留原档位。后续若比较切档，只对落到 3/8 的样本比较 4/8。切档可由 Kotlin 完成，单独核对画质和收益。

**02、14　取消与压缩**　[ImageCodec.cpp](native/src/Feature/ImageCodec/ImageCodec.cpp) 的 `IsCancelled` 读取 Kotlin 的取消标记。若 6 MiB 输入每次读满 32 KiB、输出高 750 行，约有 192 次填充和 94 批行检查，另有固定检查。只有采样显示字段访问显著，才评估任务独占的原生取消状态。不得降低取消频率或引入悬空句柄。`packPreview` 的 `Bitmap.compress` 在 AOSP 已转入原生实现，先测积压、`toByteArray` 复制和压缩争用。[AOSP Bitmap 源码](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/graphics/java/android/graphics/Bitmap.java)

**27、32　分开测属性校验和 JSON 解析**　[GalleryStore.readImage](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt) 对每个普通媒体检查文件名、无跟随属性和规范路径。5 万条正常记录就有约 5 万次属性读取和 5 万次规范路径求值，实际系统调用次数另外测。候选 C++ 路径按批接收相对文件名，复用可信父目录，逐项返回类型、长度与错误类别。只有能等价处理目录替换、链接、缺失文件、读取异常与 `validateFiles` 分支时才替换。

**56、57、59　减少逐行分配**　[BrowserImageArchive.kt](app/src/main/kotlin/cn/starlight/meowra/browser/image/BrowserImageArchive.kt) 对经过的各段按行读，选中段逐行解码并写出。按 10 MiB 原图、每行 76 个 Base64 字符和 CRLF 举例，正文约 183,961 行，换成 64 KiB 块约 219 块。这是处理单元数量，不等于系统调用数或加速倍数。优先用无新依赖的 C++ 字节扫描，跨块识别 CR/LF 和完整边界。[58](#nr-58) 的 quoted-printable 正文仍交给 Kotlin 解码。连续合规行可批量解码，逐行填充、空白、错误和候选覆盖顺序必须与原实现一致。未经校验不能把损坏的次优候选悄悄跳过。

[BrowserImage.kt](app/src/main/kotlin/cn/starlight/meowra/browser/image/BrowserImage.kt) 的网页脚本还可能把同一个 `data:` 地址作为三个字段发回，Kotlin 解析后才去重。精确相同且只需第一个字段时，先在页面侧避免重复传送，保留原有网址候选和页面有效性判断。C++ 只能优化收到数据后的解码，无法追回这段传输成本。

<a id="libraries"></a>

### 候选库与取舍

下表仅 libjpeg-turbo 已接入。其他库按对应场景评估。

| 库或实现 | 对应编号 | 值得试的能力 | 接入前先排除的问题 |
| :--- | :--- | :--- | :--- |
| [libjpeg-turbo 3.2.2](https://github.com/libjpeg-turbo/libjpeg-turbo/blob/3.2.2/doc/libjpeg.txt) | 03、04、06、20 | 沿用现有库的扫描行、局部解码和进度接口 | 跨行滤波、边缘差异、提前退出漏掉尾部错误和渐进图系数峰值 |
| [simdutf](https://github.com/simdutf/simdutf) | 56、59、62 | 首选新增库候选。`base64_to_binary_safe` 支持有界输出，适合复用固定缓冲 | 明确已消费输入与实际写出长度。库的容错、空白和填充语义需对齐原两条路径 |
| [Google Highway](https://github.com/google/highway) 与 [FindIf](https://github.com/google/highway/blob/master/hwy/contrib/algo/find-inl.h) | 03、57 | 为自写的多字符扫描或行滤波提供跨架构 SIMD | 先对照普通循环和 `memchr`。若瓶颈已在 I/O 或现有库，额外分派与包体不划算 |
| [libyuv](https://chromium.googlesource.com/libyuv/libyuv/+/refs/heads/main/include/libyuv/scale_argb.h) | 03、09、20 | 用 `ARGBScale`、`ARGBScaleClip` 作已有整块像素的性能对照 | 接口需要匹配的源和目标布局。若为了调用它又生成整张中间图，便抵消 03 的主要目的 |
| [libspng](https://libspng.org/docs/decode/) 与 [Wuffs](https://github.com/google/wuffs) | 15、16 | 前者支持逐行读取，后者可接入已生成的 C 解码库，适合作独立对照 | 内存限制、交错图、色彩和透明度都须独立确认。库的安全特性不能覆盖 JNI 与调用方 |
| [libwebp](https://github.com/webmproject/libwebp/blob/main/src/webp/decode.h) | 17 | 静态 WebP 可在解码配置中先裁切再缩放 | 裁切起点会对齐偶数，须补边并精裁。动态和特殊色彩不切换。占比低时暂缓 |
| [simdjson](https://github.com/simdjson/simdjson/blob/master/doc/basics.md) 与 [yyjson](https://github.com/ibireme/yyjson/blob/master/src/yyjson.h) | 27–29 | 前者对照按需字段提取，后者可在独占可写输入上原地解析 | 检查输入尾部空间、所有权、旧 JSON 容错和 JVM 模型构建。不能修改需用于索引校验的原字节 |
| [libdeflate](https://github.com/ebiggers/libdeflate) | 61–63 | 保留为有界整块压缩的参考 | 上游不提供流式接口，当前历史依赖边读边写、取消和压缩后容量，暂不引入 |

引入依赖前检查版本、许可、安全维护、ABI 和启动开销。`libmeowra.so` 为启动必需项，功能绑定放在对应的 `Feature/`。

<a id="details"></a>

## 逐项说明

<a id="group-01"></a>

## 01–21　图库 · 图片解码与编辑详解

[返回总表](#overview)

<a id="nr-01"></a>

### 01 JPEG 缩略图解码

**★★★★★**　预期收益 高　·　实现风险 中高　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt)

- **现状**　`decodeImageBitmap` 在 API 28+ 对普通本地图片走软件 `ImageDecoder`，已有目标缩放和裁切。API 26–27、加密或隐蔽文件走流式 `BitmapFactory`。系统 JPEG 路径已有原生实现。[Skia 源码](https://skia.googlesource.com/skia/+/main/src/codec/SkJpegCodec.cpp)
- **实现细节**　普通相册的 JPEG 缩略图仅在索引允许落盘、目标尺寸明确且缓存未命中时进入原生解码。复用 Kotlin 的 `previewScale` 和 `centerCrop`，选择能覆盖目标的最小八分档缩放比例。libjpeg-turbo 输出不透明 RGBA。缩小解码尺寸恰好匹配时直写，其余按 03 逐行缩放。顺序 JPEG 在扫描行之间按需补齐缓冲区末尾的剩余输入，单次仍最多读取 32 KiB。
- **限制与回退**　文件与原图上限分别为 64 MiB 和 64 × 1024² 像素，文件头预算 256 KiB，原采样尺寸和目标位图各保留 8 MiB 上限。超出限制、方向不明、需要旋转，以及超出 04 范围的渐进式、CMYK、含 ICC、广色域或带增益图等不支持的 JPEG，均回退到系统解码。
- **风险与边界**　换库本身未必提速。尺寸、步幅和总内存检查必须早于分配。JPEG 库的错误返回和资源释放不能导致整个进程退出。
- **验证**　单独记录启动时加载原生库的耗时，再用同一相册比冷首屏、快速滚动 P95 和空白比例。覆盖小图、奇数边、长图、八种方向、损坏输入及窗口旋转。核对裁切边缘与色彩，记录走系统的比例。

<a id="nr-02"></a>

### 02 图片解码中途取消

**★★★★★**　预期收益 高　·　实现风险 中等　·　[GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt) · [GalleryScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryScreen.kt)

- **实现细节**　`GalleryDecodeQueue.Request` 让同键订阅者共用一次缓存读取及原图解码。仅预热了压缩字节时，后续可见项会继续恢复位图。快滑时在最新可见请求附近的八项内优先预计较快的图片，发生让行后下次先取最新可见项。只使用读索引或导入时已有的文件大小提示，主线程不查文件。取消单个预取不影响仍在等待的可见项。最后一个订阅者离开时先移除旧请求，再取消共享任务，等解码退出后归还名额。
- **取消检查**　JNI 阻塞期间，取消回调写入请求自己的 `volatile` 标记。原生 JPEG 解码在读取每个输入块（最多 32 KiB）和处理每批输出行（最多 8 行）前检查取消信号，渐进式额外检查输入进度。取消后释放位图锁和临时位图，不发布半成品，也不启动系统重解。
- **限制**　取消无法强制打断正在进行的单次文件读取或系统解码。系统路径仍在调用前后检查取消。改造前的排队行为以 `11cbca0` 为基线。
- **风险与边界**　取消预取时可能仍有可见项在等。信号必须能在阻塞调用期间发出，不能只靠返回后的检查。旧任务结束不得移除同键新请求，队列名额只归还一次。渐进解码的可中断点可能较少。[协程取消语义](https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/ensure-active.html)
- **验证**　快速甩动、急停反向、预取转可见、旋转、离开相册和同图重入。测取消到归还名额的时间、过期任务消耗的 CPU 时间和新可见项的等待时间。不得因取消出现失败占位、缓存半图或转入系统重解。

<a id="nr-03"></a>

### 03 JPEG 扫描行直接生成最终缩略图

**★★★★★**　预期收益 高　·　实现风险 中高　·　[JpegThumbnail.cpp](native/src/Feature/ImageCodec/JpegThumbnail.cpp) · [ImageCodec.cpp](native/src/Feature/ImageCodec/ImageCodec.cpp) · [JpegThumbnail.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/JpegThumbnail.kt) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **实现细节**　保留 01 的八分档缩放比例、Kotlin 计算的缩放尺寸和居中裁切。JNI 只锁定最终位图。尺寸相同时直接输出，不缩放时按行复制裁切区。其余情况用两行 RGBA 和一张横坐标表，按全图像素中心做四位小数的双线性插值。支持 NEON 时成对处理，末列和其他架构使用标量实现。
- **裁切与完整性**　横向两边各能省去至少 32 像素时，给滤波和色度插值各侧保留 16 像素，再按 `jpeg_crop_scanline` 实际返回的 iMCU 左边界修正坐标。竖向仍读完所有扫描行并检查 EOI。读取失败、解码警告和取消均不能发布位图。
- **内存边界**　8000×6000 → 270×270 时，旧版需要 3,000,000 字节的采样图和 291,600 字节目标图。新版保留目标图，额外行缓存按全宽计算为 8,000 字节，横坐标表 1,080 字节。此例未计库内工作区、对齐和输入缓冲，不能直接换算为进程峰值。保留原有文件、图幅和采样上限。
- **验证**　横裁用缩放后的坐标，按实际返回的 iMCU 对齐区间补齐色度和滤波边缘。跳行可能丢掉末段检查，若不能等价发现截断或警告，仍读完并丢弃未显示行。按输入块和行批检查取消，完整解码成功才发布。分别对照当前原生和系统输出的边缘、奇数尺寸、4:2:0、4:2:2、灰度、极细线、P95、空白占比与四路峰值。[锁定版局部解码说明](https://github.com/libjpeg-turbo/libjpeg-turbo/blob/3.2.2/doc/libjpeg.txt)

<a id="nr-04"></a>

### 04 小型渐进 JPEG 可取消解码

**★★★☆☆**　预期收益 中高　·　实现风险 很高　·　[JpegThumbnail.cpp](native/src/Feature/ImageCodec/JpegThumbnail.cpp) · [GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt)

- **准入**　只接管文件不超过 8 MiB、宽高各不超过 4096、像素不超过 4 × 1024²、各分量横纵采样因子不超过 2 的渐进式 JPEG。沿用 01 的色彩、方向和输出限制。输入进度和读块时检查取消，最多 16 次扫描，检查 EOI 和各分量的系数精度，全部完成后一次性出图。多扫描顺序 JPEG 仍交给系统。
- **预算**　读头后，按各源分量补齐至 MCU 的系数块数量和行指针，再加 2 MiB 工作区，原子预约单任务最多 16 MiB、进程内渐进任务合计最多 32 MiB。另用链接器包装 `jpeg_get_small` 与 `jpeg_get_large`，按实际累计申请量执行上限，读头和顺序任务上限为 4 MiB。预算未接入时拒绝渐进任务。销毁解码器后归还预约。以上只约束 libjpeg 的分配，不包含位图、线程栈和系统解码。
- **风险与边界**　多扫描需全图系数。按常见彩色采样约 3 字节每源像素、无色度降采样约 6 字节估计，1200 万像素单图仅系数约 34–69 MiB，另计对齐和输出。缩小输出无法消除这笔分配。不能只删除现有拒绝条件，预算不足的输入在尝试前走系统。[内存与进度说明](https://github.com/libjpeg-turbo/libjpeg-turbo/blob/3.2.2/doc/libjpeg.txt)
- **验证**　分扫描数、采样、图幅和机型统计真实占比、取消耗时、并发峰值和画质。覆盖异常多扫描、缺失尾部、读失败、取消与低内存。若无法在分配前可靠限制总量，或只对少量样本有利，继续系统解码。

<a id="nr-05"></a>

### 05 图片详情解码

**★★★★☆**　预期收益 中高　·　实现风险 中高　·　[MeowraScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/MeowraScreen.kt) · [GalleryImageScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryImageScreen.kt) · [GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt) · [GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　`MeowraScreen` 完成授权后压入详情路由。`ZoomableGalleryImage` 得到实际布局约束后才调用 `rememberGalleryBitmap`。详情按视口解码，当前页优先，前后各预加载两页。
- **方案**　第一步只改启动时机。授权成功后，若能确定扣除系统栏与工具栏的最终视口，就与转场并行请求同一个详情键。视口不确定时只准备可复用信息。之后再对照 01 的原生路径，保留适宽计算。
- **风险与边界**　错估视口会重复解码。详情用完整构图，网格正方形不能充当详情尺寸依据。保留放大目标长边 `max(3072, 视口宽, 视口高)` 和已达到原尺寸时的复用规则。授权撤销或快速返回后不得发布旧图。
- **验证**　分别测点击至首帧、清晰帧和单张解码次数。验证横竖屏、超长图、同一张连续打开、随机浏览、查重组、视频邻页、编辑副本跳转和快速退出。若提前启动已解决等待，无需替换详情解码器。

<a id="nr-06"></a>

### 06 详情翻页时中断过期的 JPEG 解码

**★★★★☆**　预期收益 高　·　实现风险 高　·　[GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt) · [GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt) · [GalleryImageScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryImageScreen.kt) · [GalleryAlbum.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryAlbum.kt)

- **现状**　05 解决点击后何时发起请求。详情键带 `height`，当前不进入 01。详情队列只有两个名额，前后页请求即使失去订阅者，也可能在系统解码返回前继续占用名额。另有 `browseOrder`、`browseImages` 和 `indexOfFirst` 在发起解码前处理顺序。
- **方案**　先在 Kotlin 区分当前页与邻页，测申请名额前的列表耗时、旧页实际退出时间。只有等待确实被旧 JPEG 解码占用，才为常规非敏感 JPEG 新增独立的全构图输出，复用 02 的订阅和取消机制。先试邻页，再评估当前页。方形缩略图不能充当详情。
- **风险与边界**　维持独立队列、前后各两页、适宽、方向和原尺寸复用。详情内存预算要按视口与并发另算，不能直接扩大 01 的 8 MiB 限制。首轮不改放大、广色域、HDR、受保护文件和视频。无消费者才取消，主动取消不能触发系统重解。
- **验证**　测单击、连续跨多页、左右反向、旋转、立即返回、重入、随机和查重浏览。分别比较点击到入队、排队、首帧、清晰帧，统计旧页浪费的 CPU 时间和当前页被阻塞的毫秒数。若只是构造顺序慢，优先复用普通相册已有顺序并保留会话快照。

<a id="nr-07"></a>

### 07 图片区域解码

**★★★★☆**　预期收益 高　·　实现风险 中高　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt)

- **现状**　`previewScale` 决定缩放上限，`centerCrop` 选居中的矩形。`ImageDecoder.setCrop` 裁的是缩放后的输出，不能据此推断源图只解码了中心部分。[Android 裁切说明](https://developer.android.com/reference/android/graphics/ImageDecoder#setCrop(android.graphics.Rect))
- **方案**　把最终区域按原有取整和 EXIF 方向反算回源图。先测 [BitmapRegionDecoder](https://developer.android.com/reference/android/graphics/BitmapRegionDecoder)，再对照 libjpeg-turbo 的行跳过和横向裁剪。按解码对齐要求扩边，最后精裁，复用 09 的缩放。
- **风险与边界**　JPEG 跳行仍可能要扫描前面的压缩数据。横裁边界、色度插值、旋转后宽高交换及极长图的分辨率上限都会影响输出。接近整图时省下的计算可能小于额外探测成本。[局部解码说明](https://github.com/libjpeg-turbo/libjpeg-turbo/blob/main/doc/libjpeg.txt)
- **验证**　对照接近方形、极宽、极高、旋转长图和相册封面，核对中心点、边缘、尺寸和实际读取字节。仅在受益的图形类别启用，其他仍按旧算法。

<a id="nr-08"></a>

### 08 超大图片分块加载

**★★★★☆**　预期收益 高　·　实现风险 高　·　[GalleryImageScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryImageScreen.kt) · [GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt) · [GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt)

- **现状**　详情放大当前用更大整张位图，长边目标见 05。超大图和频繁翻页可能使多个大位图同时驻留。
- **方案**　保持原有整图作为底图，仅在放大后按可见源区域解码局部块，保留少量相邻块。平移、缩放、换页时丢弃无关请求。先用系统区域解码验证，只有调度或解码已证实受限才写原生实现。
- **风险与边界**　拼缝、比例跳变、重复读取和块长期滞留都可能抵消收益。保持原来的最大缩放、目标画质和手势，不借此新增超分辨率模式。私密流不能为了随机访问落地明文。
- **验证**　以超长插画和大尺寸照片测连续放大平移的帧耗时、峰值内存与重复读取量。反复缩回、旋转、退出后检查图块释放。普通网格慢不单独触发此项。

<a id="nr-09"></a>

### 09 图片缩放与重采样

**★★★★☆**　预期收益 中高　·　实现风险 中等　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt)

- **现状**　普通本地文件已在 `ImageDecoder` 设置目标尺寸。流式路径按 `inSampleSize` 采样后用 `Matrix` 合并部分变换。视频帧和 96 像素预览也会缩放。
- **方案**　只优化仍有大中间位图或重复缩放的路径。将裁切、方向、缩放尽量合为一次输出，复用成熟库的向量化内核。保留标量或系统实现覆盖不支持的设备。
- **风险与边界**　按真实行跨度访问，保留预乘透明度与颜色空间。缩放滤波不能悄悄改为更粗糙的最近邻。小图的转换与 JNI 成本可能更高。
- **验证**　比较透明边缘、细线、渐变、棋盘、奇数宽度及缩小后只剩一行的情况。统计峰值临时字节与单张 CPU 时间，同时对比网格清晰度。

<a id="nr-10"></a>

### 10 图片解码缓冲区复用

**★★★★☆**　预期收益 中高　·　实现风险 中高　·　[GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　`GalleryBitmapCache` 已有结果缓存与同键合并，但未直接控制系统解码器内部工作区。此项仅针对新增原生路径或可明确归属的临时分配。
- **方案**　让每个并发任务独占有限的行缓冲和解码上下文，按容量复用并在归还时重置。大图异常扩容后及时释放。统计所有队列合计的峰值，不额外建立一套长期原图缓存。
- **风险与边界**　仍由 Compose 显示的 Bitmap 不得归还工作池。取消、异常、内存紧张时释放锁、引用和超额内存。保护内容的临时区与普通任务隔离并在复用前清理，见 50。
- **验证**　交替解码大图、小图、损坏图，重复取消和并发翻页。观察原生分配、Java 分配、GC、常驻内存及退出后是否回落，排查错图或旧像素。

<a id="nr-11"></a>

### 11 图片尺寸与格式识别

**★★★★☆**　预期收益 中等　·　实现风险 较低　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt) · [BrowserHistoryRecording.kt](app/src/main/kotlin/cn/starlight/meowra/browser/history/BrowserHistoryRecording.kt)

- **现状**　编辑所需的内存预算直接应用于 `ImageDecoder` 回调或流式尺寸探测。图库、内容 URI 和历史 GZIP 流共用 256 KiB 回读窗口，超过窗口才重开。历史记录的固定签名只读前 12 字节，SVG 保留原有 512 字节探测。
- **方案**　优先复用同一次打开时得到的尺寸、类型和方向，记录重开次数。只在重复解析可测时引入有界头部探测。流不可回退时保留已读前缀交给真正解码器，维持历史和普通图各自的判定规则。
- **风险与边界**　文件名、声明 MIME 或头部签名都不足以确认整图有效。限制元数据长度与像素乘积，未知格式、超长头和信息矛盾交回原路径。
- **验证**　区分普通文件、加密流、隐蔽流和历史 GZIP。比较每张打开次数及首个像素等待，覆盖扩展名错误、伪装为图片的错误页、缺失尺寸和巨大元数据。

<a id="nr-12"></a>

### 12 EXIF 信息提取

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　[ImageExif.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageExif.kt) 在 JPEG、PNG 和 WebP 的元数据范围内读取 TIFF 主目录方向，PNG 还校验 CRC。原生 JPEG 复用同一逻辑，另核对 EXIF 色彩空间和 XMP。普通 `ImageDecoder` 自行转正。
- **取舍依据**　不按未经验证的组件数分配内存。流式解码找不到有效方向时保留原像素方向。原生缩略图收到无法确认的 EXIF 时交给系统解码器。PNG、WebP 的 EXIF 段最多保留前 256 KiB，其余格式仍按原路径处理。
- **风险与边界**　重复旋转、镜像顺序、大小端、缺失方向或异常字段会导致错误构图。不要保留定位等与预览无关的元数据。
- **验证**　用四角标号且宽高不等的样图覆盖方向 1–8、无 EXIF、损坏 EXIF、大头部。封面、缩略图、详情和编辑结果朝向必须一致。

<a id="nr-13"></a>

### 13 单段 EXIF 的快速判定

**★★★☆☆**　预期收益 中等　·　实现风险 高　·　[JpegThumbnail.cpp](native/src/Feature/ImageCodec/JpegThumbnail.cpp) · [ImageCodec.cpp](native/src/Feature/ImageCodec/ImageCodec.cpp) · [JpegThumbnail.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/JpegThumbnail.kt)

- **现状**　12 主要处理普通流式探测。这里是 01 新增的往返。`jpeg_save_markers` 已保存 APP1，`BitmapTarget::Prepare` 又创建 Java 字节数组并复制，Kotlin 再用 `ExifInterface` 检查方向、色彩空间和 XMP。无 APP1 时没有这笔开销。
- **方案**　先统计 APP1 长度分布、回调时间和分配。保留 AndroidX 为参照。若占比显著，C++ 直接读取已有只读字节区间，第一步只提前排除能确定不支持的简单情况，无法判定就原样交还当前逻辑。只有充分差分验证后才考虑直接接受严格限定的简单布局。
- **风险与边界**　不写通用 EXIF 解析器。字节序、偏移、类型、数量、重复字段、多级目录、截断及溢出都要有界。不能通过缺省值绕过 AndroidX 对方向和色彩的判定，不能漏掉 XMP。新增外部数据解析面的维护风险很高。
- **验证**　对正常、缺字段、冲突字段和损坏样本逐项比较准入、方向、输出和回退。用内存检查与畸形输入测试覆盖读边界。若大部分输入没有 APP1，或仅优化回调对整条链路无可见影响，保留现状。

<a id="nr-14"></a>

### 14 JPEG 缩略图编码

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt) · [GalleryThumbnailCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryThumbnailCache.kt)

- **实现**　后台单线程先留 96 像素预览，再用系统 JPEG 质量 95 压缩不透明位图，透明位图仍用 PNG。队列最多保留 64 个弱引用，满时淘汰最早一项。停稳预热在释放解码名额后直接使用同一编码线程。
- **调度**　快滑时尝试将 JPEG 编码的启动间隔拉到 10 ms。已排队 100 ms 后不再主动等待，避免回滑时重新解码。这个值限制主动让行时间，实际排队仍受其他任务影响。只有允许落盘的普通预览复用输出缓冲，取出独立字节后再挂起写盘，大于 256 KiB 的结果不保留工作缓冲。
- **风险与边界**　不能阻塞显示队列、无限堆积位图或挤掉所有后续缓存。相同质量数字不保证不同编码器结果相同。透明图不能强制转 JPEG，受保护预览不能写入磁盘。
- **验证**　比较冷滚动、随即回滑和停稳后的恢复速度。记录编码排队、压缩后大小、磁盘写量、内存峰值及回读画质，避免把成本简单推到下一次浏览。

<a id="nr-15"></a>

### 15 PNG 编解码

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt)

- **实现**　透明预览、自定义封面、编辑副本都保留系统 PNG 编码。文件输出合并小块写入，刷新缓冲后由原流程同步、原子替换。私密写入沿用已有加密流。
- **省去的工作**　仅在未旋转、完整选区、预乘透明通道、ARGB_8888、标准 sRGB、无增益图时直接编码解码结果，免建同尺寸绘制副本。其他情况仍用原画布。快滑时，已知大小不超过 512 KiB 的普通 PNG 在就近八项内提高优先级。解码尺寸、方向和裁切沿用系统路径。
- **风险与边界**　透明度预乘、调色板、隔行 PNG、色彩配置及动画的首帧选择都需兼容。压缩参数可能改变输出字节进而影响编辑副本查重。
- **验证**　用半透明边、调色板、16 位图和异常输入比较回读像素、耗时、大小及重复保存行为。跨版本字节要求不能满足时保留系统编码。

<a id="nr-16"></a>

### 16 大型静态 PNG 按行生成缩略图

**★★★☆☆**　预期收益 中高　·　实现风险 高　·　[GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　15 讨论通用 PNG 编解码。这里限定缓存未命中的普通静态 PNG，目标是支持中途取消并减少中间像素。系统路径也可能高效采样，不能拿假想的完整原图分配量当现有开销。
- **方案**　先看系统 PNG 的累计 CPU 时间与过期工作。对非交错、8 位、可确认色彩与透明度规则的子集，试 libspng 逐行读入，批量检查取消，复用 03 的几何和有界工作区。只做显示，不改 PNG 编辑导出。Wuffs 可单独对照解码成本，不能默认有同样的逐行输出方式。
- **风险与边界**　解压与行滤波仍要处理前序数据。限制像素、行宽、元数据块数与总分配，按相同色彩和预乘透明度规则缩放。交错、动画、特殊配置、16 位或无法判定的输入交回系统。末行、校验和尾部处理符合要求后才发布。
- **验证**　按背景透明度、尺寸和压缩率分组，检查半透明边缘、细线、渐变、校验失败、截断、快速反向与峰值内存。比较系统、仅 Kotlin 调度、逐行原生三组，若只省去少量内存却拖慢冷滑动就不启用。[libspng 逐行解码](https://libspng.org/docs/decode/)

<a id="nr-17"></a>

### 17 WebP 编解码

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt)

- **实现**　保留系统按目标尺寸解码及首帧、色彩管理和透明度处理。裁切刚好覆盖全图时跳过空操作。在打开文件、读完头、流式读取方向后检查共享任务是否仍有效。系统像素解码一旦开始仍由平台决定何时返回。
- **调度**　按现成的文件大小提示，将普通 WebP 分为不超过 128 KiB、至 512 KiB、超过 512 KiB 三档。只影响快滑时最近八个候选，发生让行后下次先处理最新可见项。停稳后恢复原顺序。没有增加 libwebp 依赖，各 ABI 均沿用平台编解码器。
- **风险与边界**　透明通道、无损模式、动画首帧和色彩管理容易出现差异。额外解码库带来包体与持续更新成本。
- **验证**　按有损、无损、透明和动态分组，比较首图、最终画质、CPU 和每 ABI 包体。无稳定端到端收益则不打包。

<a id="nr-18"></a>

### 18 AVIF、HEIF 解码

**★★☆☆☆**　预期收益 不确定　·　实现风险 高　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　AVIF、HEIF 的实际解码能力依赖 Android 版本和设备。历史记录能识别某个文件头，并不说明当前设备能完整解码该格式。
- **方案**　先按设备统计支持与解码时间。只有在既有可显示内容确实慢时才对照 libavif 或 libheif 及其所需后端。扩展原本不支持的格式要单独决定。
- **风险与边界**　多图容器、旋转、HDR、色彩转换、解码后端、许可与包体都影响选择，软件实现也可能慢于设备现有路径。
- **验证**　按设备测试普通、宽色域与高位深样图，比较颜色、首帧、耗时、发热和内存。支持范围或显示行为变化时不要默认切换。

<a id="nr-19"></a>

### 19 图片旋转与镜像

**★★☆☆☆**　预期收益 较低　·　实现风险 较低　·　[ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt) · [Background.kt](app/src/main/kotlin/cn/starlight/meowra/ui/Background.kt)

- **现状**　流式路径已经用 `Matrix` 合并 EXIF 与缩放，裁剪编辑另有用户指定的四分之一圈旋转。
- **方案**　只在 01、07 或 21 的同一次输出中顺带处理旋转与镜像。先还原照片方向，再应用用户旋转。已经转正的输入不再重复处理。
- **风险与边界**　转置和横向镜像先后顺序会改变输出，90°、270° 时要交换宽高和裁切坐标。
- **验证**　核对不对称标尺图的四角，覆盖八种 EXIF 和四个编辑角度。若额外变换导致再分配整图，优先保留原矩阵实现。

<a id="nr-20"></a>

### 20 手机竖拍 JPEG 的方向适配

**★★★★☆**　预期收益 中高　·　实现风险 中高　·　[JpegThumbnail.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/JpegThumbnail.kt) · [JpegThumbnail.cpp](native/src/Feature/ImageCodec/JpegThumbnail.cpp) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　01 的 `prepare` 遇到非正常方向便交还系统，可能已经打开文件、读取头部和解析 EXIF。19 讨论通用矩阵合并，这里只评估被方向条件单独排除的普通 JPEG。先数此类样本，不要把所有系统回退都算进来。
- **方案**　先保留 AndroidX 判定，对 2–8 中能确认语义的输入复用 01，交换轴时先按最终方向计算尺寸。用原有 Canvas 在同一次绘制中完成方向与裁切作对照。仅当 03 已达标且变换仍贵时，试 C++ 分小块转置和镜像，避免逐列跨步写。
- **风险与边界**　只在其他准入条件全部满足时尝试。缺失或异常方向、多个元数据段、XMP、非预期色彩和不支持的编码仍走原路径。不改变原图、分享和编辑方向，不允许系统和原生各转一次。若只用 Canvas 已能解决，停在这一步。
- **验证**　用四角标记、文字和不对称边框覆盖八种方向，分别核对方格、竖封面及奇数尺寸。测因方向回退的占比、重复读头时间、取消延迟和最终画质。只在对应拍摄样本的可见等待下降时扩展。

<a id="nr-21"></a>

### 21 图片裁剪与导出

**★★★☆☆**　预期收益 中高　·　实现风险 中等　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt) · [Background.kt](app/src/main/kotlin/cn/starlight/meowra/ui/Background.kt) · [BackgroundCropScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/BackgroundCropScreen.kt)

- **现状**　`addEditedImage` 根据可用内存与源尺寸设像素预算，解码后由 `BackgroundCrop.drawArea` 绘制，另存 PNG。自定义封面独立保存。
- **方案**　将可见裁切框按缩放、平移、方向和旋转反算到源图，仅解码含滤波边界的区域，输出尺寸沿用原像素预算。先只在普通可定位文件试验。
- **风险与边界**　选区外扩、越界和一像素偏移会造成导出与预览不符。保留查重确认、敏感标记以及临时文件保护，不能覆盖原件或允许视频进入图片编辑。
- **验证**　核对自由比例、固定比例、贴边、旋转、重复保存、取消、空间不足和私密相册。解码新 PNG 比较选区与尺寸，确认索引仅新增目标副本。

<a id="group-22"></a>

## 22–26　图库 · 缩略图缓存与视频详解

[返回总表](#overview)

<a id="nr-22"></a>

### 22 缩略图磁盘缓存读写

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryThumbnailCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryThumbnailCache.kt) · [GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt) · [StorageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/StorageUtil.kt)

- **实现**　沿用 `gallery-thumbnails-v1` 的文件名和容量。总计 128 MiB，单条限 1 MiB，按 4 KiB 计占用。启动按访问时间恢复，查询不刷新顺序，成功读取后同文件最多每 6 小时更新时间。Android 8.1 起用一次 `Os.lstat` 取得类型、大小及毫秒时间，Android 8.0 使用不跟随链接的文件属性查询。
- **发布与回收**　按位置、文件名和尺寸查找。打开缓存文件时禁止跟随符号链接，检查描述符所指文件及长度，循环处理短读写并关闭描述符。临时文件独占创建，发布前重验索引、大小、修改时间及清理状态。清缓存、迁移及撤销资格会让已发出的旧写入目标失效。旧读失败后的清理只删除对应索引条目。
- **风险与边界**　只允许应用内部或共享存储的常规非敏感预览落盘。封面也受相册及来源限制。临时文件发布前重查资格和源文件属性。新实现要与 `clear`、缓存统计和删除受保护条目的逻辑共用状态。
- **验证**　测冷索引恢复、首次写盘、回滑命中。并发切换敏感或私密、修改原件、清缓存、删除相册和迁移位置，检查没有过期图复现，也没有改变淘汰顺序。

<a id="nr-23"></a>

### 23 缩略图内存缓存管理

**★★☆☆☆**　预期收益 较低　·　实现风险 高　·　[GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt)

- **现状**　`gallerySmallPreviews`、`galleryPackedPreviews`、`galleryPreviewCache`、`galleryViewerCache` 分别保存小图、压缩字节、网格位图和详情位图。上限随运行时内存变化，封顶分别为 6、24、32、40 MiB。
- **方案**　保留 Kotlin 的键、合并和淘汰策略。把 10 的原生工作区、在途解码和页面仍持有的图一起纳入测量。只在原生分配确有问题时考虑受限池，避免同时存相同像素两份。
- **风险与边界**　LRU 淘汰不代表渲染完成。不得释放仍在显示或合成的像素。遮罩、清晰图和私密数据要分开管理。把数组移到原生堆也占进程内存。
- **验证**　低内存设备连续进退、快速回滑、切换相册、旋转及前后台切换，检查总内存、重复解码、错图和失效引用。只看 Java 堆下降不能判定有效。

<a id="nr-24"></a>

### 24 视频缩略图抽帧

**★★★☆☆**　预期收益 中等　·　实现风险 高　·　[GalleryBitmap.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmap.kt) · [GalleryVideoFile.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryVideoFile.kt) · [GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt)

- **现状**　`videoMetadata` 使用 `MediaMetadataRetriever`。API 27+ 按目标和旋转信息请求缩放帧，API 26 使用普通抽帧。封面与详情时间点不同，之后按目标比例处理。
- **方案**　先区分打开媒体、定位同步帧、解码和裁切。确有瓶颈再小范围对照 NDK MediaExtractor 与 MediaCodec 组合。仅对可安全定位的普通视频试验，沿用独立视频队列。
- **风险与边界**　频繁创建解码器可能抢占正在播放的视频资源。保留旋转、宽高、取帧时刻、异常降级及受保护数据源。不能把私密视频先解密到磁盘。
- **验证**　混合网格中测试横竖视频、旋转元数据、短片、首帧黑屏、无尺寸和损坏文件。比较首帧等待、并发图片延迟及播放资源是否释放。

<a id="nr-25"></a>

### 25 视频元数据提取

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt) · [GalleryVideoFile.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryVideoFile.kt)

- **现状**　`importMedia` 会尝试从内容提供者查询时长。未获得有效时长时，`copyMedia` 才调用 `videoDuration` 探测。索引按毫秒保存。
- **取舍依据**　NDK 提取器只能替换时长缺失时的探测，仍需打开媒体文件。保留系统探测作为回退，后续展示直接读取索引。
- **风险与边界**　不同来源单位和时长可用性不同。不能因无法识别时长就误删视频。加密或隐蔽来源必须保留原有数据源约束。
- **验证**　检查未知时长、时长小于一秒、长视频、提供者已返回时长和迁移后重读。比每个视频打开次数、总导入时间、网格显示与索引值。

<a id="nr-26"></a>

### 26 视频播放解码

**★☆☆☆☆**　预期收益 较低　·　实现风险 很高　·　[GalleryVideoPlayer.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryVideoPlayer.kt) · [ui/widget/GalleryVideo.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryVideo.kt) · [GalleryVideoFile.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryVideoFile.kt) · [GalleryImageScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryImageScreen.kt)

- **现状**　`GalleryVideoPlayer` 使用系统 MediaPlayer 管理播放、音频焦点和进度，`GalleryVideo` 结合页面状态管理画面和手势。普通文件直接交播放器，其他文件通过 `MediaDataSource`。
- **取舍依据**　改用 FFmpeg 等方案也无法省去隐蔽视频的跨进程读取和私密视频的分块认证，还会增加包体与维护成本。保留 `MediaPlayer`，这两类读取的优化分别见 [42](#nr-42) 和 [51](#nr-51)。
- **风险与边界**　原生重写还要承担音画同步、输出表面、暂停恢复、音频焦点和硬件兼容，风险远高于单帧解码。
- **验证**　检查前台当前页才播放，横滑回弹不丢手动暂停，翻离后保留 5 秒进度。静音不抢焦点，旋转、倍速、亮度、音量、双击跳转和相邻页预览保持一致。

<a id="group-27"></a>

## 27–39　图库 · 索引、批处理与导出详解

[返回总表](#overview)

<a id="nr-27"></a>

### 27 大型相册索引解析

**★★★★☆**　预期收益 中高　·　实现风险 中等　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt)

- **现状**　[GalleryIndex.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/GalleryIndex.kt) 使用 Jackson Core 流式解析 UTF-8。每批最多 256 项，内部和共享目录达到 128 项时分两路核对路径与文件属性，按原顺序合并。迁移时边读边计算原始字节的摘要，读完整个文档并校验后才发布。
- **取舍依据**　先比较 Android JsonReader 和 Moshi，再按万项解析时间与分配量选择 Jackson Core。文件名按原来允许的字符和长度逐个检查，避免每项创建正则匹配器。文件类型、符号链接和规范路径仍逐个验证。
- **风险与边界**　保留 `importedCover` 旧字段、`customCover`、时长、敏感、置顶、随机与 `imageOrder`。即使私密标志缺失，也要根据密文图片或封面恢复私密属性。不能略过路径校验或把解析失败解释为空库并覆盖。
- **验证**　用空库、旧版、千张和万张合成索引对照全模型、顺序、默认值和失败行为。分别测正常加载和严格迁移校验，比较峰值内存、临时分配及首次可交互时间。

<a id="nr-28"></a>

### 28 相册索引序列化

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt)

- **现状**　`GalleryIndex.write` 按旧版字段顺序和转义规则向 Okio 写 UTF-8。普通提交流式写入原子替换用的临时文件，需要恢复日志时仅生成一次输出字节，供摘要与提交共用。
- **取舍依据**　复用已有的 Okio，普通写入无需构造整份 JSON 字符串。日志涉及的索引用同一份字节计算摘要并发布，读取旧索引时保留原始字节的校验语义。
- **风险与边界**　转义、字段遗漏、数字精度、空值与键顺序都可能改变实际字节。已有日志引用的旧索引不能通过重新序列化来验证。提交成功后才更新内存状态。
- **验证**　覆盖重命名、置顶、敏感批改、跨册移动与特殊字符。新旧读取器交叉读，在日志写入、文件同步与索引替换前后模拟中断，确认可恢复且不会丢相册。

<a id="nr-29"></a>

### 29 小改动复用未变索引片段

**★★★★☆**　预期收益 高　·　实现风险 中高　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt) · [GalleryThumbnailCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryThumbnailCache.kt)

- **现状**　`access` 在互斥锁内完成普通提交。`encodeIndex` 每次遍历所有相册并为每张图构造 JSON，最终整体转为 UTF-8。若 5 万张图连续提交 20 次，按当前算法仅图片条目就会编码 100 万次。28 关注单次序列化，这里减少重复编码次数。
- **方案**　先在 Kotlin 复用由本进程按现有规则生成的、内容未变的相册或连续块。分开处理顺序、封面、标记与图片条目，限制片段缓存总量。提交时仍完整生成并原子替换索引。只有剩下的批量转义和拼接耗时显著时才对照 C++ 连续缓冲与偏移表。
- **风险与边界**　不可直接拼接从共享目录读来的未知 JSON。单靠列表引用无法证明全部字段不变。位置变化、私密切换、旧版升级、迁移和转换日志先用原路径。不能改变校验用的索引字节，不能让保护状态变化晚于索引生效。临时文件、同步和整份索引写入成本依然存在。
- **验证**　用多小册、单大册分别测追加、连续重命名、全选标记、随机顺序和跨册移动。对比编码次数、分配、锁持有时间、写入耗时、逐字节结果与重启恢复。另计 `GalleryThumbnailCache.update` 对可落盘来源表的重建，避免把另一遍全库遍历算成 JSON 成本。

<a id="nr-30"></a>

### 30 大型相册排序

**★★☆☆☆**　预期收益 较低　·　实现风险 较低　·　[GalleryAlbum.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryAlbum.kt) · [GalleryImageScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryImageScreen.kt)

- **现状**　`GalleryAlbum.prepareImages` 在后台准备显示顺序，存储列表和排序列表都未变时复用旧结果，已排好时复用原列表。其余情况在各位置按存储顺序串联，以置顶和普通分组分别填入。详情随机浏览顺序单独维护。
- **方案**　保留现有线性实现。若超大列表重排确有成本，先复用未变结果，最后才比较原生整数位置数组，返回排列索引即可。
- **风险与边界**　不能混淆存储顺序、网格显示顺序、随机相册和本次随机浏览。未排入顺序的新图要在组内靠前且彼此稳定。
- **验证**　用 GalleryAlbumTest 和混合置顶、缺失顺序项、增删、旋转、随机打开锚点回归。测构造相册的时间和附加分配。

<a id="nr-31"></a>

### 31 文件名搜索与匹配

**★★☆☆☆**　预期收益 较低　·　实现风险 较低　·　[GalleryScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/GalleryScreen.kt)

- **现状**　`GalleryNameSearch` 随当前显示顺序重建，延长搜索词时在上次命中中继续查找，缩短或更换时恢复全量匹配。保留 Kotlin 的忽略大小写语义，查重独立于当前搜索。
- **方案**　先测输入到网格更新的时间。必要时在 Kotlin 复用可比较数据，丢弃过时的搜索结果。若有稳定的大批量瓶颈再比较按批返回命中位置的原生匹配。
- **风险与边界**　简单按 UTF-8 字节转小写可能改变匹配结果。搜索不应改变选中项处理顺序、查重范围和原相册排序。
- **验证**　用中文、英文大小写、重音、表情、同名文件和快速删改搜索词对照结果及顺序，验证多选仅处理当前显示的勾选项。

<a id="nr-32"></a>

### 32 批量文件属性读取

**★★★★☆**　预期收益 中高　·　实现风险 中等　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt) · [GalleryThumbnailCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryThumbnailCache.kt) · [StorageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/StorageUtil.kt)

- **现状**　`readImage` 使用不跟随符号链接的属性查询及规范路径检查，同时记录已知大小。`SharedImageObserver` 负责共享目录变动。`albumBytes` 也读取文件大小。
- **方案**　先复用同一次检查已获得的属性。若大量跨层调用是瓶颈，再批量返回存在性、类型、大小、时间及逐项错误。普通相册直接使用应用权限，隐蔽目录见 44。
- **风险与边界**　批处理不一定减少每个文件需要的系统调用。保留普通加载与迁移严格校验的差别，权限失败不能当作真实零字节，不能把密文长度当明文长度。
- **验证**　对照缺失、被替换、符号链接、共享目录移动、监听不可用和权限丢失。分开测属性查询与 JSON，确认索引、查重预筛、存储统计一致。

<a id="nr-33"></a>

### 33 大目录容量汇总

**★★★☆☆**　预期收益 中高　·　实现风险 中等　·　[StorageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/StorageUtil.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt)

- **现状**　`File.storageBytes` 使用 `Files.walkFileTree`，在 `visitFile` 累加普通文件大小。`readStorageUsage` 汇总相册、缩略图缓存、WebView 等目录。与 32 不同，设置页只需要各类总量，不需要把每个文件属性交给 JVM。
- **方案**　先分开测系统统计服务和各目录遍历。在普通目录用受限只读描述符，逐目录枚举并在 C++ 内判断类型、核算大小，只返回 64 位总量、完成状态和错误类型。采用有界目录栈和取消检查。沿用系统服务统计口径及隐蔽位置的既有接口。[Android 目录 API](https://android.googlesource.com/platform/bionic/+/main/libc/include/dirent.h)
- **风险与边界**　不能依靠目录项类型总是可用，不能跟随符号链接或越过授权范围。仍按现有普通文件逻辑长度计算，不能改成占用块数或对硬链接自行去重。保留文件消失与权限错误的区别，不能把失败显示为零。只做统计，不接管缓存删除。
- **验证**　对照空目录、大量小文件、多级目录、文件消失、链接、拒绝访问和 32 位 ABI 大文件。检查各分类及总数，分测对象分配、CPU 和端到端等待。若时间主要在系统统计服务或文件系统等待，保留现有实现。

<a id="nr-34"></a>

### 34 批量文件复制与移动

**★★★★☆**　预期收益 中高　·　实现风险 中高　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt) · [GalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/GalleryFiles.kt)

- **现状**　`moveImages` 在相同保护属性下通常只需提交两册索引，跨私密边界才转换文件。`moveAlbums` 是跨存储位置迁移，`importMedia` 还要支持内容提供者。
- **方案**　只对确实搬运字节的普通文件评估原生批量复制。源和目标为可用文件描述符时才选择适用的文件 API。管道、不可定位 URI、需要加密或逐字节校验时保留流式路径。
- **风险与边界**　不可绕开内容授权、查重确认、转换日志和旧文件清理顺序。跨文件系统不能假设可以直接重命名。取消或失败只处理本次创建的文件。
- **验证**　覆盖多选顺序、重复跳过后留在源册、源册封面、跨私密边界、混合图片视频、空间不足、中途取消。比较真实复制字节数和端到端耗时。

<a id="nr-35"></a>

### 35 批量文件查重

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryFingerprints.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/duplicate/GalleryFingerprints.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt)

- **现状**　普通相册按明文长度筛选候选，达到 128 项时分两路取文件大小。每批最多 32 项，两路各自复用 64 KiB 缓冲和 SHA-256 实例，按原顺序合并。单目标命中提前停止，私密与隐蔽文件沿用原读取路径。保存确认后同时核对目标相册和共享文件变化。
- **方案**　先统计候选比例、实际读取量和等待图库锁的时间。只对同类普通文件尝试批量读取，保持有界并发。私密流在应用内解密，隐蔽流走 43。
- **风险与边界**　同批保留第一份，未知大小仍须比对。仅图片写入排除视频，不能用弱摘要替代最终判断。确认弹窗期间释放图库锁，回来后重新核对目标。
- **验证**　回归 GalleryFingerprintsTest。覆盖同大小不同内容、同内容不同名、跨缓冲边界、不可读、重复移动、手动全册查重、取消和共享目录改动，核对分组、顺序与不可读计数。

<a id="nr-36"></a>

### 36 同大小大文件的保存前预筛

**★★★☆☆**　预期收益 高　·　实现风险 中高　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt) · [GalleryFingerprints.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/duplicate/GalleryFingerprints.kt)

- **现状**　`checkedWrite` 已先按长度筛选，`fingerprints` 再对剩余候选算完整 SHA-256。若同大小的普通大视频很多，常需读完多个明显不同的旧文件。若绝大多数大小唯一，现有路径已能跳过，预筛无益。
- **方案**　只对应用内部、不可变、可定位且长度已知的普通大文件试验。新文件完整读取并计算原摘要时顺带保留首、中、尾区间。旧文件先用 Kotlin 的 [Os.pread](https://developer.android.com/reference/android/system/Os) 对照，批次调用或比较成本仍高再由 C++ 批量做。仅当样本与该大小下所有待匹配输入都不同才排除，有任何可能相同就计算完整摘要。
- **风险与边界**　例如 20 个 100 MiB 的存量候选，若每个都能用三个 16 KiB 区间排除，请求的样本共 960 KiB，原全读为 2000 MiB。此为有利情形，全部相同会多做随机读。样本只作排除，不能认定重复。短读、文件身份变化或区间不可信时按原逻辑处理。保留同批首份、取消及确认后复核。全册查重有不可读统计，不套用此方案。
- **验证**　先统计同大小候选分布、实际读取字节和随机定位耗时。比较全异、只相差一个未抽样字节、全同、同批多来源、不可读和超过 2 GiB 的文件。确认最终命中集合、提示数和写入次序完全一致。收益若全来自预筛算法，保留 Kotlin。

<a id="nr-37"></a>

### 37 SHA-256 计算

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[GalleryFingerprints.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/duplicate/GalleryFingerprints.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt)

- **现状**　当前通过 `MessageDigest` 计算 SHA-256，系统已有原生密码提供者。查重保存十六进制，迁移保存 Base64，隐蔽文件检查也会转换摘要表示。[Conscrypt](https://source.android.com/docs/core/ota/modular-system/conscrypt)
- **取舍依据**　`GalleryFingerprints` 已按读取任务复用摘要实例和 64 KiB 缓冲。另接原生库仍要处理同样的文件内容，还需维护各 ABI 的依赖。保留系统摘要，优先通过 [35](#nr-35) 的大小预筛减少需要完整读取的文件。
- **风险与边界**　不能更换算法、截短摘要或改动既有日志表示。错误和取消后不得把上个文件的状态带到下一个文件。
- **验证**　用固定样本和不同分块长度交叉验证完整摘要及编码。核对查重和迁移各自的摘要表示，确保取消后重用实例不会混入上一次的数据。

<a id="nr-38"></a>

### 38 文件完整性校验

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt) · [RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootGalleryFiles.kt)

- **现状**　`moveAlbums` 在规划时取得源和目标摘要，普通目标写入时已经用 `DigestInputStream` 校验。`recoverMigration` 和 `clearMigratedSource` 在不同时间点重新判断状态。
- **方案**　只合并同一阶段、同一可信数据流上的重复工作。迁移对存储字节校验，私密文件原样复制密文。相册查重比较明文。两者不可互换。
- **风险与边界**　不能删除写入前、恢复时或清理源文件前的独立复核。输入流摘要也不能单独证明落盘后的文件从未发生变化。
- **验证**　分别模拟复制截断、目标已存在但不同、来源在确认后改变、索引改变及重启恢复。应拒绝错误发布并保留可恢复副本，记录实际省下的读取次数。

<a id="nr-39"></a>

### 39 ZIP 打包导出

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[GalleryZip.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/GalleryZip.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt)

- **现状**　`GalleryZip` 采用 DEFLATED 的零压缩级别，保留 CRC，并非 STORED 条目。读写块为 128 KiB，外层输出缓冲 512 KiB。整册导出按存储顺序打 ZIP，多选保存逐个输出原文件。
- **取舍依据**　现有流式导出已关闭二次压缩。换用 [minizip-ng](https://github.com/zlib-ng/minizip-ng) 仍需读取原件、计算 CRC 并写入目标，还要重新适配不可定位的输出流。保留 `GalleryZip`、`GalleryExportNames` 及现有进度和取消清理逻辑。
- **风险与边界**　文档提供者可能无法回退定位。保留 Unicode 规范化、同名编号、保留名称处理、CRC 和大文件兼容。导出 ZIP 仍为未加密的原文件包。
- **验证**　用 GalleryZipTest 及不可定位输出、混合视频、同名、超大条目验证。解包逐个比字节、顺序和文件名，取消只删除本次未完成的输出。

<a id="group-40"></a>

## 40–48　隐蔽图库 · 文件访问与迁移详解

[返回总表](#overview) · [隔离验收](#root-review)

[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootGalleryFiles.kt) 保留图库接口和旧版兼容路径。[RootAccess.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootAccess.kt) 管理会话，[RootAccess.cpp](native/src/Feature/RootAccess/RootAccess.cpp) 解析协议，[GalleryFiles.cpp](native/src/Feature/RootAccess/GalleryFiles.cpp) 负责文件操作。普通相册不启动辅助进程。

<a id="nr-40"></a>

### 40 Linux 原生文件读取

**★★★★★**　预期收益 很高　·　实现风险 高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootGalleryFiles.kt) · [GalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/GalleryFiles.kt)

- **原路径**　`RootGalleryFiles.openFile` 针对隐蔽位置的单文件启动授权会话，校验后先报长度，再由 cat 输出内容。索引可区分文件缺失与读取失败。普通相册不会走这里。
- **实现**　单图按需打开，一个请求最多读取 512 KiB。小块读取、批读和摘要校验在会话内复用 64 KiB 窗口，单条会话的读取流不能重叠，退出时清空窗口。只在合法目录下的索引确实不存在时返回空值，短读、权限错误和协议中断均报错。提前关闭时直接结束会话。
- **风险与边界**　共享库自身无额外权限。不得接受任意文件路径或让解码器持有 Root。区分权限拒绝、文件不存在、短读、提前关闭和意外 EOF。保留旧路径的超时与资源回收。
- **验证**　比较首张和连续多张的 P95、会话数与进程启动次数。读完整文件逐字节比较，读取头部后退出应及时关闭。拒绝授权时保留隐蔽数据，不能当作空库覆盖。

<a id="nr-41"></a>

### 41 Linux 原生文件写入

**★★★★★**　预期收益 高　·　实现风险 很高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootGalleryFiles.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt)

- **原路径**　`writeAtomically` 先写随机临时文件并同步，待写入回调与命令都成功后才在另一阶段发布。普通文件有单独的应用内路径。
- **实现**　辅助程序独占创建同目录临时文件，按位置循环补足短写。应用回调正常返回后才发送同步请求。原生端复核长度、文件属性并返回 inode，收到明确发布指令后才改名。取消或未提交即断开时清理暂存。
- **风险与边界**　写完管道不表示调用方成功。通信中断、回调异常、空间不足、权限改变或同步失败不能发布半成品。提交结果未知时先确认存储状态，不能盲重试。
- **验证**　用隔离图库覆盖空文件策略、短写、取消、空间耗尽、同步失败、提交前后断连。已存在目标必须完整可用，重启后无错误覆盖。记录进程数与写入吞吐。

<a id="nr-42"></a>

### 42 视频随机位置读取

**★★★★★**　预期收益 很高　·　实现风险 高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootGalleryFiles.kt) · [GalleryVideoFile.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryVideoFile.kt)

- **原路径**　`openVideo` 在一次会话内循环执行 dd，底层块为 512 KiB，最近两块可复用。连续完整读取 1 GiB 的普通隐蔽视频，理想单遍约触发 2048 次 dd，授权会话仍只有一次。
- **实现**　每条视频流持有一个只读描述符。应用继续使用两个 512 KiB 缓冲块，未命中时按 64 位偏移调用 `pread`，尾块按实际长度读取。空闲时暂停超时，读取时恢复。私密视频在应用内按块认证、解密。
- **风险与边界**　位置、长度、相加和乘块大小都要检查。不能把读取错误报成正常 EOF。拖动、退出、播放器与分享并发时要避免关闭后继续使用描述符。
- **验证**　以头尾交替、顺播、连续拖动、跨 2 GiB 和短尾块对照原字节。测首帧、跳转 P95、读放大和进程数。回归 GalleryVideoFileTest，比较 51 的双层缓存情形。

<a id="nr-43"></a>

### 43 批量文件读取

**★★★★★**　预期收益 很高　·　实现风险 高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootGalleryFiles.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt)

- **原路径**　`readFiles` 已经每批最多 32 项共用会话，仍需逐文件查询属性和读取。`inspectFiles` 与批量删除也已分批。当前查重与 ZIP 等场景都依赖顺序。
- **实现**　一次批读共用一条会话，按原顺序每组最多 32 项，逐个打开，逐个交付。当前文件的长度和实际消费量须相符，未读完立即终止该批。查重沿用未完成项重试，导出沿用取消和清理规则。关闭流不需要排空剩余文件。
- **风险与边界**　上个文件没读完时不能把剩余字节当成下一条。中途失败时查重已有逐项重试逻辑，导出则必须沿用失败清理语义。不能因重试重复写已完成条目。
- **验证**　测试 1、31、32、33 项和混合大小文件。分别在头部、正文、尾部中断，核对顺序、大小、摘要、不可读数量、取消延迟和进度回调。

<a id="nr-44"></a>

### 44 文件属性与权限检查

**★★★★★**　预期收益 高　·　实现风险 高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootGalleryFiles.kt) · [StorageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/StorageUtil.kt)

- **现状**　`checkedPath` 限定 `/data/meowra/albums.json` 和 `images/` 下格式受限的 UUID 文件。目录与普通文件的属主和属组均须为 Root，权限分别为 `0700` 和 `0600`。普通文件的硬链接计数必须为 1，拒绝符号链接。临时文件另有规则。
- **实现**　按已验证的目录描述符逐级调用 `openat`，使用 `O_NOFOLLOW`，对照 `fstatat` 与 `fstat` 的设备号、inode、类型、所有权和权限。只把文件本身的 ENOENT 视为缺失。查询存在性时每组最多 32 项，持锁核验后返回位图。只有缺失项置零，非法对象导致整组失败。统计时进入已打开的目录运行固定的 `du -sk .`，按 KiB 转换，失败不冒充零。
- **风险与边界**　保留 `storageBytes` 对隐蔽目录使用 `du -sk` 再乘 1024 的占用口径。普通位置 `albumBytes` 统计索引和媒体逻辑长度。权限不足与真实占用为零要区分。
- **验证**　覆盖合法文件、缺失、非法名称、链接、权限或所有权异常、目录被替换及存储统计。不能触及图库外内容。用 StorageUsageTest 和隔离设备复核。

<a id="nr-45"></a>

### 45 Root 进程通信

**★★★★★**　预期收益 高　·　实现风险 很高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootGalleryFiles.kt)

- **原路径**　`RootCommand` 按操作启动 `su` 并执行固定的 Shell 脚本，管理超时、等待退出和清理。
- **实现**　系统安装器将辅助程序解压到应用不可写的原生库目录。授权进程核对身份，经匿名管道交换协议版本 2、顺序请求号、操作、标识、偏移、长度和状态。等待进程退出时接收退出通知，由独立定时器负责超时终止，避免 Android 定时轮询额外等待。一次只处理一个请求，默认时限 25 秒，批量和长传输 120 秒。只在启动不兼容时回退，授权拒绝、帧错误和提交异常不重放。
- **风险与边界**　不开放任意命令、任意路径或对外服务，不维持无限期的高权限常驻进程。图片解码、密钥、网络和业务逻辑留在应用。尊重用户授权与系统限制，不兼容时保留原有已授权实现。
- **验证**　比较不同管理环境的启动与复用成本。检查权限被拒、协议版本不同、响应截断、异常退出、超时、切后台和快速取消。确保会话结束后无残留进程、描述符或敏感日志。

<a id="nr-46"></a>

### 46 图库迁移

**★★★★☆**　预期收益 高　·　实现风险 很高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootGalleryFiles.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt)

- **原路径**　`moveAlbums` 与 `recoverMigration` 统筹位置切换和手动转移。`copyFrom` 在工具支持按字节计数时最多 32 项、通常每批不超过 64 MiB，大于此值的单文件单独处理。旧工具逐个迁入。
- **实现**　迁入每批最多 32 项、64 MiB，超大文件单独传输。同步后从同一个临时文件描述符回读，在应用内比较 SHA-256 后才发布。迁出按批读取并边写边核验。提交阶段复用一条会话核对索引、发布、复核及清理，保持原始密文和位置提交顺序。失去 Root 时保留未完成的迁移日志。
- **风险与边界**　密文原样搬运，自定义封面和相册次序一起转移。切换时的重名处理不同于手动跳过。位置已切换而清理未完成需保留日志。失去 Root 时不能删除或覆盖隐蔽库。
- **验证**　在批中、目标索引发布前后、位置保存后和源清理中断开，再启动恢复。核对目标完整、来源保留范围、同名重编号、旧位置不可用时的回退及每个文件摘要。

<a id="nr-47"></a>

### 47 跨私密边界批量转换会话

**★★★★☆**　预期收益 高　·　实现风险 很高　·　[GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt) · [RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootGalleryFiles.kt) · [GalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/GalleryFiles.kt)

- **原路径**　隐蔽位置的 `commitFileConversion` 遍历每个替换项，`openGalleryImage` 读取，`writeImage` 写新文件。正常路径下 `openFile`、`writeAtomically` 的暂存和发布各创建一次 `RootCommand`。假设 100 项都需隐蔽读写，约有 300 次命令会话，另有索引、日志和清理开销。46 迁移位置时可原样复制密文，这里必须跨私密边界转换。
- **实现**　一次转换任务共用一条读写会话，每次只保留一个源描述符和一个暂存描述符。应用按需拉取原始字节，在本进程完成加解密，分块写回并逐项确认。同一会话完成索引前后核验、提交和旧文件清理，密钥不进入辅助进程。
- **风险与边界**　不得把密钥交给辅助进程、增加明文临时副本或扩大既有目录授权。保留转换前后索引校验、源文件清理次序和中断恢复。只允许任务内复用，任何确认丢失先查日志，禁止盲目重放。普通内部及共享相册不会因此变快。
- **验证**　分别测批量开关私密和跨边界移动，记录命令次数、首项等待、总耗时、峰值与取消延迟。覆盖磁盘满、短读、单项失败、授权撤销、双向阻塞、提交前后进程退出和反复恢复。只在可丢弃副本上验证。

<a id="nr-48"></a>

### 48 原子写入与文件管理

**★★★★☆**　预期收益 中高　·　实现风险 很高　·　[RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootGalleryFiles.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt)

- **原路径**　原有单文件更新允许有条件替换索引。迁入新文件要求不覆盖既有对象。`prepare` 还会检查受管临时文件，删除操作按批校验。
- **实现**　新媒体用 `renameat2(RENAME_NOREPLACE)` 发布，索引摘要核验后，开始暂存、替换或移除索引时再次核对原对象及缺失状态，改名后同步目录。迁移和转换在发布前将文件名和 inode 追加到与日志关联的 `.created` 文件，回滚只处理匹配项。确认丢失时重新检查目标，批量删除先校验整批，准备目录时仅清理过期且合法的临时文件。
- **风险与边界**　重命名成功与整笔迁移提交成功不同。断连后须借助日志或目标状态判断。只清理归属本次任务且仍匹配约束的文件，绝不能递归清空图库。
- **验证**　在发布前后模拟异常、目标同名并发出现、旧临时文件及清理失败。对照 41、46 的故障矩阵，确认读者只能得到完整版本，重试不覆盖他人文件。

<a id="group-49"></a>

## 49–55　私密图库 · 加密、授权与分享详解

[返回总表](#overview)

<a id="nr-49"></a>

### 49 分块加解密数据处理

**★★★★☆**　预期收益 中高　·　实现风险 高　·　[GalleryEncryption.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/privacy/GalleryEncryption.kt) · [GalleryVideoFile.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryVideoFile.kt)

- **现状**　`GalleryEncryption` 的 `.meowraenc` v1 由 Keystore 包装每文件随机密钥，使用 AES-256-GCM、最多 256 KiB 数据块与认证空终块。顺序流会分配密文和明文数组。
- **方案**　先测每块创建上下文、分配、复制和真实 I/O 的成本。优先在 Kotlin 侧复用每条流独占的临时区。只有应用内数据搬运仍占比高时，再考虑小范围原生复用，保持现有密码提供者。
- **风险与边界**　保持文件头、包裹格式、顺序、长度、附加认证数据和终块语义。当前块认证成功前不交付明文。禁止扩大明文落盘范围或将密钥交给辅助进程。视频必须连续写满块后再写尾块。
- **验证**　用同一安装下的旧样本做双向兼容。覆盖块边界前后、整倍数、短尾、截断、认证失败、关闭和取消。核对正常文件还原字节，异常不能发布半份结果，记录每 MiB 分配量。

<a id="nr-50"></a>

### 50 敏感数据内存管理

**★★★★☆**　预期收益 中高　·　实现风险 高　·　[GalleryEncryption.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/privacy/GalleryEncryption.kt) · [GalleryBitmapCache.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryBitmapCache.kt) · [GalleryVideoFile.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryVideoFile.kt)

- **现状**　代码已清理部分原始密钥数组、写缓冲及关闭时的块。顺序流、视频缓存、图片位图、分享管道的实际持有期不同，不能由单个清零动作推断所有副本已消失。
- **方案**　先列出拥有者和最后使用点，减少中间副本。对自有敏感缓冲在替换、异常、取消和关闭时执行可靠清理。不要让明文进入通用原生池、磁盘缩略图、调试转储或日志。
- **风险与边界**　仍由播放器或 UI 使用的数据不能提前覆写。JNI、系统提供者、Bitmap 和 GC 可能有不可控副本。不能承诺全进程无残留。`albums.json` 仍含名称等元数据，改索引加密属于独立格式设计。
- **验证**　用非敏感标记样本检查可控缓冲回收、失败路径、授权过期和缓存资格切换。核对释放后无后续消费者拿到旧内容，内存峰值和分配次数不恶化。

<a id="nr-51"></a>

### 51 视频分块随机读取

**★★★★☆**　预期收益 中高　·　实现风险 高　·　[GalleryEncryption.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/privacy/GalleryEncryption.kt) · [GalleryVideoFile.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/media/GalleryVideoFile.kt) · [RootGalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/RootGalleryFiles.kt)

- **现状**　`openVideo` 检查密钥封装和认证终块，按 256 KiB 明文块定位记录。`BufferedGalleryVideoFile` 每条流复用两块，隐蔽私密视频外层还叠加 42 的 512 KiB 原始读取。
- **方案**　分开统计原始读取和已认证明文命中率。优先复用密文记录区，目标槽在填充前失效，验证通过再发布。按实际访问模式评估是否值得调整读取跨度。
- **风险与边界**　禁止共享不同文件或认证会话的明文块。跨块读取、短尾、读取失败和关闭不得泄漏上一块内容。不能绕开 `MediaDataSource` 的位置、并发和结束语义。
- **验证**　覆盖首尾交替、跨多块、失败后重读、边播放边分享与退出。用真实加密文件测试，逐字节比对解密结果和原视频的相同区间，记录解密次数、实际读取量与请求量的比值及定位延迟。

<a id="nr-52"></a>

### 52 流式解密与分享

**★★★☆☆**　预期收益 中等　·　实现风险 高　·　[GalleryFiles.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/GalleryFiles.kt) · [GalleryPrivateShareProvider.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/storage/GalleryPrivateShareProvider.kt) · [StorageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/StorageUtil.kt)

- **现状**　`galleryShareIntent` 对私密媒体签发只读 URI。`GalleryPrivateShareProvider` 图片走可靠管道，视频走可定位代理。普通原件走 FileProvider。未加密的隐蔽单图会复制到 `gallery-share`，隐蔽多图和视频使用限时入口。
- **方案**　优先评估复用现有只读机制减少隐蔽单图明文副本。需要定位时对照系统可定位代理，确认接收端需要的名称、类型、大小、重复打开和读取行为。只有拷贝负担可测时才尝试原生缓冲。
- **风险与边界**　5 分钟限制新打开 URI，不保证中断已打开的描述符。缓存副本超过 1 小时才符合清理条件，并非到点必删。改变有效期、定位能力或接收方兼容性都需另行确认。
- **验证**　分别测试单图、多图、视频和混合分享，验证只读授权、重复打开、过期、接收方提前关闭、清缓存和进程退出。私密分享不能新增明文临时文件。

<a id="nr-53"></a>

### 53 AES 加密算法替换

**★☆☆☆☆**　预期收益 较低　·　实现风险 很高　·　[GalleryEncryption.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/privacy/GalleryEncryption.kt)

- **现状**　现有 `blockCipher` 使用系统 `Cipher` 的 AES/GCM/NoPadding。Android 的 Conscrypt 使用原生 BoringSSL，实际提供者与设备相关。[AOSP 说明](https://source.android.com/docs/core/ota/modular-system/conscrypt)
- **取舍依据**　另接一套原生密码库仍需逐块完成认证，还会增加依赖更新和旧文件兼容的维护成本。沿用系统 `Cipher` 和现有文件格式，缓冲复用、明文清理与随机读取分别见 [49](#nr-49)、[50](#nr-50)、[51](#nr-51)。
- **风险与边界**　更换实现可能改变认证失败处理、旧文件读取和密钥生命周期。绝不以减弱认证、缩短标签或跳过完整性检查换速度。
- **验证**　保持既有文件可读、异常块拒绝输出、应用重启与跨位置密文迁移后行为一致。

<a id="nr-54"></a>

### 54 Keystore 密钥管理

**不推荐**　预期收益 极低　·　实现风险 很高　·　[GalleryEncryption.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/privacy/GalleryEncryption.kt)

- **现状**　`wrappingKey` 使用 AndroidKeyStore 和已有别名 `meowra.gallery.files.v1`。系统保护用于封装的密钥。每个文件的数据密钥解包后仍会由应用使用，二者生命周期不同。
- **取舍依据**　经 JNI 调用 Keystore 仍需系统完成密钥封装与解封。把包装密钥存进原生库会失去系统的不可导出保护。保留现有别名、取钥流程和失败处理，硬件支持取决于设备。[Android Keystore 说明](https://developer.android.com/privacy-and-security/keystore)
- **风险与边界**　找不到原密钥时不能用新密钥冒充旧密钥。卸载或清除应用数据后，共享存储中的原密文可能无法再解密。单独引入每次用钥认证也会改变现有会话体验。
- **验证**　仅在隔离测试环境验证正常重启、旧相册、密钥不可用与读取失败后的文件保留。禁止通过清除用户真实数据模拟丢钥。

<a id="nr-55"></a>

### 55 系统身份认证

**不推荐**　预期收益 极低　·　实现风险 很高　·　[PrivateAlbumAuthentication.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/privacy/PrivateAlbumAuthentication.kt) · [PrivateAlbumAuthTimeout.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/privacy/PrivateAlbumAuthTimeout.kt) · [MeowraScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/MeowraScreen.kt)

- **现状**　`PrivateAlbumAuthentication` 使用 AndroidX 系统认证。`PrivateAlbumSession` 按相册在内存记录授权，以单调时钟判断是否过期。授权默认有效 15 分钟，可选立即、5、15、30、60 分钟或本次会话不过期。
- **取舍依据**　系统认证需要用户参与，C++ 无法缩短这段等待。把授权计时拆到 JNI 还要同步页面退出和超时失效。继续由 Kotlin 按相册管理授权，变更私密状态或超时时间时重新认证，退出应用或修改超时后清除授权。
- **风险与边界**　后台任务持有文件或位图不能作为授权凭据。未授权封面仍要遮罩并显示锁。授权时钟独立于 52 的 URI 与缓存清理时间，不得相互延长。
- **验证**　分别验证普通入口、保存弹窗、移动、取消认证、超时、立即模式、旋转、退出重进、系统凭据回退和 Pixiv 保存窗口。相册 A 的授权不得放行相册 B。

<a id="group-56"></a>

## 56–64　浏览器 · 图片提取与历史详解

[返回总表](#overview)

<a id="nr-56"></a>

### 56 Base64 SIMD 编解码

**★★★★★**　预期收益 高　·　实现风险 较低　·　[BrowserImageArchive.kt](app/src/main/kotlin/cn/starlight/meowra/browser/image/BrowserImageArchive.kt) · [BrowserImage.kt](app/src/main/kotlin/cn/starlight/meowra/browser/image/BrowserImage.kt)

- **现状**　`extractBrowserArchiveImage` 对 WebView 生成的 MHTML 正文逐行 `readLine`，再用 `Base64.getDecoder().decode(body)`。按 Chromium 每行 76 个编码字符计算，一张 10 MiB 原图约有 183,961 行。该数是调用量估算，不能换算成提速倍数。[Chromium 归档实现](https://chromium.googlesource.com/chromium/src/+/main/third_party/blink/renderer/platform/mhtml/mhtml_archive.cc)
- **方案**　先对照 Kotlin 复用字节缓冲的批量方案，再试 [simdutf](https://github.com/simdutf/simdutf) 的有界输出接口 `base64_to_binary_safe`。按块跨 JNI，按已写长度输出并检查进度。当前热点是解码，不必增加通用编码 API。
- **风险与边界**　Java 基本解码器按行拒绝非字母表字符。原生库的空白、填充和尾组处理可能更宽松。批量拼接不得使原来无效的行变成有效，也不能将下一段边界读入正文。错误时丢弃部分输出。[Java Base64 规则](https://developer.android.com/reference/java/util/Base64)
- **验证**　准备大小不同的 Chromium 样本、填充与无填充尾组、非法字符、跨缓冲换行、空正文和截断。对照成功或拒绝行为、原始字节与内存峰值，分别统计归档生成、提取和保存时间。

<a id="nr-57"></a>

### 57 MHTML 归档图片提取

**★★★★★**　预期收益 高　·　实现风险 中等　·　[BrowserImageArchive.kt](app/src/main/kotlin/cn/starlight/meowra/browser/image/BrowserImageArchive.kt) · [BrowserImage.kt](app/src/main/kotlin/cn/starlight/meowra/browser/image/BrowserImage.kt) · [BrowserRuntime.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserRuntime.kt)

- **现状**　`captureBrowserImage` 先用页面脚本挑选资源，普通网页保存可走 `saveWebArchive`，`extractBrowserArchiveImage` 再从文件取图。`captureHistoryImage` 对网页内嵌图复用该路径，主文档直传见 61。
- **方案**　保留选图、超时和导航检查。只将本地归档扫描改成有界字节状态机，区分顶层头、分段头、正文、普通边界与终止边界。按 `Content-Location` 去片段后的候选优先级选择，首选匹配才能提前返回。
- **风险与边界**　不能默认取第一张图片。保留折行 Content-Type、大小写、候选次序、两种编码与空数据处理。不能为了提速补发普通网络请求。保留已启用的高清下载和已知 Pixiv 原图回退，以及取消、换页时删除临时文件。
- **验证**　测试多图、同源不同片段、picture、多候选倒序、边界跨块、同名非图片、残缺归档和选图中途切页。比较 MIME、文件名、字节和请求次数。若主要时间在 WebView 生成归档，只优化扫描的收益有限。

<a id="nr-58"></a>

### 58 Quoted-printable 解码

**★★★★☆**　预期收益 中高　·　实现风险 较低　·　[BrowserImageArchive.kt](app/src/main/kotlin/cn/starlight/meowra/browser/image/BrowserImageArchive.kt)

- **现状**　quoted-printable 分支逐字符处理 `=XX`、行末等号和行间硬换行。它只影响使用该传输编码的段。
- **取舍依据**　[Chromium 的归档逻辑](https://chromium.googlesource.com/chromium/src/+/main/third_party/blink/renderer/platform/mhtml/mhtml_archive.cc#353) 默认对 JPEG、PNG 等常规位图使用 Base64。`extractBrowserArchiveImage` 只解码匹配的图片段，网页正文的转义不进入此分支。保留 Kotlin 兼容处理，原生优化集中在 [57 归档扫描](#nr-57) 和 [56 Base64 解码](#nr-56)。
- **风险与边界**　错误的十六进制、短转义、空行与末尾等号容易导致单字节损坏。不要把 URL 的百分号解码规则套在这里。非 ASCII 输入及边界情况要和现有实现逐字节比对。
- **验证**　逐字节切分固定样本，验证大小写十六进制、多个软换行、空行、硬换行、截断和坏输入。调整 57 的扫描逻辑时，核对软换行拼接、硬换行补 CRLF 和边界前不补行的行为。

<a id="nr-59"></a>

### 59 Data URI 图片解析

**★★★★☆**　预期收益 中高　·　实现风险 较低　·　[BrowserImage.kt](app/src/main/kotlin/cn/starlight/meowra/browser/image/BrowserImage.kt)

- **现状**　`captureBrowserImage` 对 `data:` 用首个逗号分隔，校验图片 MIME，去正文里的字面片段，先 `URLUtil.decode`，再按头部决定是否移除空白和 Base64 解码。当前会创建多个大对象。
- **方案**　先减少字符串切片与转换。确有大输入时把百分号解码和 56 的输出串接，复用小块缓冲。区分直接字节与 Base64 正文，不能调用面向表单的解码器把加号当空格。
- **风险与边界**　字面井号和百分号编码的井号语义不同。必须保留转义顺序、当前空白规则与 MIME 校验。JavaScript 回传的完整字符串依然存在，不能承诺端到端零拷贝。
- **验证**　覆盖含加号、百分号、编码逗号、编码井号、空白、非 Base64 二进制、错误头和损坏转义。比文件内容、峰值内存和失败清理，确认不会新发网络请求。

<a id="nr-60"></a>

### 60 缓存临时图交给内部相册

**★★★★☆**　预期收益 高　·　实现风险 高　·　[BrowserScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/BrowserScreen.kt) · [PixivSaveActivity.kt](app/src/main/kotlin/cn/starlight/meowra/hook/pixiv/PixivSaveActivity.kt) · [GalleryStore.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GalleryStore.kt) · [BrowserImage.kt](app/src/main/kotlin/cn/starlight/meowra/browser/image/BrowserImage.kt)

- **现状**　浏览器与 Pixiv 保存可交付本次任务生成的临时文件。`GalleryStore.addImage` 经 `checkedWrite` 后，`copyMedia` 又按 64 KiB 读出并写入新文件。34 讨论必须搬运的数据，这里先判断能否根本不复制。
- **方案**　只对本进程独占、完整、仍受控的临时文件和内部普通相册评估。复用选册、查重、确认后重检、命名与索引流程。若同一文件系统允许安全移交，先同步数据，再以不覆盖既有对象的方式发布。优先使用 Kotlin 文件接口，只有描述符级发布确有必要时才评估原生辅助。
- **风险与边界**　同一文件系统仅是前提。核对目录策略、属主、访问权限、文件标签、链接、异常恢复和调用方清理责任。不能把会替换目标的普通重命名当作安全的新建。外部 URI、用户原件、仍被其他任务读取的文件、跨卷和受保护目标保留复制。状态不明时不可重试写入。
- **验证**　比较大图交接的读写字节、同步时间与锁持有时间。覆盖重名、跳过重复、二次确认后换册、取消、发布失败、索引失败和进程中断。成功后原文件字节和显示名一致。若无法保证与原路径相同的权限、持久性及恢复语义，保留复制。

<a id="nr-61"></a>

### 61 历史图片压缩

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[BrowserHistoryRecording.kt](app/src/main/kotlin/cn/starlight/meowra/browser/history/BrowserHistoryRecording.kt) · [BrowserHistory.kt](app/src/main/kotlin/cn/starlight/meowra/browser/history/BrowserHistory.kt) · [BrowserPageRequest.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/BrowserPageRequest.kt)

- **现状**　`BrowserHistoryRecording.capture` 在主文档读取时同步写 GZIP，图片用 BEST_SPEED，文件和压缩缓冲分别为 64、32 KiB。`BrowserHistory.publish` 另写版本 1 的 `index.gz` 和单独封面。默认 5 个会话，每个 512 MiB。
- **方案**　先测录制开启与关闭对 WebView 读速的差异。只对图片流比较 [zlib-ng](https://github.com/zlib-ng/zlib-ng) 的兼容 GZIP 输出，保留索引结构、逐页边界和完整性确认。不要改为 ZIP、裸 DEFLATE 或另一种存档格式。
- **风险与边界**　已压缩图片的空间收益可能很低。压缩后字节数会影响按页截断，容量还包含封面和索引。并发预载后到先到均按浏览顺序计算。超限或写盘失败不能截断正常网页读取。
- **验证**　回归 BrowserHistoryTest。比较临界容量附近保留的页面、完整响应、未知长度、超限后继续显示、切后台与重启恢复。若更换实现改变可回看的页集合则保留原压缩器。

<a id="nr-62"></a>

### 62 网页内嵌图直接写入历史归档

**★★★★☆**　预期收益 高　·　实现风险 中高　·　[BrowserImageArchive.kt](app/src/main/kotlin/cn/starlight/meowra/browser/image/BrowserImageArchive.kt) · [BrowserImage.kt](app/src/main/kotlin/cn/starlight/meowra/browser/image/BrowserImage.kt) · [BrowserRuntime.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserRuntime.kt) · [BrowserHistoryRecording.kt](app/src/main/kotlin/cn/starlight/meowra/browser/history/BrowserHistoryRecording.kt)

- **现状**　`captureHistoryImage` 复用普通保存，`captureBrowserImage` 先生成 `.image`，随后 `Page.save` 用 64 KiB 块再读一遍交给 `capture` 压缩，最后删除临时图。相对 56–59，本项优化提取后的交接。已在主文档响应中直接录制的图片没有这一步。
- **方案**　先将现有 Kotlin 提取器接到可撤销的临时 GZIP 输出，再对照 C++ 区块扫描和解码。由 Kotlin 保留前 512 字节的类型判断、压缩参数、容量和发布。对 MHTML 可先定位候选区间，按原语义验证已遇到的候选，选定后才送入录制流。避免每行一次 JNI。
- **风险与边界**　10 MiB 图片可省约 20 MiB 临时文件逻辑读写，仍有 WebView 归档、扫描和最终压缩。不能让次优候选提前占掉历史额度。缺失边界、损坏候选、取消或页面失效要丢弃暂存，不能把已写入长度当作完整输入。不能补发网络请求。普通另存仍保留可交给图库的文件。
- **验证**　分三组对照，分别采用原路径、仅改 Kotlin 交接、在此基础上加入 56 和 57。记录生成归档、提取、写完历史的分段耗时及临时字节。验证解压字节、MIME、页顺序、压缩后容量边界、链接模式封面、后台恢复与失败清理。若耗时集中在 WebView 生成阶段，降低优先级。

<a id="nr-63"></a>

### 63 历史图片解压

**★★★☆☆**　预期收益 中等　·　实现风险 较低　·　[BrowserHistory.kt](app/src/main/kotlin/cn/starlight/meowra/browser/history/BrowserHistory.kt) · [BrowserImage.kt](app/src/main/kotlin/cn/starlight/meowra/browser/image/BrowserImage.kt) · [BrowserRuntime.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserRuntime.kt)

- **现状**　`BrowserHistoryImage.open` 创建 GZIP 输入流。重看本地图片拦截读取，`copyForGallery` 流式解压到临时文件。历史链接页另走正常链接行为。
- **方案**　优先复用输入缓冲并测解压与 WebView 渲染的占比，再考虑 zlib-ng。保持流式、可关闭和可取消，避免先把整张图解压到内存。
- **风险与边界**　旧会话必须继续可读。完整读取时保留尾部校验和截断错误处理。保留当前页前后各三页优先预载。历史本地图另存绝不补发请求或尝试高清下载。
- **验证**　关闭网络回看旧版图片会话、前后翻页、逐字节验证另存、取消清理、损坏文件和链接与图片混排。分别测首帧、另存耗时与峰值内存。

<a id="nr-64"></a>

### 64 历史记录封面生成

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[BrowserHistory.kt](app/src/main/kotlin/cn/starlight/meowra/browser/history/BrowserHistory.kt) · [ImageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ImageUtil.kt)

- **现状**　`createCover` 用 `decodeImageStream(240, …)` 从压缩图片取封面，JPEG 质量 82。尺寸、方向和像素探测可能分别打开 GZIP 流。只存链接时也可能临时生成封面。
- **方案**　先记录每张封面的打开次数和实际解压量。尝试像图库流式路径一样复用有界头部，再决定是否复用 01 和 14。保留按页面顺序寻找第一张可用封面的机制。
- **风险与边界**　不能抽到错误页面、改变旋转和缩放语义、持久化本应只存链接的原图或增加额外网络访问。编码大小变化也会影响 61 的容量计算。
- **验证**　首图损坏、无分辨率、旋转 JPEG、透明图片、纯链接模式、后台再次提交和容量临界时，核对封面、索引、临时文件与加载时间。

<a id="group-65"></a>

## 65–71　浏览器 · 网络与解析详解

[返回总表](#overview)

<a id="nr-65"></a>

### 65 网络响应缓冲与预读

**★★☆☆☆**　预期收益 较低　·　实现风险 较高　·　[BrowserPageRequest.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/BrowserPageRequest.kt) · [BrowserNetwork.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/BrowserNetwork.kt)

- **现状**　`responseStream` 先直传。仅已知长度至少 256 KiB 的图片，在两次请求超过 8192 字节且实际正数短读后，才有机会进入 `ImageReadAhead`。最多两路，各用 128 KiB Okio Pipe。
- **方案**　先记录开启比例、复制次数、等待和队列饱和情况。若确实为拷贝瓶颈才对照有界原生环形缓冲。沿用同一响应、背压、首块直传和协程中止，不再启动另一请求。
- **风险与边界**　网络、WebView 与 Kotlin 之间额外 JNI 可能更慢。未知长度依赖 EOF，关闭、取消、读取错误及已知长度最后一个字节各有不同语义。不能重复通知完成或让写满的管道挂起。
- **验证**　沿用 BrowserNetworkTest 的偏移、大小、满缓冲取消、失败和未知长度用例。核对首块、整图完成与首帧三个时间点及两路名额释放。

<a id="nr-66"></a>

### 66 JSON 接口解析

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[BrowserJson.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/BrowserJson.kt)

- **现状**　`browserJsonInput` 限制解压后 1 MiB。`readBrowserJsonLinks` 使用 JsonReader，兼容 BOM、顶层字符串与嵌套匹配，递归收集深度达到 64 时拒绝，前两条可通知预览，达到 N 可提前返回。
- **取舍依据**　响应有大小上限，拿到首条有效链接就能启动图片加载。整包解析会推迟首图，另写流式 JNI 接口又要同步匹配进度与回调。继续使用 Kotlin 和 `JsonReader`，取够指定数量就结束。
- **风险与边界**　空键按响应顺序选链接。末端数组、省略中间下标与显式下标的结果不同。保持重复项、数量不足提示和提前结束语义，接口地址本身不写成图片历史。
- **验证**　比较首条回调、前两张预览和最终顺序。覆盖多层数组、显式下标、BOM、超限压缩响应、慢尾部、已拿足 N 后的多余数据和取消。

<a id="nr-67"></a>

### 67 Pixiv 作品信息解析

**★★☆☆☆**　预期收益 较低　·　实现风险 中等　·　[PixivLookup.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/PixivLookup.kt) · [BrowserSession.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserSession.kt)

- **现状**　`resolvePixivOriginalLinks` 流式读取作品页数组。若 body 先到则暂存，确认 error 表示成功后才按序通知前两张。每个 `urls.original` 必须通过原图校验，最终检查完整列表与文档结束。
- **取舍依据**　解析器只提取需要的字段，首图能否提前加载还取决于成功标志何时到达。换库仍需逐页校验原图地址并维护回调顺序。保留 Kotlin 流式解析、预备页复用和失败清理。
- **风险与边界**　403/404 返回空列表，网络或协议异常通常返回 null。字段重复、原图地址不合法或后续页损坏不能留下误判为完整的列表。保留 Referer 与禁止自动重定向。
- **验证**　测试两种字段顺序、布尔与字符串标志、空数组、重复字段、尾部损坏、首两张可用而后页失败、取消及刷新。对照首图时间和请求总数。

<a id="nr-68"></a>

### 68 URL 解析与匹配

**★☆☆☆☆**　预期收益 很低　·　实现风险 中等　·　[ConfigurationUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ConfigurationUtil.kt) · [BrowserJson.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/BrowserJson.kt) · [BrowserNetwork.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/BrowserNetwork.kt) · [PixivLookup.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/PixivLookup.kt)

- **现状**　`normalizeConfigurationUrl`、`browserJsonHttpUri`、`pixivArtworkPidFromUrl`、`isPixivOriginal` 和 `imageReferer` 分属不同入口，允许的协议、用户信息、端口和域名规则不同。
- **取舍依据**　单个请求只处理少量地址。引入第二套解析器会增加转义、端口和域名判定不一致的风险。在 Kotlin 内按入口校验，同一请求只复用符合该入口规则的结果。
- **风险与边界**　仅配置可补缺失协议。保留多层斜杠转义、裸竖线编码与已有百分号转义。严格作品地址、分享文本、原图和支持反代的高清转换不能互用宽松匹配。
- **验证**　用 ConfigurationUrlTest 和 PixivLinkTest 比较合法、非法及转义样本，覆盖用户名、非默认端口、重定向参数、路径、查询和片段。

<a id="nr-69"></a>

### 69 HTTP 网络客户端

**★☆☆☆☆**　预期收益 较低　·　实现风险 很高　·　[BrowserNetwork.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/BrowserNetwork.kt) · [BrowserPageRequest.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/BrowserPageRequest.kt) · [StorageUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/StorageUtil.kt)

- **现状**　OkHttp 共享连接池，JSON 手动跟随重定向，Pixiv 查询和原图下载不自动跟随，页面按目标重算 Referer。HTTP 缓存 64 MiB，测试、禁用缓存和含 Cookie 的请求绕过，设置 Cookie 的响应不缓存。
- **取舍依据**　换用 libcurl 仍要重建 WebView 的 Cookie 同步、分场景重定向和缓存隔离，无法缩短服务器处理时间。沿用 OkHttp 的共享连接池及 `browserPageCache`，保留现有存储统计和清理入口。
- **风险与边界**　请求自动重试可能再次抽取随机结果。维持 503 重试处理、跨站请求头隔离、Cookie 回传、原始超时、取消时中断读取和安全校验。HTTP 缓存与历史会话分开。
- **验证**　以 BrowserNetworkTest 验证连接复用、跨源跳转、Referer、Cookie、取消、重试和缓存。清 HTTP 缓存后原历史应能离线打开。

<a id="nr-70"></a>

### 70 DNS 解析

**★☆☆☆☆**　预期收益 很低　·　实现风险 高　·　[BrowserNetwork.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/BrowserNetwork.kt) · [BrowserWarmup.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserWarmup.kt)

- **现状**　`warmDns` 限定无用户信息的直连 HTTPS 站点，最近主机有 10 秒去重窗口和数量上限。Android 10 起用 AndroidDns 合并进行中的查询，IP 有效期交系统。
- **取舍依据**　另建原生解析器需要处理网络切换、代理和缓存失效，还可能重复查询。保留系统解析和现有预热条件。
- **风险与边界**　预解析不能变为提前访问随机接口。不能绕过代理、系统网络策略或把预热去重窗口当作 DNS 地址有效期。
- **验证**　测试代理、非 HTTPS、用户信息、网络切换、失败恢复、同域并发。核对正式请求前只有允许的预解析，没有多余 HTTP 请求。

<a id="nr-71"></a>

### 71 WebView 交互

**不推荐**　预期收益 极低　·　实现风险 很高　·　[BrowserRuntime.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserRuntime.kt) · [BrowserSession.kt](app/src/main/kotlin/cn/starlight/meowra/browser/BrowserSession.kt) · [BrowserPageRequest.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/BrowserPageRequest.kt)

- **现状**　`BrowserRuntime` 管理视图挂载、页面是否可见、历史捕获和渲染状态。`BrowserSession` 负责顺序、复用和预加载。只有当前和相邻预览页挂载，远页暂停。
- **取舍依据**　挂载、暂停和导航仍需调用 WebView，经 JNI 转接还得维护跨语言的对象引用和回调时序。页面生命周期留在 Kotlin，归档交付后的字节处理可独立优化。
- **风险与边界**　保持预加载总上限 2，当前页占名额。主文档读完与首帧展示分开。仅接管应用主动打开、地址匹配的主文档 GET，不能吞掉页面脚本、表单或子资源行为。
- **验证**　逐项覆盖跳页、系统返回、横滑、离开前台、保存、刷新、路由覆盖、渲染进程退出和历史重看。确认无重复请求、错误重绘、悬挂任务或泄漏。

<a id="group-72"></a>

## 72–76　界面 · 图形与背景详解

[返回总表](#overview)

<a id="nr-72"></a>

### 72 图片 CPU 模糊处理

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[GalleryPhoto.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/GalleryPhoto.kt) · [BackgroundWidgets.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/BackgroundWidgets.kt)

- **现状**　`GalleryImage.previewKey` 的遮罩目标为 12 像素，绘制时应用 `blur(14.dp)`。背景还通过 `BackgroundArtwork` 使用 Compose 模糊。当前没有单独的全分辨率 CPU 像素模糊循环。
- **取舍依据**　现有遮罩先缩小图片，再由 Compose 处理显示效果。另写 CPU 模糊会增加位图处理步骤，也难以复现按显示密度计算的模糊半径。保留小图遮罩和现有绘制路径。
- **风险与边界**　不得在锁定或敏感遮罩期间短暂闪出清晰图，不得混用两种缓存键或将受保护结果落盘。遮罩不能取代认证和系统内容保护。
- **验证**　核对锁定、解锁、授权过期、遮罩切换、应用内选册和不同系统版本。比较帧耗时、功耗与图片可辨识程度，视觉变化未经确认不合入。

<a id="nr-73"></a>

### 73 背景图片处理

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[BackgroundUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/BackgroundUtil.kt) · [Background.kt](app/src/main/kotlin/cn/starlight/meowra/ui/Background.kt) · [BackgroundWidgets.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/BackgroundWidgets.kt)

- **现状**　`importBackground` 保留原图并用 256 像素预览做可读性检查。`rememberBackgroundBitmap` 异步取图，`BackgroundCrop.draw` 根据裁切和视口绘制。
- **方案**　可复用 01 的普通静态 JPEG 解码或 09 的缩放，优先减少导入检查与首次展示之间的重复工作。原图继续支持重新裁剪，背景和遮罩保持在导航外统一绘制。
- **风险与边界**　不能替换为只存裁后位图。视口变化、透明度、昼夜主题和实际可见区域会影响构图与取色。图库的中心裁切不能直接套用到任意背景选区。
- **验证**　测试横竖屏、自由裁剪、重新裁剪、导入失败、应用重启、切换主题和系统壁纸。比较首次出现时间、峰值内存及可见区域与 74 取色的一致性。

<a id="nr-74"></a>

### 74 背景颜色量化

**★☆☆☆☆**　预期收益 很低　·　实现风险 较低　·　[BackgroundUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/BackgroundUtil.kt)

- **现状**　`backgroundColor` 从实际可见区域取长边 112 的样本，筛选 alpha 至少 128 的像素并转为不透明，`QuantizerCelebi` 量化到 32 色后由 Score 选一个颜色。
- **取舍依据**　单次取色最多处理 112 × 112 个像素，调用频率低。另写聚类算法还要对齐像素顺序和选色结果。保留现有 Material 取色逻辑，避免主题色发生变化。
- **风险与边界**　改变样本顺序、透明度阈值或聚类结果会使整套主题偏色。
- **验证**　比较全透明、单色、低对比、边界 alpha 与不同裁切比例的最终色值。

<a id="nr-75"></a>

### 75 液态玻璃效果

**★☆☆☆☆**　预期收益 较低　·　实现风险 高　·　[FloatingGlass.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/FloatingGlass.kt) · [MeowraBottomBar.kt](app/src/main/kotlin/cn/starlight/meowra/ui/widget/MeowraBottomBar.kt)

- **现状**　`FloatingGlass.refract` 对应折射着色效果，`MeowraBottomBar` 根据主题、系统能力、悬浮、模糊和液态玻璃偏好选择绘制路径。
- **取舍依据**　现有着色器已负责折射计算。另建 OpenGL ES 或 Vulkan 渲染路径仍需获取背景、合成图层并适配不同系统和主题。沿用现有组件，在原绘制路径内减少重复取样。
- **风险与边界**　保留 Android 13+ 的玻璃与模糊调用限制、低版本常规控件。OS4 悬浮导航关闭液态玻璃用 GlassNavigationBar，开启沿用 VerticalFloatingBar。不能更改原有偏好组合。
- **验证**　在 Material、OS3、OS4 和低版本设备比较开关组合、手势、遮罩、背景和滚动长帧。界面外观或输入区域变化时撤回方案。

<a id="nr-76"></a>

### 76 Compose 动画与绘制

**不推荐**　预期收益 极低　·　实现风险 高　·　[MeowraScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/MeowraScreen.kt) · [HomePostcardScene.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/HomePostcardScene.kt)

- **现状**　`HomePostcardScene` 根据页面可见状态和系统动画倍率决定动效，图库与浏览器也依赖 Compose 生命周期、状态和绘制层。
- **取舍依据**　页面可见性、布局和手势都由 Compose 管理。把动画进度交给 C++ 需要逐帧同步状态，仍要由 Compose 完成布局和绘制。保留现有动画与页面生命周期的联动。
- **风险与边界**　持有页面对象容易造成泄漏和跨线程访问。把简单的每帧参数更新变成两套渲染管线，可能增加同步成本。
- **验证**　验证主页不可见时停动画、系统关闭动画、主题切换、无障碍和旋转。图库应单独记录图片已就绪到首次绘制的时间，避免误判解码瓶颈。

<a id="group-77"></a>

## 77–80　系统 · 系统集成与保护详解

[返回总表](#overview)

<a id="nr-77"></a>

### 77 Root 系统壁纸读取

**★★★☆☆**　预期收益 中等　·　实现风险 中等　·　[SystemUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/SystemUtil.kt) · [BackgroundUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/BackgroundUtil.kt)

- **现状**　`captureBackgroundWallpaper` 先尝试 WallpaperManager 的系统桌面壁纸。无法得到可读预览时，才检查当前用户的系统与 HyperOS 固定来源，取可用的新静态壁纸并用 256 像素预览验证。
- **取舍依据**　用户主动导入壁纸时才会读取，只有系统接口取不到可用图片时才需要备用路径。为这一步扩展 [45](#nr-45) 的高权限进程会扩大可访问的目录范围。保留当前用户的固定来源和只读流程。
- **风险与边界**　维持功能的 Root 条件、当前用户隔离和桌面静态壁纸语义。读取失败、超时或取消时删除本次临时文件，不能替换原背景。
- **验证**　分别测系统入口成功与备用路径。验证多用户、权限拒绝、文件更新、动态壁纸、无有效源和超时。导入后仍须能重新裁剪。

<a id="nr-78"></a>

### 78 Root 状态检测

**★☆☆☆☆**　预期收益 很低　·　实现风险 较低　·　[SystemUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/SystemUtil.kt)

- **现状**　`hasRoot` 用 Mutex 合并检测并在进程内缓存结果，通过授权命令检查有效身份与退出码，等待上限 25 秒。
- **取舍依据**　并发检测已合并，后续调用可复用结果。在应用进程内调用 `getuid()` 得到的是应用自身的身份，无法代替对授权进程的检查。保留现有检测，实际操作仍需确认权限和执行结果。
- **风险与边界**　存在相关工具、历史检测成功或加载共享库均不代表当前仍有权限。额外探测可能增加授权弹窗或启动等待。
- **验证**　检查无工具、用户拒绝、超时、多处同时触发和授权撤回。普通图库不应依赖 Root，失去权限不能导致隐蔽数据被清除。

<a id="nr-79"></a>

### 79 最近任务模糊设置

**★☆☆☆☆**　预期收益 很低　·　实现风险 高　·　[SystemUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/SystemUtil.kt) · [MeowraScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/MeowraScreen.kt)

- **现状**　`MiuiRecentsBlur` 在 MIUI 或 HyperOS 且有 Root 时按设置启用。串行维护当前用户的名单，记录是否由本应用临时添加，变更前后复核，异常退出后恢复。
- **取舍依据**　修改名单仍需经过系统设置服务。C++ 无法省去变更前后的核对，另设写入入口还会让多窗口和异常退出后的恢复更复杂。继续由 `MiuiRecentsBlur` 串行管理。
- **风险与边界**　禁止清除用户预先配置的条目或覆盖其他应用的并发变更。进入后台保留需要的保护，离开保护范围时才恢复。模糊失败继续原有隐藏预览逻辑。
- **验证**　测试既有名单、初次添加、多窗口、旋转、切后台、进程终止后重启、Root 失效和外部变更。确认只移除本应用临时添加的包名。

<a id="nr-80"></a>

### 80 截图与录屏保护

**不推荐**　预期收益 极低　·　实现风险 高　·　[SystemUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/SystemUtil.kt) · [GallerySettings.kt](app/src/main/kotlin/cn/starlight/meowra/gallery/GallerySettings.kt) · [MeowraScreen.kt](app/src/main/kotlin/cn/starlight/meowra/ui/screen/MeowraScreen.kt)

- **现状**　`GallerySettings.protects` 判断保护范围，`showAlbumAccess` 根据转场实际可见性通知 `WindowProtection.enter/leave`。默认只保护私密相册，开启禁止截图录屏，关闭禁止最近任务预览。
- **取舍依据**　截图保护由系统窗口标志控制。C++ 仍需依赖页面可见性回调来决定何时启用和解除保护。保留 `WindowProtection` 和 `FLAG_SECURE`。仅隐藏最近任务预览时，API 33 及以上使用系统预览开关，旧设备在暂停时临时保护。
- **风险与边界**　相册、单图、裁剪转场可能同时可见，最后一个受保护页面离开后才能恢复。敏感与私密按任一命中。79 的模糊偏好不应削弱原截图策略。
- **验证**　按保护范围与两个开关组合验证进入、转场、旋转、后台、返回、授权过期和旧系统恢复。任何短暂暴露或普通页面持续受限都应阻止发布。

<a id="group-81"></a>

## 81–83　Hook · 宿主适配详解

[返回总表](#overview)

<a id="nr-81"></a>

### 81 Pixiv 对象特征识别

**★☆☆☆☆**　预期收益 很低　·　实现风险 高　·　[PixivArtwork.kt](app/src/main/kotlin/cn/starlight/meowra/hook/pixiv/PixivArtwork.kt) · [PixivHook.kt](app/src/main/kotlin/cn/starlight/meowra/hook/pixiv/PixivHook.kt) · [PixivSaveActivity.kt](app/src/main/kotlin/cn/starlight/meowra/hook/pixiv/PixivSaveActivity.kt)

- **现状**　`pixivSaveIndex` 定位唯一保存项。`pixivArtwork` 根据回调对象引用、作品号、页码和图片地址识别长按对象。`PixivSaveActivity` 核对调用包、开关、PID、页码及原图 URL。
- **取舍依据**　匹配依赖宿主对象之间的引用关系，迁到 C++ 仍需经 JNI 逐个访问字段。保留 Kotlin 识别，结果有歧义时维持原菜单。当前页没有合法原图地址时，由 Meowra 按 PID 和页码查询。
- **风险与边界**　避免依赖混淆类名、字段名和固定菜单下标。JNI 反复访问 Java 对象可能增加开销和宿主崩溃风险。不能让宿主持有选册、授权或图库读写能力。
- **验证**　用 PixivArtworkTest 验证改名字段、多页、预览图、冲突事件和多语言菜单。检查关闭开关、无授权、来源不符时保留安全退出路径。

<a id="nr-82"></a>

### 82 夸克菜单识别

**★☆☆☆☆**　预期收益 很低　·　实现风险 高　·　[QuarkHook.kt](app/src/main/kotlin/cn/starlight/meowra/hook/quark/QuarkHook.kt) · [PixivLookup.kt](app/src/main/kotlin/cn/starlight/meowra/browser/network/PixivLookup.kt)

- **现状**　`QuarkHook.addParseAction` 从可见菜单匹配唯一完整作品 URL 和「复制链接」图文项，添加入口，点击时重新核对 PID 与开关。
- **取舍依据**　弹窗识别只需遍历可见控件并核对作品网址。原生实现仍需逐个读取 Android 控件属性，还要把菜单修改交回界面线程。继续在 Kotlin 中严格匹配网址，点击后只向主界面传递 PID。
- **风险与边界**　不能用分享文本的模糊提取替代严格匹配，也不能改变原菜单点击回调。布局、语言变化或多个候选时应放弃插入。
- **验证**　用 PixivLinkTest 及宿主样例验证地区路径、无关站点、重定向、非作品路径、多个网址、开关变化和点击后返回目标。

<a id="nr-83"></a>

### 83 Xposed 拦截入口

**不推荐**　预期收益 极低　·　实现风险 很高　·　[MeowraHook.kt](app/src/main/kotlin/cn/starlight/meowra/hook/MeowraHook.kt) · [HookSettings.kt](app/src/main/kotlin/cn/starlight/meowra/hook/HookSettings.kt)

- **现状**　`MeowraHook.onPackageReady` 只在 Pixiv 和夸克各自主进程处理首次目标包。`onSharedPreferenceChanged` 按开关装载或撤销拦截。模块要求现代 Xposed API 101，依赖版本由版本目录管理。
- **取舍依据**　入口只在目标进程初始化和开关变化时管理拦截。引入原生入口会让两款宿主额外依赖库加载和 JNI 注册。保留现代 Xposed API，仅同步开关和菜单文案，原生库只在 Meowra 进程加载。
- **风险与边界**　宿主 ABI、类加载器、框架版本与进程生命周期均可能不同。不能因缺少 JNI 库导致宿主启动失败或对作用域外进程生效。
- **验证**　检查默认关闭、未选作用域、仅选作用域、独立切换两项、重复启停、宿主子进程和原菜单行为。既有参考版本为 Pixiv 6.208.0（71335）和夸克 10.23.5.1210（1210），不代表新版本已验证。

<a id="group-84"></a>

## 84–85　配置 · 持久化与抽取详解

[返回总表](#overview)

<a id="nr-84"></a>

### 84 配置持久化

**★☆☆☆☆**　预期收益 很低　·　实现风险 较低　·　[ConfigurationUtil.kt](app/src/main/kotlin/cn/starlight/meowra/util/ConfigurationUtil.kt) · [Configurations.kt](app/src/main/kotlin/cn/starlight/meowra/ui/Configurations.kt)

- **现状**　`readConfigurations` 与 `writeConfigurations` 把配置和启用 ID 序列化到 SharedPreferences 的 `image_configurations`。读取时兼容旧 `activeId`，校验 ID、地址、权重和返回类型。
- **方案**　保持 Kotlin 数据模型和现有持久化。若大量配置确实导致延迟，先测序列化、磁盘提交和状态更新，再评估减少重复写。不要因 27 试用原生 JSON 就迁移这类小数据。
- **风险与边界**　显式空启用列表表示全部停用，不能和旧字段缺失混淆。首个配置自动启用，后续新增保留原选择。保持数量、JSON 键和禁用缓存偏好。
- **验证**　用旧版配置、空列表、全部停用、重复 ID、非法 URL、权重和数量边界做读写往返。重启后顺序、启用项和测试行为保持一致。

<a id="nr-85"></a>

### 85 权重随机抽取

**不推荐**　预期收益 极低　·　实现风险 较低　·　[Configurations.kt](app/src/main/kotlin/cn/starlight/meowra/ui/Configurations.kt)

- **现状**　`ConfigurationState` 在配置状态变化时计算启用项与 Long 总权重。`pickEnabled` 对空列表或单项直接返回，其余从总权重范围取随机数后按顺序扣减。
- **取舍依据**　每次打开或刷新只抽取一次，总权重已提前算好。把权重列表传给 JNI 仍需遍历，若另存副本还要同步配置变更。保留 Kotlin 的累计权重抽取和空列表、单项处理。
- **风险与边界**　改变整数边界、重复抽取或纳入停用项会改变概率或随机接口访问次数。每个权重范围 1–100，默认 100。
- **验证**　测试空列表、单项、停用、编辑权重和极端比例。用确定的边界抽样值核对区间归属。首次打开和每次刷新各抽一次，配置测试不随机抽取。

<a id="checks"></a>

## 回归检查与交付条件

### 现有测试可以复用的部分

让新旧路径读取同一组输入，分别核对结果和副作用。单元测试和跑分资料分别保留在本机的 `app/src/test/` 和 `benchmark/`，不纳入 Git。

| 范围 | 本地测试入口 | 已有用例涉及的行为 |
| :--- | :--- | :--- |
| 01、02 | `GalleryDecodeQueueTest` | 共享解码与预热恢复、最后一个订阅者取消、同键重入、限制让行与可见项保留名额 |
| 01–04 | `ThumbCheck.kt`、`JpegHarness.cpp` | 真机逐图与滚动对照、原图面积采样复核、渐进扫描与并发预算、截断、取消、分配失败和重入 |
| 27、28、30 | `GalleryAlbumTest` | 原列表复用、置顶和未排序项的稳定顺序、随机浏览分区与恢复顺序 |
| 32、34、35、37、38 | `GalleryFingerprintsTest` | 大小索引增量更新、同批去重、受保护文件明文比对、视频筛选、跨缓冲区与取消 |
| 34、39 | `GalleryZipTest` | 原字节和顺序、同名处理、图片视频混合导出、取消后停止读取 |
| 24–26、42、51 | `GalleryVideoFileTest` | 随机读取、跨块与短末块、双缓冲复用、填充失败和关闭时清理。播放器与抽帧需真机另测 |
| 22、32、48 | `StorageUsageTest` | 统计口径、目录缺失、清理时保护近期传输和受管理目录、跳过指向缓存外的链接 |
| 61、63、64、71 | `BrowserHistoryTest` | 保存模式、图片类型、重定向、按页截断、后台快照恢复、清理与顺序 |
| 65–71 | `BrowserNetworkTest` | 预读和取消、解压后大小限制、缓存隔离、重定向、请求头和避免重复请求 |
| 66–68、84 | `ConfigurationUrlTest` | 配置与 JSON 链接转义、缺省协议、非法地址和原图地址限制 |
| 67、68、82 | `PixivLinkTest` | 作品路径、站点限制、作品号校验以及文本入口和网址入口的区别 |
| 81 | `PixivArtworkTest` | 菜单顺序和资源变化、被按下的页、预览与原图、歧义拒绝 |

### 仍需补齐的验证

- **图库冷加载**　01–04 的同机对照和异常输入见[验收记录](#thumb-review)。后续沿用相同视口、轨迹与[性能对照](#measurement)，补测低内存设备、旧版 Android、广色域原图、旋转和长时间往返。
- **缓存与隐私**　在预取、压缩、写盘、分享和播放过程中切换保护标记、让授权过期或删除文件。检查界面、应用缓存、临时文件、分享 URI 和日志。核对普通、敏感、私密相册与隐蔽位置的组合，确保不能从旧任务取回失效内容。
- **存储与恢复**　只在隔离测试副本上模拟磁盘满、读取短缺、授权中断和进程退出。分别在写新文件后、提交索引后、清理来源前重启。核对明文内容、相册顺序、位置设置与日志恢复，确认重复恢复不会覆盖唯一可用副本。旧版数据须可继续读写。
- **归档与历史**　为 56–59 建立脱敏的真实 WebView 归档样本，包含不同换行、折行、多个候选资源、相对地址、内嵌图片和损坏内容。记录旧版选择的资源、原始字节和失败行为。另测历史容量恰好跨页的边界，重看与另存不得补发网络请求。
- **原生可靠性**　对实际引入的解码器、解析器和文件协议测试非法长度、截断、异常偏移、内存分配失败、并发关闭及反复取消。用可用的内存检查工具排查越界、释放后使用和泄漏。最低支持版本、主力真机、不同 ABI、低内存和 16 KiB 页设备分别记录结果。
- **界面和系统**　对涉及的页面比对手势、旋转、切后台、系统栏、夜间主题和不同 Android 版本的保护行为。涉及 Hook 时另测宿主版本、作用域、动态开关和未命中原菜单的情况。纯图库改造无需修改宿主加载逻辑。

### 何时采用，何时回退

1. 每轮只改变一个可解释的因素，先记录原实现。以用户可见的等待和空白比例为主，结合内存、长帧、功耗与包体判断。没有稳定收益时保留更简单的现有路径。
2. 画质、原文件、旧数据兼容、授权边界、异常恢复任一项不符合预期，暂停采用该方案。只在输入仍可信、调用可安全重试且没有副作用时回退旧路径。认证失败、主动取消和写入结果不确定分别按原有语义处理。
3. 第一轮保持原文件、索引和缓存格式可用，让旧版路径能直接接手。若未来确需改格式，先单独评审兼容读写、迁移中断及降级方案，不能附带在性能改造里发布。

<a id="record"></a>

## 后续记录

初评基于 Meowra 1.9.0（10013，`9f2a2b0`），复评基于 2.0.0-dev（10014，`11cbca0` 之后的工作树）。文中的计算示例仅估算工作量。

| 编号 | 基线与验证记录 | 下一步 | 决策依据 |
| :--- | :--- | :--- | :--- |
| 01–04 | 初版对照 `11cbca0`。本轮以 `c8404a2` 为基线，见[普通相册验收](#thumb-review) | 后续关注极快滑动时的大图、系统解码退出和跨设备内存表现 | 共享和内部存储共 18 对冷测，空白时间与未出图比例均下降 |
| 05 | 同机已测 864 次详情位图请求，未见稳定提速 | 单独测点击到首帧、清晰图和放大图 | 确认详情解码、相邻页预加载和位图复用各自开销 |
| 14、15、17、22 | 与 `501e06c` 的[图库编码与缓存验收](#cache-review) | 继续跟踪低内存机型、不同系统编解码器与长时间回滑 | 保持原格式、质量、缓存键及容量，按前台出图和后台开销分别验收 |
| 40–48 | [RootAccess 隔离验收与性能对照](#root-review) | 后续补不同 Root 管理器、旧系统和 32 位真机 | 600 张隔离样本、视频、迁移与转换六轮对照，另测故障恢复和连续读取 |
| 其他待评估项 | 已记录建议，未排期 | 按对应场景复现后决定是否试验 | 以每项的风险边界和验证结果为准 |

记录试验日期、编号与名称、对照版本、设备、输入与缓存状态、样本量、性能、兼容性和采用决定。只写脱敏信息。

<a id="thumb-review"></a>

### 2027-01-01　01–04 普通相册缩略图验收

同一台 2510DRK44C（Android 17，ARM64），隔离 Release 包内对照 `c8404a2` 的缩略图实现与本轮实现。只在手机上使用同一相册副本的 605 张图片，其中实际 JPEG 447 张、PNG 98 张、WebP 60 张。每次新进程、空缩略图缓存，保留系统文件页缓存。四列、目标 290 像素、视口 1156×2510、120 Hz，四路普通预览。每种场景六对，交替先后。下表为各列中位数，每段有 476 次新入屏，P95 只统计离屏前出图的格子。

| 位置与速度 | 空白时间占比 | 离屏前未出图比例 | 可见等待 P95 | 峰值 PSS | 进程 CPU 时间 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 共享 200 张/s | 60.33% → 48.66% | 52.52% → 37.08% | 125.2 → 116.5 ms | 338.6 → 342.1 MiB | 32.84 → 33.54 s |
| 共享 100 张/s | 30.57% → 22.30% | 18.28% → 7.77% | 200.6 → 212.9 ms | 350.4 → 362.4 MiB | 39.62 → 39.37 s |
| 内部 200 张/s | 60.93% → 49.31% | 53.26% → 38.55% | 128.8 → 112.4 ms | 351.3 → 348.9 MiB | 32.68 → 33.50 s |

18 对的两项主要指标都降低。按表中顺序，同轮空白时间占比的降幅中位数为 11.78、7.85、12.12 个百分点，未出图比例的降幅中位数为 15.23、10.19、14.81 个百分点。共享存储 200 张/s 时，离屏仍未开始解码的格子由 238.5 降至 167，突然反向时的空白占比由 37.11% 降至 24.65%。

快滑优先短任务有取舍。共享存储 100 张/s 时，100 ms 内出图的格子由 312 增至 350，但已出图格子的等待 P95 增加约 12 ms。200 张/s 时，64 张需 1/8 档采样的大图中，及时显示数量中位数由 28 降至 24.5。三组 CPU 与峰值 PSS 的中位数均未触发 10% 或 PSS 多 16 MiB 的风险线，单轮峰值有波动。首屏 90% 出图时间没有一致改善。

- **01、03**　相同输入逐张交替顺序，六轮共同命中的 86 张每轮合计 2181 → 2142 ms，五轮更快。全部 358 张共同命中图按原图像素数与采样比例估算，逐张各解一次可省去至少 289 MiB 的中间位图分配，未扣除行缓冲，不能据此推断进程峰值下降。相比旧版，单图 RGB 平均绝对差中位数 0.0011/255，最差 0.131/255。
- **02**　每种路径三轮，每轮取消 32 次，在原生解码准备好目标位图后发出请求。顺序 JPEG 取消到任务退出的 P95 由 0.611 降到 0.381 ms，新增渐进路径为 0.268 ms。没有系统重解、半图缓存或共享订阅者误取消。系统解码仍可能阻塞退出。共享 200 张/s 下，包含系统解码的每轮等待取消 P95 中位数从 102 增至 237 ms，其他两组约为 60 → 61 ms 和 161 → 149 ms。
- **04**　检出 34 张渐进式 JPEG，其中 12 张满足限制，实图为 7–9 次扫描、4:2:0。逐轮合计 153.1 → 132.1 ms，六轮均更快。其余继续系统解码。原生覆盖由 358 增至 370 张，未丢失原有命中。合成测试中两个较大渐进任务同时持有预算时第三个被拒，前两项退出后可重入。
- **画质**　370 张逐图对照的尺寸、透明度和色彩空间一致。与系统缩略图相比有 256 张触发 RGB 平均绝对差高于 3/255 或 PSNR 低于 30 dB 的复核条件。逐图用全尺寸解码后按覆盖面积加权的采样点复核，这 256 张里有 203 张原生误差更低。新增 12 张中有 10 张误差更低，另两张最多高 0.18/255。没有做人工盲评。
- **全册与恢复**　605 张逐张各解一次，六对耗时均降低，中位数 17.16 → 16.98 s，单图 P95 为 97.8 → 99.5 ms。首轮 PSS 峰值增加 18.8 MiB，保留该轮并复测，六轮峰值中位数 86.1 → 72.5 MiB，RSS 高水位 234.7 → 234.3 MiB。单次热缓存快滑两版均无空白。各连续往返八圈，采样峰值 453.9 → 454.7 MiB，结束时 182.0 → 206.7 MiB，两版结束时各 203 个文件描述符。短测无法排除长期泄漏。
- **兼容性与安全**　四种 ABI 的 Debug 打包、86 个本地单测和 52 个合成文件的真机检查通过。ARM64 上 386 个原生用例中，179 个有效输出的标量、NEON 和不横裁版本校验值一致，另有 180 次取消。对 48 个分配序号注入失败，10 次触发拒绝，每轮均能重新解码并归还预算。带 HWASan 的解码器和 libjpeg 复测结果一致。正式测量未见崩溃、ANR、内存不足、有效图片失败或停稳后缺图。仅在此台 ARM64 设备实测，未直接读取私密或隐蔽图库。

### 2027-01-01　11、12、27、28、30、31、35 验收

以 `ffa2cb0` 为基线，同一台 2510DRK44C（Android 17，ARM64）使用隔离 Release 包。此处 A 指改动前，D 指七项改动后，按 AD、DA、DA、AD、AD、DA 轮换。每次新起进程，不清系统文件页缓存。下表为六对结果的两列中位数。结论只适用于本轮所测任务，不代表整页首帧或滚动速度。

| 编号 | 验收内容 | 旧版 → 新版 | 兼容性与边界 |
| :--- | :--- | :--- | :--- |
| 11 | 20 张普通编辑图读头 | 2.33 → 1.58 ms | 20 张历史图打开 60 → 24 次，完整解码 324.27 → 307.75 ms，像素解码仍占主要时间 |
| 12 | 17 张方向样图解码 | 1.75 → 1.36 ms | 8 种方向、两种字节序。63 次直接对照，另有 180 次损坏元数据与安全参考图的像素核对 |
| 27 | 万项索引含逐文件严格校验 | 261.89 → 165.88 ms | 共享目录 600 项 68.65 → 32.95 ms。使用合成索引与占位文件，路径和属性检查保留 |
| 28 | 万项原子写入，含同步和替换 | 50.41 → 22.72 ms | 新旧字节相同，验证旧封面、密文标记、原始摘要、截断、写入中断与符号链接 |
| 30 | 万张混合置顶重排 | 2.36 → 1.03 ms | 仅改相册名 1.28 → 0.14 ms，存储顺序不变 |
| 31 | 万项列表连续 20 次查询 | 65.79 → 48.50 ms | 数字查询 2.71 → 0.61 ms，核对 Unicode 匹配及顺序 |
| 35 | 实图 600 张全册查重 | 10.43 → 5.43 ms | 实图无同大小候选。另测约 48 MiB 同大小文件 38.69 → 22.07 ms，验证 32 组重复、未读项和取消 |

整套任务的 CPU 用时 2188.50 → 1671.50 ms，采样峰值 PSS 284.9 → 124.7 MiB。单轮结束 PSS 由 109.8 升至 123.7 MiB，同期 GC 次数中位数由 1 降至 0。另各连续执行 5 遍，新版文件描述符从 176 回落至 175 后保持不变，最后一遍结束 PSS 为 61.4 MiB，旧版为 93.1 MiB。6,496 个文件名与原规则的判定一致。600 张实图与旧基线的原生命中集合、尺寸、透明度、色彩空间及图像误差统计一致。中间版测试时，异常 EXIF 触发过内存耗尽。改为有界读取后，最终版通过同批异常输入、加密样本及多轮对照。未直接操作真实私密或隐蔽图库，未做跨设备与长时间压力测试。

<a id="cache-review"></a>

### 2027-01-02　14、15、17、22 编码、格式与缓存验收

对照 `501e06c`，机型 2510DRK44C，SM8750，Android 17，ARM64 独立 Release 测试包。两批取同一普通相册的 600 张，均为 1,114,110,510 字节，索引声明 450 张 JPEG、98 张 PNG、52 张 WebP。7 张声明为 JPEG 的文件实际为 WebP。快滑按调度器收到的格式分组。以下状态只覆盖表中验收范围。

| 编号 | 验收范围 | 旧版 → 新版 | 适用条件 |
| :--- | --- | --- | --- |
| 14 | 同一批 520 张不透明位图，系统 JPEG 质量 95，六对独立编码 | 耗时 625.71 → 588.68 ms，线程 CPU 620.35 → 583.55 ms，均有 5/6 对下降。ART 累计分配 66.52 → 22.29 MiB | 每对逐张输出字节一致，80 张有透明通道的位图不进入 JPEG 组。编码数据不含解码、排队与落盘 |
| 15 | 无需变换的 PNG 编辑副本，另核对需绘制的输入 | 13 个符合条件的输入各编辑一次，合计省去 23.00 MiB 中间像素。23 对符合条件的绘制时间中位数 1.331 → 不足 0.001 ms | 36 对 PNG 输出字节一致。可复用组全程仅 12/23 对更快，未证明整次保存或全部 PNG 解码稳定提速 |
| 17 | 普通相册中不超过 128 KiB 的 WebP，首次进入后 100 ms 内出图 | 共享 200 张/s 时每轮 6 张中位数 1 → 3.5 张，6/6 对增加。内部 200 张/s 为 2 → 3 张，共享 100 张/s 为 4 → 5.5 张，两者均 5/6 对增加 | 同批共享快滑全部 47 张 WebP 为 16 → 17 张，收益集中于小图。系统保留有损、无损、透明及动画首帧语义 |
| 22 | 六对独立进程，每轮乱序查找、读取并写回同一批 600 张缓存 | 查找与读取 31.72 → 29.30 ms，含写回 129.69 → 117.62 ms，均 5/6 对降低 | 每轮 29,272,428 字节，同一对的 CRC 一致。位图解码另计，原有缓存可直接读取 |

首轮 79 组中一次失焦，保留无效记录并补测该组。固定限速的共享快滑 JPEG 排队 P95 达 644.10 ms，整轮额外解码中位数 44 次。加入积压追赶后复测 55 组，分别降至 337.66 ms、5 次，同批旧版为 259.67 ms、4.5 次。两次改造的独立批次不拼成一个对照。

**整体滚动仍有局限。** 最终版共享 200 张/s、共享 100 张/s、内部 200 张/s 的空白时间分别为 52.40% → 52.42%、25.24% → 24.67%、52.11% → 52.90%，均未达到稳定改善门槛。共享 200 张/s 反向空白减少，随后回滑空白从 10.99% 升至 13.06%。三组峰值 PSS 中位数为 348 → 325、358 → 356、356 → 315 MiB，结束 PSS 为 190 → 304、179 → 350、203 → 309 MiB，同期 GC 次数有所减少。另各连续往返 8 圈，峰值 444.7 → 443.1 MiB，结束 188.5 → 199.1 MiB，文件描述符均为 203。短测无法判断长期内存趋势。

两批均未出现有效图片加载失败、内存不足或停稳后缺图。最终包另通过 334 组像素、透明度、色彩空间与压缩字节对照，42 次打开前取消，192 次并发写入与清理、迁移失效、删除、敏感和私密状态切换、原文件变化、短读、符号链接、容量与淘汰顺序检查。隐私切换使用隔离样本。未覆盖 Android 8.0 真机及其他芯片。

<a id="root-review"></a>

### 2027-01-02 · 隐蔽图库隔离验收

四种 ABI 的 Debug 打包和 89 个单元测试通过。两个 32 位版本均使用 `pread64`，两个 64 位版本的 ELF 段按 16 KiB 对齐。2510DRK44C（Android 17，ARM64）使用独立包名、随机受限目录和测试密钥别名，通过已授权的 ADB Shell 启动测试进程，文件操作仍由 `su` 启动独立辅助程序。测试使用合成数据，未访问正式图库。

- **读写与权限**　验证 1、31、32、33 项批读及会话数量，跨 2 GiB 定位、短尾块、截断、提前退出、目录替换、硬链接、符号链接、权限异常、同名竞争和过期暂存。注入短写、空间不足、同步失败和发布确认丢失，核对旧文件与清理结果。
- **会话与分批**　模拟授权拒绝、启动不兼容、握手截断、请求号错误和超时。视频闲置 26.5 秒后能跨块读取尾部。确认 33 项迁入分两批，64 MiB 加 1 字节的大文件单独迁入，空文件能原样迁移。旧授权路径和新路径可互读，实际占用统计一致。
- **迁移与转换**　验证私密开关、双向跨私密移动、加密视频与密文原样迁移。分别在首个新文件发布、目标索引提交、位置偏好提交、转换首项发布、转换索引提交、源索引清理后强制终止测试进程。重新启动后核对内容及日志，回滚保留被换成同名同内容但不同 inode 的文件。
- **取消与竞争**　首字节前、读取 333,333 字节后、最后一字节前取消，分别用 0.30、1.04、0.53 ms 退出批读。检查 32 位存在性掩码的最高位、缺失与权限异常。读取索引后若目标被另一会话换入，拒绝原会话的覆盖或删除。

**六轮性能对照**　KernelSU 3.0.1。v1.9.0（`9f2a2b0`）与本轮隔离 Release 包的摘要前缀分别为 `e525f098739a`、`e1a74dc73a16`。同一清单（`718fcbafdde1`）含 600 张合成 JPEG 和一段 20 秒视频。每轮重启调用进程，按 AB、BA、BA、AB、AB、BA 交替。未清除系统页缓存。以下取六轮中位数，P95 先在轮内计算。实测限于隐蔽图库操作，不含用户手动认证、普通图库滚动和界面绘制。

| 编号 | 测量项目 | v1.9.0 → 本轮 |
| :--- | :--- | ---: |
| 40 | 首张完整读取并校验 / 连读 8 张单张 P95 | 143.7 → 24.1 ms / 229.6 → 23.9 ms |
| 41 | 同步写入并发布 12,568,504 字节 | 270.5 → 45.5 ms |
| 42 | 取视频首帧 / 48 次定位单次 P95 | 157.2 → 61.0 ms / 10.48 → 0.82 ms |
| 43 | 600 张批读并核验 | 16,950.4 → 179.0 ms |
| 44 | 600 张属性检查 / SHA-256 | 10,222.4 → 20.1 ms / 13,633.1 → 144.0 ms |
| 45 | 整套任务启动 su / 5 次单字节读取后退出 | 203 → 46.5 次 / 270.5 → 59.7 ms |
| 46 | 8 张迁入 / 迁出 | 1,640.0 → 136.4 ms / 2,186.0 → 87.0 ms |
| 47 | 8 张开启私密 / 关闭私密 | 4,117.4 → 195.4 ms / 4,137.2 → 188.6 ms |
| 47 | 4 张跨私密边界往返 | 5,557.7 → 207.5 ms |
| 48 | 检查目录和暂存 / 删除 34 项 | 101.1 → 11.9 ms / 412.6 → 20.1 ms |

21 个计时段合计 63.95 → 1.73 秒。调用进程 CPU 用时 879.5 → 436.5 ms，ART 分配 42.24 → 34.88 MiB，计时内 GC 1.5 → 2 次。每轮进程 RSS 峰值 147.5 → 146.6 MiB，段末最高 PSS 73.5 → 69.2 MiB，全部轮次的 PSS 最高观测值 74.0 → 84.5 MiB。另对 32 个文件单独测 Root 命令，输出定向到空设备，CPU 用时 720.75 → 6.45 ms，最大 RSS 3.00 → 2.92 MiB。

两版共 12 轮，内容、像素、帧、顺序与摘要核对通过，无意外回退或残留辅助进程。两版 48 次视频定位均传回 24,627,128 字节。批量开启私密时首个新文件发布等待 527.5 → 45.7 ms，转换全程启动 su 30 → 1 次。另在单条会话连续打开 1,024 次，每次随机读 4 KiB 并比对，五次采样均为 7 个描述符，RSS 2,656 → 2,656 KiB。未覆盖其他 Root 管理器、旧系统及 32 位真机。

## 状态规则

「状态」列只填一个当前状态。「备注」列留作补充说明。实现细节与取舍依据写在对应编号的[逐项说明](#details)中，实测数据写在[后续记录](#record)。「不考虑」仅针对该项 C++ 改造，保留现有功能。这些条目的原方案、推荐程度和预期收益仅供回顾。

| 颜色 | 状态 | 判定依据 |
| :--- | :--- | :--- |
| 蓝色 | <span style="color: #26B8D4">已实现</span> | 已确认功能完整实现，在预期场景下可以正常使用。性能仍可继续优化。 |
| 绿色 | <span style="color: lime">完美实现</span> | 满足「已实现」，并经多轮[性能评估](#measurement)确认目标场景的性能已优化至极佳状态，画质、稳定性和安全性均符合要求。 |
| 黄色 | <span style="color: yellow">施工中</span> | 已接入部分功能且可以运行，仍有功能缺失或实际效果尚未达到完整预期，正在继续完善。 |
| 红色 | <span style="color: red">不考虑</span> | 评估后认为实现难度极高、对实际场景没有帮助或预期收益过小，决定不着手实现。 |
| 橙色 | <span style="color: orange">不可用</span> | 已完成实现，但验证发现无法正常运行、没有实际收益、性能反而下降或副作用超出可接受范围，撤销该方案。 |
| 灰色 | <span style="color: gray">放弃</span> | 已尝试实现，但未能完成，决定停止开发。 |
| 无 | 留空 | 暂时没看。「状态」列保持空白。 |

[返回总表](#overview) · [回到性能评估方法](#measurement) · [回到逐项说明](#details)
