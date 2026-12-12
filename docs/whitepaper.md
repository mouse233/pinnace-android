# Pinnace for Android — 项目白皮书与工程实施规范

> 文档版本：1.0 · 2026-12-07  
> 仓库建议名称：`pinnace-android`  
> 项目性质：非官方、原生 Android 客户端  
> 目标：与未经修改的 PinnaceHost 互操作  
> 本文同时作为 Coding Agent 的实施约束。MUST 为强制要求，SHOULD 为推荐要求，MAY 为可选项。
>
> **状态说明**：本白皮书为项目初期的设计与工程规范。当前实际实现范围、架构现状与验证状态请参阅 [README.md](../README.md)、[architecture.md](architecture.md) 与 [release.md](release.md)。

## 1. 产品定位

Pinnace for Android 是面向 Android 手机、平板和折叠屏的 macOS 远程桌面客户端。复用开源 PinnaceHost 的 Rust 协议核心，实现低延迟、硬件解码、经过认证的远程访问；界面遵循 Android 原生交互和 Material Design 3 Expressive，而不是复制 iOS 的 Liquid Glass。

上游：https://github.com/hiouttime/PinnaceHost  
官方网站：https://pinnace.app/

核心原则：

- **Native first**：Kotlin、Jetpack Compose、Material 3 Expressive、Android 系统媒体与输入 API。
- **Protocol first**：使用上游 Pinnace Protocol v1 和 Rust Core，不发明另一套 wire protocol，不使用 VNC/RDP/WebRTC 替代 Pinnace 协议。
- **Direct connection first**：MVP 仅允许用户显式输入 IP 地址直连；后续由产品负责人明确授权的 WireGuard、Tailscale 与 Cloudflare 路由按 ADR 单独实现。它们都不使用 `VpnService`、不占用系统 VPN 槽位，也不经过开发者运营的中继或账号。
- **Low latency first**：实时画面直接进入硬件解码 Surface；优先保证交互延迟与稳定性，而不是追求所有高级功能。
- **Privacy first**：无账号体系、无广告、无遥测、无开发者中继；所有网络活动与用户配置的主机、必要的会话操作有关。
- **Tablet first, not tablet only**：充分利用横屏和平板空间，同时提供手机竖屏布局；不能锁定单一方向或假设固定屏幕比例。

> **扩展状态（2026-12-12）**：本仓库在 MVP 之后实现了三条扩展路由：
>
> - **WireGuard**：内嵌用户态隧道（wireguard-go + gVisor），不使用 `VpnService`、系统 TUN、Root
>   或系统路由，详见 [ADR 0005](adr/0005-embedded-wireguard.md)。
> - **Tailscale**：复用上游 Rust `tailnet` 模块的客户端角色，通过 `Tailnet.join` 把一条 way
>   加入现有 `PathGroup`；不使用 `VpnService`，不占用系统 VPN 槽位。
> - **Cloudflare**：在 Kotlin 中实现 OAuth/PKCE、D1 信箱与 TURN 凭据消费，ICE 由上游
>   `IceAgent` 完成；使用用户自己的 Cloudflare 账号，不经过 Pinnace 服务。
>
> 三条路由都不修改 Rust Core 的协议、QUIC/TLS、host key pinning、配对或 admission。实现细节与
> 未验证项见 [ADR 0006](adr/0006-remote-routes.md) 与 [release.md](release.md)。

## 2. MVP 范围与非目标

| 功能 | MVP 要求 |
|---|---|
| 主机管理 | 手动添加 IPv4/IPv6、端口、显示名称；保存、编辑、删除；同一主机可配置多个 IP |
| 配对与身份 | 按上游协议完成首次配对、Host 要求的密码认证、固定对端身份、可信设备重连 |
| 网络 | 上游直连 QUIC 与 TLS/TCP 回退；多个已保存地址的尝试与取消；连接诊断 |
| 远程画面 | HEVC 优先、H.264 兼容（均由真实硬件与 Host 能力协商）；SDR；硬件解码与 SurfaceView |
| 输入 | 直接触摸、拖动、双指滚动、右键、实体鼠标和键盘、原生 IME 基本文本输入 |
| 音频 | 支持协议实际协商出的可用编码；音频开关；低延迟播放 |
| 显示 | 按协议请求适合当前远程 viewport 的尺寸；旋转、缩放、letterbox 坐标正确 |
| 会话 | 连接、断开、错误提示、网络中断恢复、资源回收、控制权状态 |
| 设置 | 主题、主机连接参数、帧率/码率上限（上游支持时）、音频、基础诊断 |
| UI | 设备首页、添加设备、编辑设备、配对、远程会话、全局设置 |

以下功能明确不属于 MVP，不得作为占位按钮或假实现对外展示：

- 内置 `VpnService`、系统级 TUN、Root、系统路由、自动端口映射，以及任何开发者运营的中继或账号。
- WireGuard、Tailscale 与 Cloudflare **不在原始 MVP 内**；三者都已由产品负责人在 MVP 后明确授权，
  分别按 [ADR 0005](adr/0005-embedded-wireguard.md) 与 [ADR 0006](adr/0006-remote-routes.md)
  实现。它们只承载 Pinnace 自身流量，可与其他系统 VPN 共存。
- mDNS / NSD 自动发现、任意网段扫描；以后可作为独立发现模块加入。
- Conversations（结构化 Agent/终端会话）、跨设备全局搜索、账号同步、iCloud 自动信任。
- 原生 Mac Dock、窗口缩略图列表、菜单栏、Touch Bar、摄像头回传、远程解锁快捷功能、HDR、4:4:4、高级自适应质量 UI。
- 云服务、订阅、收费、后台常驻网络服务、Root、系统级输入注入、文件传输（除非上游明确支持并另行立项）。

