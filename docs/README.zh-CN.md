# <img src="assets/store-icon-512.png" width="40" height="40" align="absmiddle" alt="Pinnace (Unofficial) icon"> Pinnace for Android

[![CI](https://github.com/mouse233/pinnace-android/actions/workflows/ci.yml/badge.svg)](https://github.com/mouse233/pinnace-android/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](../LICENSE)
![Android 12+](https://img.shields.io/badge/Android-12%2B%20(API%2031%2B)-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)
![PinnaceHost v0.1.7](https://img.shields.io/badge/PinnaceHost-v0.1.7%20(Protocol%20v1)-555)

[English](../README.md) | 简体中文

Pinnace 的非官方 Android 客户端，与原版开发者无隶属或背书关系。

面向 macOS 主机的原生 Android 远程桌面客户端，基于上游
[PinnaceHost](https://github.com/hiouttime/PinnaceHost) 的 Rust 协议核心构建。使用 Kotlin、Jetpack
Compose 与 Material 3 Expressive 实现，不含 WebView，不使用跨平台 UI 框架，也不重写线缆协议。

> [!IMPORTANT]
> - 当前为早期预览版本，可能存在较多 Bug，欢迎提交 [Issue](https://github.com/mouse233/pinnace-android/issues) 和 [PR](https://github.com/mouse233/pinnace-android/pulls)。
> - 预编译版本暂未配置 Cloudflare OAuth Client，该功能仍在评估中。

![Pinnace Android 的设备列表、远程桌面、启动器、流量统计、连接设置和应用设置](assets/screenshots.jpg)

## 当前状态

协议固定在 `PinnaceHost v0.1.7`（`b2e9efe`，Protocol v1）。上游 Rust 核心与协议向量测试、Go
用户态 WireGuard 双端 loopback 测试、JVM 单元测试、Android Lint 以及 API 37 模拟器集成测试均已通过。v0.1.7 在没有变更协议版本号的情况下重排了控制消息，因此此版本只能连接 PinnaceHost `v0.1.7`；剪贴板同步、从手机更新主机以及开发者工具设备桥接尚未实现。协议兼容性与打包细节见
[protocol-compatibility.md](protocol-compatibility.md) 与 [release.md](release.md)。

## 主要功能

- **连接与发现**：IPv4/IPv6 直连（QUIC 优先并回退 TLS 1.3/TCP，默认端口 `5988`）、局域网 DNS-SD
  发现（`_pinnace._tcp`，仅发现已打开配对窗口的主机）、逐地址测试与已配对主机身份探测、网络切换重新竞速及退避重连。
- **内嵌 WireGuard 路由**：按设备可选的用户态隧道（`wireguard-go` + gVisor），不使用
  `VpnService`、无需 Root、不占用系统 VPN 槽位。支持 `.conf` 导入、本地二维码图片识别、手动填写、Keystore 加密保存隧道密钥，以及严格的 **仅使用 WireGuard** 隔离模式。
- **远程路由**：可选的 **Tailscale**（支持自定义控制服务器与认证密钥以接入 Headscale）与
  **Cloudflare** 远程连接。Tailscale 使用内嵌用户态 Tailnet 节点（不使用 `VpnService`，不占系统 VPN
  槽位）；Cloudflare 使用你自己的账号提供 D1 ICE 信箱与 Realtime TURN 中继。两者仍使用固定主机公钥的
  TLS 与正常的配对/密码准入；除开启“仅使用 WireGuard”的设备外，会与直连地址自动并发竞速。
- **身份与配对**：Keystore 保护的 P-256 设备身份（支持口令加密备份与恢复）、6 位配对码校验与主机公钥固定、Mac 登录密码验证，以及用于锁屏和系统认证弹窗的可选生物识别/锁屏凭据解锁。
- **音视频**：`MediaCodec` 硬件加速解码 HEVC/H.264 直出 `SurfaceView`，按解码器能力协商 HDR 与
  4:4:4，48 kHz 立体声 AAC-ELD/Opus 音频（按设备实际可配置解码器协商），计费网络自动限流与自定义帧率/码率、逻辑桌面尺寸（`原生` / `1:1` / `大桌面`）、自适应/原始尺寸切换，以及原生画中画（PiP）。
- **输入与 Mac 控制**：单指点击、带惯性滑动的触控板滚动、长按或双指轻点右键、双指平移/捏合缩放、实体键鼠（X11 KeySym 映射）、直接输入法（IME）输入（支持可选自动弹出键盘与远程光标指示）、控制权提示横幅（支持 **接管控制**）以及两段式窗口关闭按钮。
- **启动器与界面**：Material 3 Mac 窗口/Dock/应用启动器抽屉（含搜索）、菜单栏与 Touch Bar 控件、实时统计浮窗、脱敏的核心日志查看、手机/平板/折叠屏自适应布局、浅色/深色/动态取色主题、可选纯黑 OLED 遥控界面以及中英文界面。

## 运行要求

- Mac（macOS 15+）上运行 `PinnaceHost v0.1.7`（直连与 WireGuard 默认端口 `5988`）。
- Android 12（API 31）及以上；正式 ABI 为 `arm64-v8a`（模拟器打包 `x86_64`，不支持 32 位 ABI）。
- 通过 IP 字面地址、DNS-SD 广播、内嵌 WireGuard 路由，或可选的 Tailscale/Cloudflare 远程路由连接。
  直连与 WireGuard 不需要账号；Tailscale 需要 tailnet（或 Headscale 服务器），Cloudflare 需要构建时提供 OAuth client ID
  并使用你自己的 Cloudflare 账号。不经过任何开发者运营的中继或账号。

## 首次连接

1. 在 Mac 上启动 `PinnaceHost v0.1.7`，授予 **屏幕录制**（音频需要 **音频录制**；启动器、菜单栏、Touch Bar 与输入控制需要 **辅助功能**），并打开配对窗口。
2. 从 [GitHub Releases](https://github.com/mouse233/pinnace-android/releases) 或
   [GitHub Actions CI](https://github.com/mouse233/pinnace-android/actions/workflows/ci.yml)
   成功记录的产物中下载 APK（如 `pinnace-debug-apk`），或自行编译（CI Release 构建若未配置签名密钥则为未签名 APK，详见 [release.md](release.md)）。
3. 点击 **添加设备**（或 **添加你的 Mac**），页面会自动扫描局域网内广播 `_pinnace._tcp` 的 **附近设备**；也可选择 **手动添加** 输入 Mac 的 IPv4/IPv6 地址与端口（`5988`）。Android 17+ 直连局域网时会请求本地网络权限。
4. 连接并输入 Mac 显示的 6 位配对码；若主机要求 Mac 登录密码则按提示输入。
5. 如需通过 WireGuard 连接，先在 **设置 → WireGuard 隧道** 中导入 `.conf` 或二维码图片，再在设备 **编辑** 页展开 **WireGuard** 并点击 **配置**，选择隧道后填写 **隧道内主机地址** 和端口（如需禁止回退到直连或其他远程线路，可开启 **仅使用 WireGuard**）。隧道按需启动，闲置 1 分钟后自动停止，不会接管其他应用的流量。
6. 如需远程路由，可以在 **设置 → Tailscale** 登录后从节点列表添加 Mac（登录后也会自动出现在 **添加设备** 页的 **Tailnet 主机** 列表中），或按
   [Cloudflare 手动配置](#cloudflare-手动配置)操作。首次连接沿用直连的配对流程。

## 常见问题

- **“主机无响应”**：确认 IP、端口（`5988`）、双方处于同一网络（或处于同一隧道可达网段）且 Mac 配对窗口处于打开状态。对于未配对的主机，**测试连接** 只检测网络/端口是否可达，配对后才会验证主机身份。
- **“另一台设备已响应”**：已保存的主机公钥不再匹配（例如重装过 PinnaceHost 或更换了 Mac）。请在设备 **编辑** 页取消配对后重新配对。
- **画面空白或启动器为空**：请在 macOS 系统设置中为 PinnaceHost 授予 **屏幕录制** 与 **辅助功能** 权限后重启 PinnaceHost。
- **编解码不兼容**：`PinnaceHost v0.1.7` 要求客户端支持 HEVC 与 AAC-ELD；缺少对应解码器的设备会静音或无法开启会话。
- **“主机与此应用的协议不一致”**：v0.1.7 在没有变更协议版本号的情况下重排了控制消息，因此此版本只能连接 PinnaceHost `v0.1.7`。Mac 上仍是 `v0.1.6` 或更早版本时会出现这个错误，请更新 Mac 上的 PinnaceHost。若主机在前导里声明了另一个协议版本，提示会直接说明该更新哪一端。

## 构建与测试

发布渠道（由 `v*` Tag 触发的 **Stable**、由 `main` 自动滚动更新的 **Beta** 预发布，以及可并存安装的 CI **Debug** 构建）与确定性 `versionCode` 规则见 [release.md](release.md)。环境依赖与精确固定版本见 [testing.md](testing.md)。

```sh
git submodule update --init --recursive

scripts/build-native.sh release       # 交叉编译 arm64-v8a + x86_64 Rust 核心，校验 16 KB 对齐
scripts/build-wireguard.sh            # 编译 wireguard-go + gVisor 库，校验 16 KB 对齐
JAVA_HOME=/path/to/jdk21 ./gradlew :app:assembleDebug
# 或构建启用 R8 的分架构 Release APK（arm64-v8a、x86_64、universal）：
JAVA_HOME=/path/to/jdk21 ./gradlew :app:assembleRelease -PsplitAbi=true
```

Debug APK 输出在 `app/build/outputs/apk/debug/app-debug.apk`。`core/protocol/` 中的 UniFFI Kotlin 绑定已提交至仓库，仅在更新 `native/PinnaceHost` 后需要执行 `scripts/generate-bindings.sh`。

内嵌 Tailscale 节点在运行时登录。要在自行构建的 APK 中启用 Cloudflare，请按
[Cloudflare 手动配置](#cloudflare-手动配置)操作。

测试命令：

```sh
scripts/verify-native.sh
(cd native/wireguard && go test ./... -count=1)
JAVA_HOME=/path/to/jdk21 ./gradlew :app:testDebugUnitTest :core:wireguard:testDebugUnitTest :app:lintDebug
JAVA_HOME=/path/to/jdk21 ./gradlew :app:connectedDebugAndroidTest
```

## Cloudflare 手动配置

创建 OAuth 客户端由 APK 构建者完成一次。由于预编译版本暂未配置 Cloudflare OAuth Client ID，**设置 → Cloudflare** 默认会显示 **未配置**；只有自行带 Client ID 构建的 APK 才会启用该入口。安装了已启用 Cloudflare 的 APK 后，可以直接从
[登录并添加 Mac](#3-登录并添加-mac)开始。

### 1. 创建 Cloudflare OAuth 客户端

在 Cloudflare Dashboard 选中账号，打开 **Manage Account → OAuth clients → Create client**。
创建者需要该账号的 **Super Administrator**、**Administrator** 或 **OAuth Client Write** 角色。
[Cloudflare 官方配置说明](https://developers.cloudflare.com/fundamentals/oauth/create-an-oauth-client/)

| 设置 | 填写值 |
| --- | --- |
| Client name | 自定，例如 `Pinnace Android` |
| Response type | `code` |
| Grant types | 同时启用 `authorization_code` 和 `refresh_token` |
| Token authentication method | `none`，Pinnace 使用 PKCE（`S256`） |
| Redirect URL | `http://127.0.0.1` |

回调地址按表中原样填写，省略端口、路径和末尾斜杠。Android 会用 Custom Tabs 打开授权页，
再通过手机上的临时回环端口接收回调。

将以下权限设为必选。

- `account-settings.read` 用于列出本次登录可访问的 Cloudflare 账号。
- `d1.read` 和 `d1.write` 用于发现 Mac，并通过 D1 交换连接请求和应答。
- `offline_access` 用于刷新会话，Cloudflare 会在启用 `refresh_token` 后自动添加。

Android 从 D1 读取由 Mac 发布的短期 TURN 凭据。[Cloudflare 权限和授权类型说明](https://developers.cloudflare.com/api/iam/oauth-clients/methods/create/)

只供自己或创建该 OAuth 客户端的账号成员使用时，保留 **Private** 即可。这个配置可以将
**Client URL** 留空，无需域名。如果要让其他 Cloudflare 账号的用户也能授权，需先验证
**Client URL** 所用的域名，再将客户端改为 **Public**。OAuth 回调仍可使用表里的回环地址。
[Cloudflare 可见性和域名验证规则](https://developers.cloudflare.com/fundamentals/oauth/create-an-oauth-client/#client-url-domain-ownership-verification)

### 2. 带 Client ID 构建

完成[构建与测试](#构建与测试)中的原生库构建步骤，再把 OAuth **Client ID** 传给 Gradle。
这是会编进 APK 的公开标识。

```sh
JAVA_HOME=/path/to/jdk21 PINNACE_CLOUDFLARE_CLIENT_ID='your-client-id' \
  ./gradlew :app:assembleDebug
```

也可以给 Gradle 传入 `-PpinnaceCloudflareClientId=your-client-id`。如需发布启用了 Cloudflare 的
APK，Release 构建也要传入该 ID。

### 3. 登录并添加 Mac

1. 在 Mac 的 Pinnace Host 中启用 Cloudflare 远程接入。Host 会配置 `pinnace` D1 数据库，
   并在其中登记 Mac 和 TURN 凭据。
2. 在 Android 打开 **设置 → Cloudflare → 登录**，授权访问 Mac 的 `pinnace` 数据库所在的
   **同一个 Cloudflare 账号**。浏览器提示后，关闭页面返回 Pinnace。
3. 在 Cloudflare 主机列表中选择 Mac，连接并按提示配对。两端可以使用各自的 OAuth Client ID。

如果你管理多个 Cloudflare 账号却找不到 Mac，先检查授权时选中的账号。Android 会在
Cloudflare API 返回的第一个账号中查找 `pinnace` 数据库。

## 不在范围内

- 开发者运营的中继、账号、遥测统计或广告。Tailscale/Cloudflare 是通过用户自有资源建立的可选路由；ICE/STUN/TURN 只在 Cloudflare 路由内使用，不经过任何 Pinnace 服务。
- 主动网段扫描。局域网发现仅监听主机打开配对窗口期间广播的 `_pinnace._tcp`。
- 手机向 Mac 回传摄像头画面（收到 `captureWanted` 时返回 `captureFailed(off)`）以及 `Agent*` 会话线程协议（`fetchThreads`、`thread`、`fetchModels`）。

## 文档索引

- [README.md](../README.md) — 英文 README。
- [architecture.md](architecture.md) — 模块边界、会话流程、音视频与输入、启动器及 Direct/WireGuard/Tailscale/Cloudflare 路由。
- [adr/0006-remote-routes.md](adr/0006-remote-routes.md) — 为什么远程路由复用上游 Tailnet/ICE API，而不引入 VPN 服务或 WebRTC 栈。
- [protocol-compatibility.md](protocol-compatibility.md) — 上游版本固定、FFI 审计、工具链选型与待验证问题。
- [protocol-usage-audit.md](protocol-usage-audit.md) — Pinnace Protocol v1 消息覆盖审计。
- [testing.md](testing.md) — 本地环境搭建、命令、基准数据与已知测试空白。
- [release.md](release.md) — APK 打包、CI 流程、安全审查、测试矩阵与已知限制。
- [adr/](adr/) — 架构决策记录。
- [whitepaper.md](whitepaper.md) — 原始工程白皮书。
- [CONTRIBUTING.md](../CONTRIBUTING.md) — 贡献指南。

## 许可证

[Apache License 2.0](../LICENSE)。上游及第三方代码保留各自许可证，详见 [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md)。
