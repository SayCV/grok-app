# android-client（Grok App 手机远端控制 Android 客户端）

原生 Android 壳客户端：扫码配对桌面端「手机镜像」后，用全屏 WebView 加载桌面端
已有的手机镜像 SPA（token 门控 + WebSocket RPC），获得与浏览器镜像完全一致的
远控能力（会话列表、发送消息、权限/AskUser/Plan 闸门、语音输入等）。

桌面端**零改动**：复用 `src-tauri/src/mirror/` 的 HTTP+WS 服务与二维码入口。

## 配对流程

1. 桌面端：`设置 → 远程控制 → 手机镜像`，启动镜像。
   - 同一 Wi-Fi：打开「允许同一 Wi-Fi」（LAN 模式，地址形如
     `http://192.168.x.x:<port>/t/<token>/`）。
   - 公网：配置 cloudflared / Docker Quick Tunnel（`https://<random>.trycloudflare.com/t/<token>/`）。
2. 手机：安装本 APK → 打开 → 「扫码配对」→ 扫桌面端面板上的二维码。
3. 客户端解析 URL、`GET /t/<token>/api/health` 探活成功后进入镜像界面。

也支持深链配对：`grokapp://pair?url=<urlencoded mirror url>`。

## 多台电脑

一个手机可以保存多台桌面端（家里台式机、公司笔记本各一台很常见）：

- 每扫一次码 / 每填一次地址，就在列表里**新增一条**，不会覆盖已有的电脑。
- 配对页「已保存的电脑」列表：**点击切换**、**长按重命名**（如「公司笔记本」）、右侧「移除」。
- 镜像页**按手机返回键**打开电脑列表（不占顶栏、不加悬浮按钮）；在列表页再按返回键退出。
  列表里点当前电脑可原样返回镜像（不会重新加载）。首次连上会提示一次这个操作。
- 当前那台不可达时（关机、隧道过期、换网络），启动或点「重新连接」会**依次探测其他电脑**，
  能连上就自动切过去并提示「已切换到 xxx」；全都连不上才停在列表页。
- 配对页底部「断开连接（保留电脑列表）」只是回到列表，**不会删除任何配对**；
  真正删除只在列表每行的「移除」上，避免误触。
- 双备份：新格式（hosts 列表）与旧版单条键同时写入，迁移不删旧键。就算新格式
  读不出来，旧键也能兜底恢复，升级/回退都不丢配对。
- 电脑名默认取镜像 URL 里的**完整主机名**（如 `192.168.10.230`、
  `shield-cardiff-provinces-smallest.trycloudflare.com`）；不截短子域名、不带端口。
  已保存的电脑只要没手动重命名，会自动跟着变成新格式。
- 重新扫同一台电脑的码只会更新它的 token，**不会清掉你起的名字**。
- 1.0.1 及更早版本只存一台，升级后原有配对会自动迁到列表第一项。

### 公网访问（手机不在同一 Wi-Fi 时）

APK 配对页提供「手动输入镜像地址」，配合以下任一方案：

| 方案 | 桌面端配置 | 手机端入口 | 特点 |
|---|---|---|---|
| **Tailscale（推荐）** | 电脑装 Tailscale 登录；桌面端勾选「允许同一 Wi-Fi」 | 手机装 Tailscale 登录同一账号，手动输入 `http://<桌面端tailnet-ip>:<port>/t/<token>/` | 免费、 WireGuard 加密、无需公网 IP、地址固定不变 |
| **Cloudflare Named Tunnel（固定域名）** | `cloudflared tunnel login` → `tunnel create grok` → `tunnel route dns grok grok.你域名.com` → `tunnel run grok`（本地 `http://localhost:<port>`） | 手动输入 `https://grok.你域名.com/t/<token>/` | 免费（自有域名）、自带 TLS、地址固定；比 Quick Tunnel 的随机 trycloudflare 域名稳定 |
| **frp / 自建反向代理** | VPS 上跑 frps，本地 frpc 把 `<port>` 映射出去（建议套 TLS） | 手动输入 `https://你的域名/t/<token>/` | 完全自控，需要一台 VPS |
| **Quick Tunnel（内置，仅临时用）** | 桌面端面板直接「启动隧道」 | 扫码（每次重启域名都变，需重新扫） | 零配置，但域名随机、不适合长期 |

安全提示：公网方案务必保持桌面端「允许写」关闭（默认只读），并定期轮换 token；
镜像 URL 含 token，不要在任何聊天/截图里泄露完整地址。

## 安全模型（与桌面端约定一致）

- token 来自二维码，持久化在应用私有存储（`MODE_PRIVATE` SharedPreferences，未 root 不可读）。
- 桌面端「允许写」默认关闭 → 手机端同样只读；打开写权限后手机端才有
  `session.send` 等写能力（客户端控制 `WRITE_METHODS` 门禁在桌面端 Rust 侧）。