注：基础协议必须正确处理 Host 自发发送的合法消息。未实现的功能应按规范忽略、拒绝或协商关闭，而不是使会话崩溃。输入、音频与分辨率的实际支持以固定上游 commit 为准。

## 3. 技术栈与版本政策

以 2026-12-07 的最新稳定 Android SDK 为基准。不得采用 alpha、beta、RC 或动态版本号来追新；不得因 Gradle 配置问题擅自降低目标 SDK。

| 层级 | 初始选型 |
|---|---|
| Android SDK | Android 17 / API 37；`compileSdk = 37`，`targetSdk = 37` |
| 最低版本 | `minSdk = 31`（Android 12），项目暂定兼容基线 |
| AGP | 优先验证 9.5.3；若 Kotlin/Gradle 组合不兼容，使用官方兼容矩阵允许的最新稳定组合（例如 9.4.1），记录原因 |
| Gradle | Wrapper，使用所选 AGP 官方要求的稳定版本，禁止凭猜测写死 |
| Kotlin | 优先 2.5.0；AGP 9 Built-in Kotlin，Compose compiler plugin 与有效 KGP 对齐；如不兼容，选择已验证的最新稳定组合 |
| JDK | 优先 JDK 25 LTS；构建兼容性有问题时用 AGP 支持的 JDK 17/21；Java/Kotlin 字节码目标统一为 17 |
| Compose | BOM `2026.12.00` 为初始版本；Material 3 Expressive 使用稳定 `androidx.compose.material3:material3` API；BOM 未覆盖的依赖独立锁定 |
| 大屏 | AndroidX WindowSizeClass、Material 3 Adaptive；优先稳定 API |
| 导航 | Navigation 3 稳定版本；仅在构建兼容性有明确阻碍时记录替代方案 |
| 并发 | Kotlin Coroutines、Flow / StateFlow，结构化并发 |
| 状态与架构 | ViewModel + UDF，repository 和 session controller；构造器注入，避免为了 MVP 引入大型 DI 框架 |
| Rust | rustup 最新稳定版，完成实际构建后在 rust-toolchain.toml 固定精确版本；遵从上游 edition/MSRV |
| NDK | r30 LTS `30.0.16248370`；cargo-ndk 固定已验证版本 |
| 跨语言 | 上游 `pinnace-ffi`、UniFFI Kotlin binding；UniFFI CLI/runtime 版本必须和上游 crate 一致；按生成代码实际要求引入 Android 兼容 JNA 等依赖 |
| 视频 | MediaCodec 异步解码 + SurfaceView，AndroidView 仅作为 Compose 中必要的 Surface 容器 |
| 音频 | AudioTrack；MediaCodec 或有明确许可证、可复现构建的 libopus / AAC-ELD 解码实现（按 Host 实际能力决定） |
| 输入 | MotionEvent / KeyEvent / InputConnection |
| 数据 | DataStore（偏好）+ Room（主机与地址等关系数据，如确有需要）；Android Keystore（密钥加密保护） |
| 测试 | JUnit、Compose UI Test、Android instrumentation、Rust cargo test；Perfetto、adb、真实设备验证 |

版本实施规则：

1. 在 `gradle/libs.versions.toml`、Gradle Wrapper、`rust-toolchain.toml`、上游 submodule 和适用的锁文件中固定真实可解析版本。不得提交 `+` 或 `latest.release`。
2. AGP 自带 Kotlin 与额外 Compose compiler plugin 的版本必须实际核对，不应用旧 `org.jetbrains.kotlin.android` 插件，避免双重 Kotlin 配置。
3. Agent 必须先查看官方 AGP/KGP/Gradle 兼容矩阵，并实际运行 Gradle Sync、assemble 与测试。上述版本是初始目标而非已通过构建的保证。若 Material 3 Expressive 的个别效果只有实验 API，使用稳定 M3 组件替代，不强行采用预览依赖。
4. 上游 Rust 依赖及 vendor patches 整体保留，不能擅自升级 Quinn、Rustls、Tokio、UniFFI 等导致协议漂移。若交叉编译需要调整，用最小可追踪 patch，并写 ADR。
5. ABI：`arm64-v8a` 为正式目标；`x86_64` 为模拟器/测试目标。暂不支持 32 位 ABI。检查全部 `.so` 及 APK ZIP 对齐满足 16 KB page size；包括 FFI/JNA/音频库。
6. 不依赖 Google Play Services；无需 GMS、Root 或厂商专有 SDK。

## 4. 仓库结构与边界

建议以可维护的适度模块化为起点（可以先将 feature 放在 app 的独立 package，不强求空 Gradle 模块）。

```text
pinnace-android/
├── app/                      # Compose UI, navigation, lifecycle, DI composition root
├── core/
│   ├── protocol/             # Kotlin adapter, generated bindings 的唯一入口
│   ├── connection/           # 地址、路由提供者、连接竞速、错误分类
│   ├── session/              # 状态机、配对、会话生命周期、控制权
│   ├── media/                # NAL parser、video decoder、audio playback
│   ├── input/                # 坐标、手势、KeySym、IME
│   └── data/                 # repositories、local storage、secure secrets
├── native/
│   ├── PinnaceHost/          # Git submodule，锁定 upstream commit
│   └── patches/              # 必要 Android 适配（如有）
├── scripts/                  # build-native、generate-bindings、verify-native
├── docs/
│   ├── architecture.md
│   ├── protocol-compatibility.md
│   ├── whitepaper.md
│   ├── adr/
│   └── testing.md
├── gradle/libs.versions.toml
├── rust-toolchain.toml
├── README.md
├── LICENSE
├── NOTICE                     # 如果上游要求
└── .github/workflows/
```

依赖方向：UI → session/domain → connection/protocol/media/input → platform adapter。UI 不直接操作 Rust Connection、MediaCodec 或密钥文件。Rust 负责上游已有 wire/crypto/transport/codec；Kotlin 负责业务流程、Android 生命周期、媒体和输入。不要建立第二套 CBOR 序列化、TLS 客户端、QUIC 实现。

### 4.1 Upstream 集成

- 首次工作记录 Host release、Git commit、协议版本、Rust toolchain、生成绑定版本；用 `git submodule` 固定上游。禁止从每次构建的最新 `main` 下载源码。
- 先读 `Protocol/v1.md`、`Core/README.md`、`Core/ffi/`、Host Trust/Relay/Session 实现和 `Protocol/vectors/v1.json`。协议规范优先；发现实现与规范不一致时记录并验证，不能盲目假设。
- 编译 workspace 中实际 FFI crate，生成 Kotlin bindings，再通过 Gradle task 按 ABI 构建/打包 `.so`。以真实 crate 名称、导出类型和生成代码为准，不能手写假 FFI API。生成物不得人工修改。
- 上游将 tailnet/ICE 无条件编入 Rust crate；远程路由功能使用这些 FFI，但不请求 VPN 权限、不建立 `VpnService`。只有实际调用与真机验证过的能力才能出现在 UI 中；未验证的路径不得显示为可用。
- 不修改官方 Host 作为连接成功的前提。上游修复若必要，应提交单独 patch/issue；保留 stock Host 测试记录。

## 5. 网络架构：直连优先，未来可扩展

默认端口为 `5988`，允许用户自定义。支持同一 Host 的多个 IPv4/IPv6 字面地址，端口独立存储；正确处理 `[IPv6]:port` 的显示、IPv6 scope（仅平台与上游支持时）、重复项、非法地址/端口；禁止静默把 IPv6 转成 IPv4 或把不可信 DNS 名当 IP。MVP 不做域名解析 UI。

**直连不等于明文 TCP**：优先采用上游 QUIC 与 TLS/TCP 的连接选择机制。复用上游的 `connect` 与 carrier race，若 FFI 未暴露完整多地址行为，Kotlin 仅协调候选地址，避免重写 carrier 内部竞速。赢家必须为经过对应身份验证的可用连接；关闭失败和落选连接。首次配对不得并行触发多个 Host 配对码流程，先选择一个有效连接进行 admission。

系统层已经配置好的 VPN（例如独立 Tailscale App 或 WireGuard App）可正常按 OS 路由访问其 IP，这仍然只是 IP 直连。直连路由不得自行建立 VPN 或绕过用户系统路由。私有地址不可路由时明确提示，不暗示可以自动穿透 NAT。

v0.3 的 WireGuard 路由是应用进程内的用户态隧道，不是系统 VPN：不建立 `VpnService`、不占用 VPN 槽位、不接管其他应用流量。它通过 loopback TCP/UDP forwarder 把隧道内固定目标交给现有 `PathGroup.addAddress`，因此 QUIC/TLS、host key pinning、配对与认证仍由未修改的 Rust Core 完成。WireGuard 路由失败时绝不回退到直连地址。

**Tailscale 与 Cloudflare 是两条独立的“远程 way”**，不是在直连上包一层代理：

- Tailscale 使用上游 Rust `tailnet` 模块的客户端角色。`Tailnet.resume` 恢复内嵌节点，`Tailnet.join(group, hostKey, ip, label)` 把该 peer 作为一条 way 加入现有 `PathGroup`；路径确认、排序与迁移仍由 Rust 完成。登录可用浏览器授权或 auth key，state 与 machine key 分别用 Keystore 加密保存。主机的 `same_tailnet_user` 只在 host 运行内嵌节点时有意义：同一 tailnet 用户可跳过配对码，但仍需 Mac 登录密码。
- Cloudflare 使用用户自己的 Cloudflare 账号：OAuth Authorization Code + PKCE（loopback redirect）、D1 中的 `signal`/`host` 表、以及 Cloudflare Realtime TURN。客户端只读取 host 行、写入 offer、取走自己的 answer；不创建 D1、TURN key 或 host 行。打洞与中继是两个独立 `IceAgent` attempt，`IceAgent.join(group, ...)` 把选中的 pair 作为 way 加入 `PathGroup`。D1/TURN 只承载信令与加密后的 QUIC/TLS，TLS 固定公钥仍决定对端身份；“出现在信箱里”不等于被准入。
- 两条路都按主机单独选择（`ConnectionMode.Tailscale` / `Cloudflare`），不与 WireGuard 或直连静默回退。Cloudflare 路由可在同一 attempt 中先尝试 host 行列出的局域网地址，这是协议允许的同路由提示，不是切换到另一条信任路径。
- 上游 vendored ICE 目前只支持 `turn:` over UDP；UDP 被封的网络无法用 Cloudflare 中继，Tailscale 的 DERP（TCP 443）覆盖更好。这是已记录的能力边界，不得在 UI 中承诺“必定打洞成功”。

### 5.1 扩展接口（概念 API，实际名称可调整）

```kotlin
sealed interface ConnectionRoute {
    data class DirectIp(val address: String, val port: Int) : ConnectionRoute
}

interface RouteProvider {
    suspend fun resolve(host: HostProfile): List<ConnectionRoute>
}

interface RouteConnector {
    suspend fun connect(route: ConnectionRoute, trust: PeerTrust): TransportSession
}
```