- LAN 模式为 HTTP 明文 + token 门控（与浏览器镜像一致）；公网隧道自带 TLS。
- 轮换 token / 停止镜像后，手机端探活失败，回到配对页「重新连接」或重新扫码。
- WebView 仅放行当前镜像 host 的导航，外链交给系统浏览器；不放行文件选择。

## 构建

### 依赖

- JDK 17（`scoop install temurin17-jdk`）
- Android SDK：platforms;android-35、build-tools;35.0.0（`scoop install android-clt`
  后用 `sdkmanager` 安装）
- Gradle 9.8.2 + AGP 9.5.0（AGP 8.x 依赖的内部 API 在 Gradle 9.6 被移除，不要降级混搭；
  AGP 9 也不再需要 `org.jetbrains.kotlin.android` 插件）

### 命令

```bash
cd android-client
export JAVA_HOME="$(scoop prefix temurin17-jdk)"
export ANDROID_HOME="$(scoop prefix android-clt)"
# 首次：接受许可
yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager.bat" --licenses
# 安装平台与构建工具
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager.bat" "platforms;android-35" "build-tools;35.0.0"

gradle assembleDebug     # 产出 app/build/outputs/apk/debug/app-debug.apk
gradle assembleRelease   # 需要 android-client/keystore.properties（见下）
```

### 签名（可选，release）

在 `android-client/keystore.properties`（已 gitignore）：

```properties
storeFile=keystore.jks
storePassword=...
keyAlias=grok-remote
keyPassword=...
```

并生成 keystore：

```bash
keytool -genkeypair -v -keystore keystore.jks -alias grok-remote \
  -keyalg RSA -keysize 2048 -validity 10000
```

没有 keystore.properties 时 `assembleRelease` 产出未签名 APK（可用 `apksigner` 手动签）。

## 安装到手机

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

或把 APK 传到手机直接安装（需允许未知来源）。

## 工程结构

```
android-client/
├── app/src/main/java/com/grokapp/remote/
│   ├── MainActivity.kt      # 主界面：配对面板 ↔ 全屏 WebView 切换
│   ├── WebViewSetup.kt      # WebView 设置 + 导航守卫 + 权限授予（麦克风）
│   ├── Connector.kt         # 探活 + 连接动作
│   ├── Pairing.kt           # 二维码/深链解析 + 多电脑配对列表持久化 + /api/health 探活
│   ├── HostList.kt          # 「已保存的电脑」列表（点击切换 / 长按重命名 / 移除）
│   ├── DeepLinks.kt         # grokapp://pair?url=... 深链
│   ├── ScannerActivity.kt   # CameraX + ML Kit 本地扫码
│   ├── ScannerLauncher.kt
│   ├── Ui.kt
│   └── Ui2.kt (in ScannerActivity.kt)
├── app/src/main/res/…       # Material3 主题、布局、adaptive icon
└── app/build.gradle.kts     # minSdk 24 / targetSdk 35
```

## 已知限制（与浏览器镜像一致，非客户端缺陷）

- 文件选择、`pick_directory` 等桌面独占能力在镜像中被明确拒绝（`UNSUPPORTED`）。
- trycloudflare 临时域名每次重启都会变，需要重新扫码（可后续做账号级固定隧道）。
- 写权限分类以桌面端 `mirrorWriteSurface.ts` / `rpc.rs` 为准；客户端不二次放行。

## 故障排查

| 现象 | 原因 | 处理 |
|---|---|---|
| 安装提示「降级」，或点「扫码配对」直接退回桌面 | 装到了更早的 APK（1.0.0 未注册扫码页；旧包只读旧格式配对，会误以为配对丢失） | 只装最新构建的 APK；配对页底部会显示「版本 1.0.4（build 5）」，不符就是装错了 |
| 扫码页黑屏无预览 | 相机权限被拒绝或相机被其它应用占用 | 点「授权相机」；若系统不再弹窗，点「去设置里授权」 |
| 扫码页提示「相机启动失败」 | 无后置摄像头 / CameraX 绑定失败 | 改用「手动输入地址」配对 |
| 扫码提示「二维码内容无效」 | 扫到的不是镜像地址（如普通网页、登录码） | 扫桌面端「设置 → 远程控制 → 手机镜像」面板里的那张码 |
| 配对成功但一直「正在检查主机」 | 手机连不到该地址（不同网络 / 隧道已失效 / 桌面端镜像已停） | 核对 URL 与网络；trycloudflare 域名变了要重新扫码 |
| 语音输入无反应 | 未授予麦克风权限 | 触发一次语音后按提示授权（应用会在 WebView 请求时申请 `RECORD_AUDIO`） |