`HostProfile`、`PeerTrust`、`TransportSession` 为本项目抽象而非声称上游已有的 API。实际实现包括 `ConnectionRoute.Direct`、`WireGuard(localAddress, tunnelName, target)`、`Tailscale(ip, name)` 与 `Cloudflare(name)`。`RouteProvider.acquire()` 返回带引用计数的 `RouteLease`；`RouteLease.prepare(group)` 对直连/WireGuard 只添加地址，对 Tailscale/Cloudflare 调用各自的 join 并把 way 加入同一个 `PathGroup`。路由与身份分离，同一已配对 Host 在换 IP 后仍须通过固定公钥验证；Cloudflare 从 D1 学到的 host key 只用于寻址信令，配对证明后才写入 `hostKey` 作为 pin。

### 5.2 连接状态与探测

- 地址可达、TLS 已连接、身份已验证、远程会话已建立是不同概念。设备在线状态不得仅以 ICMP ping 或 TCP SYN 判定。
- 首页允许 `Unknown`、`Checking`、`Online`、`Offline`、`Pairing required` 等必要状态。只有获得可信 Host 响应才显示 Online；从未检查显示 Unknown，不把未知误写为 Offline。
- 连接测试展示每个 IP 的结果、实际 carrier、耗时及必要的简洁错误；不触发 Host 配对弹窗、不发送密码、不启动视频会话。若上游不允许无副作用的完整检查，则明确标记为仅传输可达，而非认证成功。
- 首页仅在前台进入、手动刷新、恢复网络或用户明确操作时做限速探测；不要持续扫描、常驻 wakelock 或后台轮询。会话内 ping/pong 由上游实现处理。
- 已配对主机断线可有限退避重连；用户主动断开、密码失败、身份变化、版本不兼容时停止自动重试。所有连接任务可取消。

## 6. 协议、身份与安全

### 6.1 会话状态机

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> Connecting
    Connecting --> Admission
    Admission --> Pairing: Host requires pairing
    Pairing --> Authenticating: Host requests password
    Admission --> Admitted: trusted peer / hello
    Authenticating --> Admitted: hello
    Admitted --> Starting: beginSession
    Starting --> Streaming: sessionReady
    Streaming --> Reconnecting: recoverable transport failure
    Reconnecting --> Connecting
    Connecting --> Failed: failure
    Admission --> Failed: failure
    Pairing --> Failed: failure or cancellation
    Authenticating --> Failed: failure
    Starting --> Failed: failure
    Streaming --> Idle: user disconnects
    Failed --> Idle
```

图为 UI/应用层简化，不替代规范中的 admission/admitted/starting/session 阶段。每条消息按上游允许的阶段发送；失败、用户取消和退出均释放连接与资源。上游真实要求包括：六位配对码的逐位 commitment/reveal，成功后可能继续 Host 登录密码验证，收到 `hello` 后才进入 admitted，`sessionReady` 后才发送输入和接收报告。必须按照现有 codec/身份实现，不把配对码或密码作为自定义握手。

- 每个 Android 安装生成并持久化独立上游设备身份（上游 P-256），ClientInfo 声明 Android 类型及合法设备名称。上游协议对 name 有 UTF-8 字节长度限制，应按其处理。
- 复用 TLS 1.3、证书公钥绑定及上游加密协商。首次未知 Host 信任只在正确的配对流程建立之后保存；后续拒绝公钥变化，不提供 trust-all 或自动覆盖指纹。身份变更须显式解除旧配对并重新认证。
- `hello.features`、Host 返回的控制权、媒体能力是功能 UI 的真实数据源；不发送 Host 不支持的请求。对于别人持有控制权等状态，不偷偷抢占或绕过。
- Host 要求登录密码时使用安全输入组件。MVP 默认不保存 Mac 登录密码；需要记住密码时作为后续显式 opt-in。不得缓存原始配对码、密码、TLS 密钥或密码学中间值。
- 上游私钥若需要导出字节，使用 Android Keystore 生成的非导出 AES-GCM 密钥保护后存放在 app 私有且排除备份的文件中；不要声称 Rust P-256 私钥已经由硬件 Keystore 直接签名（需额外验证与适配）。处理 Keystore 失效、恢复和重新配对。
- 普通设备资料与秘密分开存储；不得将身份/密码/截图备份到云。删除设备清除本地信任和缓存，明确 Host 侧撤销信任需在 Host 操作，除非上游提供对应请求。
- 主机预览属于敏感数据：MVP 默认仅内存保存 Host 合法提供的预览；没有预览使用设备占位图。不得静默持久化 Mac 屏幕。日志禁止包含密码、配对码、私钥、输入内容、剪贴板或截图；错误日志脱敏。
- Android 17+ 且 target 37+：为局域网直连按需声明/请求 `ACCESS_LOCAL_NETWORK`；拒绝权限时展示明确原因和重试路径。Internet 权限必需，不请求 VPN、相机、麦克风、无障碍服务权限或存储权限来实现基础控制。
- 不自动开启明文网络策略，不扫描任意主机，不在服务端暴露额外公网端口。所有操作限于用户配置并授权的 Host。

## 7. 实时媒体与输入

### 7.1 视频

```text
PinnaceHost → upstream Rust transport / frame decoder
            → UniFFI adapter → Video packet + NAL validation
            → bounded decoder queue → MediaCodec → SurfaceView
```

- 从 `MediaCodecList` 与实际 display capability 生成可支持的 session options，不承诺设备无法解码的 profile。HEVC Main SDR 优先，兼容 H.264；HDR、Main10、4:4:4 默认不声明，直至独立实现验证。不得假设 Host 一定提供 H.264 fallback；无共同 codec 时显示错误。
- 按上游规范读取 packet header，再解析长度前缀的 NAL units；使用安全整数运算校验长度、非空、总长和完整边界，处理 VPS/SPS/PPS 与 Android codec-specific data、必要的 Annex B 转换；不能把任意 packet 当裸 H.264/HEVC 文件流。
- MediaCodec 异步模式，专用线程/dispatcher，尽量保持零额外帧复制或最少复制；不要将画面转换为 Bitmap 或频繁穿过 Compose state。支持硬件 low-latency feature 时开启，不支持时正常降级。
- 以协商的 codec 和分辨率为准，处理首个关键帧、参数集变化、Surface 生命周期、解码错误及重建。丢包/过载不得盲目丢参考帧后继续解码；等待可恢复关键帧，按上游机制请求关键帧。Rust 已处理的排序/分片/QUIC 语义不要重复实现。
- 队列有上限，避免画面越积越迟；释放过时媒体和资源。发送上游要求的 ReceiverReport（规范为每秒四次），依据实际序列/到达时间生成，不使用未同步的两端时钟冒充端到端延迟。
- 性能预设推荐 30/60 fps 与可配置码率上限；默认自动，限制应按真实协议字段、Host 能力、解码能力及计量网络策略执行。若 Host 只在 beginSession 接受某参数，重连后应用并告知用户，不伪造实时效果。
- 远程 viewport、显示旋转、分辨率变化使用上游合法 resize 机制（如果支持）；正确处理 aspect fit 和黑边；全屏 session 退出时恢复 Activity 系统 UI。禁止为获取分辨率无谓重复创建会话。

### 7.2 音频

协议描述 AAC-ELD 与 Opus，48 kHz 双声道。首先对真实 Host 做 codec negotiation 测试；Android AAC-ELD 支持因设备而异，不得假定所有 MediaCodec 均可播放。优先支持 Host 实际可协商且经验证的路径，必要时使用可合规分发的软件解码器。测试音频解码、低延迟 AudioTrack、静音标记导致的 decoder reset、音频焦点、静音/启用、设备切换、断开释放。无共同音频 codec 时允许明确禁音并保留可用视频会话（前提是协议允许），不可假装已启用音频。

### 7.3 输入

- 指针/按键/滚动使用现有 codec。绝对坐标按照实际可见远程画面矩形映射到规范归一化坐标（0..1），不是整个 Android 屏幕；黑边触摸不生成错误输入。
- MVP 触控：单指点击与拖动、长按或明确按钮右键、双指滚动；手势识别不能吞掉必要的 down/up。可后续加入触控板模式，不在 MVP 假实现 pinch-to-zoom 与 Mac magnify 的混用。
- 实体鼠标支持 hover、左/右/中键、滚轮；实体键盘建立 Android KeyEvent → X11 KeySym 的映射表，覆盖修饰键、导航、常用快捷键。保证按下/抬起配对，取消/失焦/断开时释放可释放的状态并清理本地记录。
- Android IME 使用真实 InputConnection 或可靠 Android 文本输入桥，处理 composing、commitText、删除、换行；按上游文本请求发送确认文本，避免同一文本同时通过 KeySym 和 text 双发。先验证英文和中文 IME；不声称支持任意复杂 Mac 输入法语义。
- 远程控制仅在已认证、session ready 且获得控制权时启用。连接界面上的 Back/系统手势不应意外发给远程主机。

## 8. UI / UX 设计规范

### 8.1 设计方向

参考提供的两张 iOS 截图的**信息架构**，而非像素复刻。使用 Material 3 Expressive 的 typography、shape、color scheme、容器、motion 和原生交互。优先采用 AndroidX 官方组件，避免手绘标准图标、过度嵌套胶囊、玻璃拟态、复制 iOS 分组圆角与浮动底栏。

- 默认跟随系统 Light/Dark，Android 12+ Dynamic Color，可在设置切换 System / Light / Dark。无动态色时使用一致的备用色板，不硬编码参考图的 iOS 蓝色。
- 大标题、设备卡、操作区有明显层级，应用边距通常 16dp，平板可 24dp，触控目标至少 48dp；统一间距与 shape tokens，正确处理 status/navigation bars、display cutout 和 IME insets。
- 使用 Material Symbols / 合规官方图标资源（按需引入 vector drawable），不引入整套废弃 icon 库或手画通用设备/设置图标。图标按钮需 contentDescription，状态不只依靠颜色。
- 动画使用 Compose/M3 标准 transitions、按压反馈，遵循系统 reduced motion；视频画面不参与高开销 UI 动画。
- 英文作为默认 UI，简体中文资源同步；文字放入 string resources，远程 Host 内容不擅自翻译。适配字体缩放、TalkBack 和外接键鼠。

### 8.2 Devices 首页

参考图：顶部设置、网格/列表切换、添加设备，大标题 Devices，卡片包含 Mac 预览、设备名称、离线状态和更多操作。

```text
┌──────────────────────────────────────────┐
│ Devices                     [▦] [⚙]     │
│                                          │
│ ┌────────────────┐ ┌────────────────┐   │
│ │  Mac preview   │ │  Device icon   │   │
│ │  (or fallback) │ │                │   │
│ │ Mac mini       │ │ MacBook        │   │
│ │ ● Online   ⋮   │ │ ○ Offline  ⋮   │   │
│ └────────────────┘ └────────────────┘   │
│                                     [+]  │
└──────────────────────────────────────────┘
```

- 使用 M3 TopAppBar / LargeTopAppBar、标准图标操作及 Add FAB（或空间受限时顶部 Add；不要重复展示两个主操作）。Settings、Grid/List 可放顶栏。点击设备进入连接，overflow 提供 Edit、Test Connection、Forget/Delete。
- Card 使用统一比例（建议 16:10 预览），保持原始画面比例，离线缓存允许标注且遵守隐私政策。名称最多两行，显示 status dot + 文字；点击 overflow 不触发连接。
- LazyVerticalGrid 自适应列宽（建议最小卡宽 160–200dp，结合实际屏幕测试）；列表模式使用标准 ListItem/card。大屏采用更多列或 supporting pane；紧凑屏幕不强制两列。
- 空状态：清晰说明需要运行 PinnaceHost、输入 Mac IP，提供 Add device CTA 与帮助链接；加载、错误、未知状态、无预览均独立呈现。
- 截图中的 Conversations 和全局 Search 是原版信息架构参考，不属于本 MVP；只有一个顶层主要目的地时不显示空 NavigationBar。未来增加真实目的地时使用 NavigationSuiteScaffold / NavigationBar / NavigationRail 适配屏宽。设备多时可增加本地设备筛选，但不把它伪装成全局搜索。

### 8.3 Add / Edit Device

使用独立可滚动 Compose 页面（紧凑屏幕可用符合 M3 的 modal 或全屏编辑；大屏可用 detail pane）。顶部导航：Cancel/Back、Add Device / Edit Device、Save。未保存修改离开时确认，保存前做字段校验，不在编辑时悄悄建立远程会话。

| 区域 | MVP 内容 |
|---|---|
| Identity | Name；未配对时可在验证 Host 名称后建议填充；本地别名与真实 Host 名分离 |
| Addresses | IPv4/IPv6 与端口（默认 5988）；Add address、逐项编辑/删除；至少一条有效地址；Test Connection 和逐条结果 |
| Pairing & Security | Not paired / Paired；必要时 Forget pairing；Mac 密码只在 Host 要求的认证流程输入，不显示假 Saved 状态 |
| Sound | On/Off 或默认策略，映射真实能力 |
| Connection Performance | Automatic / Custom；支持时提供 Max frame rate 与 Max bitrate、计量网络说明；不提供不能实现的 slider 或 HDR switch |
| Shortcuts | MVP 仅在实际支持的远程会话工具栏提供基础快捷键；若暂未实现，不显示原版 Above/Below 设置（Android 不复制 Dynamic Island 逻辑） |
| Danger zone | Delete Device，独立确认对话框，清楚说明删除本地记录和信任 |

使用 M3 TextField、ListItem、Switch、Slider、DropdownMenu 或稳定的 segmented control、supporting text、必要 divider。不要照抄 iOS 表单胶囊背景。网络地址是 IP。已实现的 WireGuard/Tailscale/Cloudflare 路由可以显示真实隧道名、Tailnet 地址、Cloudflare 主机名与实际 carrier，但不得把 loopback、中继地址或 TURN 地址显示为 Host 地址。Tailscale/Cloudflare 的“已配置”不等于“在线”：设备列表对远程 route 不做后台探测，只有真实握手/join 成功后才显示可达。系统 VPN 已开启时也不要误判其类型。

### 8.4 Pairing / Connecting

连接页显示当前主机及实际进度（Connecting / Verifying identity / Pairing / Authenticating / Starting session）。配对码为六位数字，支持系统数字键盘、粘贴、前导零，不记录日志；提交后显示真实协议结果。Mac 登录密码页安全遮挡输入；错误提示与重试次数/限速尊重 Host。取消会彻底释放连接。配对码过期、拒绝、错误密码、版本不兼容和公钥改变分别显示可操作提示。

### 8.5 Remote Session

远程画面为主体，默认不被工具栏长期遮挡。进入沉浸模式，提供清晰且可达的唤出方式。工具栏使用 M3 容器，至少支持 Disconnect、Keyboard、右键或输入模式相关的真实功能、Sound、连接状态/统计；只展示当前实现和 Host 支持的控制。

- 横屏优先利用宽度，但允许竖屏；平板可用短边工具栏或可隐藏 floating toolbar，手机可使用 compact toolbar/bottom sheet。必须正确避让系统手势与刘海，控制按钮不应贴边。
- Android Back 先关闭 IME/菜单/工具栏，再按明确逻辑退出会话；用户可选择取消断开。旋转不应无条件结束网络会话，Surface 重建与连接生命周期分离。
- 本地键盘和鼠标输入正常；IME 显示时更新 viewport 和坐标，避免发送到错误位置。
- 可选调试 HUD（真实数据）：codec、resolution、render FPS、bitrate、transport、RTT（若上游提供）、dropped frames；数据不可用显示 N/A，不制造统计值。

### 8.6 Settings

仅包含真正生效的全局选项：Appearance、默认连接偏好（如果已经实现）、WireGuard 隧道管理（已实现）、远程接入（Tailscale/Cloudflare 登录与主机发现，已实现）、Diagnostics、About、版本、上游链接、许可证和非官方声明。远程接入页只展示真实状态：未登录不显示节点 IP，未验证不显示“在线”，Cloudflare 未配置 client ID 时明确说明。隧道与内嵌节点按需启动，不默认在后台常驻或轮询；Cloudflare 只在连接尝试期间读取信箱。隐私说明明确预览缓存策略、无后台探测策略，以及 Cloudflare 使用用户自有账号、TURN 仅转发加密流量的边界。

## 9. 数据与生命周期

- `HostProfile`：稳定本地 ID、alias、已验证 Host name（可空）、lastSeen（可空）、audio/quality preferences。地址列表独立建模（IP、port、排序）；信任状态与路由状态分离。秘密不在普通模型。
- `TrustedPeer`：与 Host ID 关联的公钥身份、协议版本/配对时间等必要信息。App 自身身份独立持久化。配对/编辑保存原子化，避免半成功状态导致下次误信任。
- `SessionController` 为单一会话状态源。一个前台活跃远程会话是 MVP 的默认限制；Activity/ViewModel 负责生命周期关联，Rust session、decoder 和 audio 的关闭要幂等。
- 短暂旋转与 Surface 重建可保留连接；真正进入后台或离开会话时及时暂停/关闭媒体与连接（MVP 不持续后台串流），恢复时显式重连。连接中的任务和回调不得泄漏 Activity。
- 屏幕保持唤醒仅在主动远程会话需要时使用，结束即释放。不持有长期 wakelock，不常驻通知或后台服务。网络变化不立即绕过既有用户意愿开启新会话。
- 使用结构化异常（PermissionDenied、Unreachable、Timeout、AuthenticationFailed、PeerIdentityChanged、ProtocolMismatch、UnsupportedCodec、HostPermissionMissing、DecoderFailure 等），UI 不直接显示原始 Rust exception 或敏感 payload。

## 10. 实施顺序与阶段验收

以下是有依赖关系的工程里程碑，不是同时生成所有页面的指令。Agent 必须逐阶段编译、测试、记录；遇到失败先解决真实互操作，不用 Mock 或截图来宣称功能完成。

| 阶段 | 工作 | 完成条件 |
|---|---|---|
| M0：上游审查 | 固定 commit、核实 FFI API、配对与媒体能力、工具链兼容性、许可证 | `docs/protocol-compatibility.md` 有真实 commit、Host 版本、API 映射、待验证问题；Gradle/Rust 版本可解析 |
| M1：Native Core | Rust Android 交叉编译、UniFFI Kotlin 生成、arm64/x86_64 APK、FFI smoke test、vectors | 真实 Android 设备或模拟器可加载 Rust 库、调用真实 API；Rust 测试通过；所有 `.so` 对齐检查通过 |
| M2：直连与认证 | 单 IP、多 IP、QUIC/TCP、真实 Host 配对/认证与持久身份 | 未修改 Host 首次配对、App 重启后可信重连、错误码/身份变化安全拒绝、地址落选连接清理 |
| M3：远程画面 | SessionOptions、MediaCodec、Surface、NAL validation、反馈 | 真实 Mac 画面出现在 Android；正确处理旋转、关键帧、异常解码和断开；不能以静态图片替代 |
| M4：远程交互 | 触控、键鼠、IME、音频、控制权和生命周期 | 手机上可点击拖动、滚动，键盘/鼠标可用，英文及中文输入验证；音频实际播放/关闭或明确记录能力阻碍 |
| M5：产品 UI | Devices、Add/Edit、Pairing、Remote、Settings、适配与主题 | 手机/平板布局及真实状态打通，无死按钮、虚假统计、未实现导航；保留参考结构与原生 M3 风格 |
| M6：发布准备 | CI、回归测试、安全检查、文档、APK、许可证 | clean checkout 能重复构建；测试结果和限制可查；用户可安装 APK 连接 stock Host |

### 10.1 可量化性能目标（目标而非已测结果）

选择一台 Android 17 arm64 真机、一台 Apple Silicon Mac，记录型号、OS、Host commit/release、网络、实际编解码模式和分辨率。优先在稳定局域网测试。

- 1080p SDR 60 fps 作为设备和 Host 支持时的目标；30 fps 为可用降级路径。动态虚拟分辨率可与实际屏幕不同，必须记录真实值。
- 在稳定局域网连续运行 30 分钟，无 crash、OOM、持续卡帧或不断增加的队列；实际 FPS、RTT、接收/渲染丢帧和内存曲线须记录。
- 追求低延迟（可将端到端 p95 ≤ 120 ms 作为首轮实验目标，不作为所有设备的保证）。只有经高速录像或同步仪器实测才报告 glass-to-glass；不能用 ping RTT 或不同机器的 timestamp 直接替代。
- 连续连接/断开 10 次、旋转、后台恢复、拒绝权限、切换 Wi-Fi、UDP 不通时 TCP 回退、网络断开与恢复均应验证；记录热量、耗电、CPU/内存趋势，而非凭估计宣称高效。
- 任何未完成的真机、Host 或网络条件测试均标记 `Not tested` 或 `Blocked`，说明原因，不把单元测试成功当端到端通过。

### 10.2 测试矩阵

- Rust：upstream workspace tests、clippy；protocol vectors；不修改测试向量来适配错误实现。
- Kotlin unit：IP/端口解析，route 选择和取消，配对状态转移，信任持久化，损坏 NAL/越界长度，序列变化，坐标映射、KeySym 和输入释放。
- Android integration：FFI load、Keystore key lifecycle、权限拒绝、decoder Surface 生命周期、APK 16 KB 兼容、App 重启重连。
- UI：空设备、单设备、多设备、未知/在线/离线、配对、错误、编辑校验、删除、light/dark、字体放大、手机/平板/横屏、TalkBack。
- Host interoperability：真实配对，正确/错误密码、配对码失效、身份变化、无共同 codec、Host 权限缺失、TCP fallback、断线；确认不会因 MVP 不支持的扩展消息崩溃。
- CI：至少执行 Rust 测试、native build、Gradle lint/test/assembleDebug；设备测试不能运行时区分 CI 与手工报告。不要依赖开发者本机绝对路径、私有 signing key 或预编译库。

## 11. 开源发布、品牌与文档

- 建议本项目采用 Apache-2.0，与上游兼容；实际复用前检查固定 commit 的 `LICENSE`、`NOTICE` 和第三方依赖许可证，保留适用声明。对改动的上游文件注明修改，不能假设所有第三方代码许可均相同。
- README 首段明确：Unofficial Android client for Pinnace. Not affiliated with or endorsed by the original developer. 使用独立 applicationId（由仓库所有者最终确认），不冒充官方发行，不直接复制官方 logo/应用图标或专有客户端资产。
- 发布初期提供可安装的 arm64 APK（可选 universal/测试 ABI），GitHub Releases 记录版本、上游 commit、变更、已知限制；release signing secret 不提交；debug 与 release 的配置区别明确。
- README 至少说明 Host 安装/授权、IP 直连前提、默认端口、首次配对、最低 SDK、构建命令、当前支持与不支持、故障排查、许可证。使用图示时采用实际 Android 截图。

## 12. Agent 执行守则（强制）

1. 先检查仓库现状及工具链，再开始实施。对于空仓库按本文件初始化；对于已有代码保留有效实现，不擅自重构无关模块。
2. 优先完成 M0–M2，再进入媒体和 UI。禁止先提交大批未连接真实协议的漂亮页面来宣称 MVP 完成。可用 fake 数据做 Preview/UI tests，但生产构建不得把 mock 当真实 Host。
3. 每个里程碑独立、小而完整的 commit，附验证命令和结果；native patch 独立记录。不要未经授权 push、发布、创建付费服务或修改用户设备网络配置。
4. 遇到 Android 交叉编译阻碍、FFI 缺口、Host 实际 codec 限制、许可证问题，先检查真实源码并提出最小修复；若无法完成，保留可工作的部分并报告 blocker。不要降级 TLS、安全校验或伪造结果。
5. 禁止把 mDNS、Conversations 等后续功能顺手做进 MVP。WireGuard、Tailscale 与 Cloudflare 已由产品负责人在 MVP 后明确授权，分别按 [ADR 0005](adr/0005-embedded-wireguard.md) 与 [ADR 0006](adr/0006-remote-routes.md) 实现；其余后续功能仍不得顺手加入。只保留未来扩展所需的明确抽象，不引入空泛的插件框架。
6. UI 只使用 Android 原生 Compose + M3 Expressive；视频 Surface 属必要平台互操作例外。禁止 WebView / HTML UI、Flutter、React Native、iOS 视觉复刻与无意义占位页面。
7. 代码实现结束后输出：实际实现范围、未实现范围、架构或版本偏差、测试与真实设备证据、构建命令、已知问题、下一步建议。任何尚未验证的声明必须标注。

## 13. 后续路线（MVP 完成后另行批准）

- v0.2：局域网发现、丰富的 Mac 原生 Dock/窗口/菜单、原生快捷键设置、改进多语言 IME。
- v0.3：WireGuard 用户态路由已实现（wireguard-go + gVisor，无 `VpnService`）。
- v0.4：Tailscale 与 Cloudflare 路由已实现（Tailnet 复用上游 Rust 客户端；Cloudflare 使用 D1 + Realtime TURN）。仍需真实 Mac 与真实网络（含 CGNAT、UDP 封锁、网络切换）联调；不得提前承诺无需 VPN、必定打洞成功或所有网络都可用。
- v0.5：HDR、摄像头回传、Touch Bar、Conversations（上游结构化 agent/terminal threads）、搜索与其他进阶交互。版本编号仅为建议，不代表交付承诺。

## 14. 规范参考与证据边界

上游文档与官方 Android/Kotlin 文档已于 2026-12-07 核对；WireGuard 扩展的依赖与 API 于 2026-12-09 按固定 Go module 版本核对；Tailscale/Cloudflare 路由于 2026-12-12 按 pinned PinnaceHost `v0.1.6` 的 FFI 核对。本白皮书不是已经完成的移植报告。Rust Android Core、UniFFI bindings、Gradle/KGP 组合、用户态 WireGuard、Tailscale 客户端与 Cloudflare 信令代码已实际编译，JVM 单元测试覆盖 PKCE 与信令 JSON；但尚未在真实 Mac 上与真实 Tailnet、Cloudflare 账号及多种 NAT 完成端到端联调，未测量真机性能。Agent 必须以固定 commit 的实测结果更新文档，不得把模拟测试描述为真实互操作测试。

- PinnaceHost: https://github.com/hiouttime/PinnaceHost
- Protocol v1: https://github.com/hiouttime/PinnaceHost/blob/main/Protocol/v1.md
- Test vectors: https://github.com/hiouttime/PinnaceHost/blob/main/Protocol/vectors/v1.json
- Rust core: https://github.com/hiouttime/PinnaceHost/blob/main/Core/README.md
- FFI: https://github.com/hiouttime/PinnaceHost/tree/main/Core/ffi
- AGP: https://developer.android.com/build/releases/agp-9-5-0-release-notes
- Kotlin version compatibility: https://kotlinlang.org/docs/gradle-configure-project.html
- Kotlin releases: https://kotlinlang.org/docs/releases.html
- Compose setup / BOM: https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler
- Material 3: https://developer.android.com/develop/ui/compose/designsystems/material3
- Adaptive UI: https://developer.android.com/develop/ui/compose/layouts/adaptive
- NDK: https://developer.android.com/ndk/downloads
- Android local network permission: https://developer.android.com/privacy-and-security/local-network-permission
- 16 KB page sizes: https://developer.android.com/guide/practices/page-sizes
- MediaCodec: https://developer.android.com/reference/android/media/MediaCodec

UI 参考：用户提供的 Pinnace iOS Devices 首页及 Edit Device 页面截图。截图用于信息架构，不代表 Android 客户端必须实现原版所有功能。不得将示例截图中的实际 IP、设备名称、密码或其他个人信息作为默认配置提交到仓库。
