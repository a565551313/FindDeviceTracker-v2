# FindDeviceTracker v2（安卓）

对 [FindDeviceTracker](../FindDeviceTracker) 的完全重写：业务接口逻辑原样保留，UI/UX 与信息架构重新设计。

**数据源**：家人/自己其它华为设备的云端定位（`cloud.huawei.com/findDevice/*`），非本机 GPS。
**坐标系**：云端返回 GCJ02，内部同存 GCJ02 + WGS84，按目标地图自动转换（百度 BD09 / 高德·腾讯 GCJ02 / 系统 WGS84）。

---

## 这一版和 v1 的核心区别

v1 的功能方向是对的，问题集中在 **UI/UX 不够专业**。v2 保留全部业务逻辑（登录鉴权、设备列表、共享设备、定位、轮询、坐标转换、活动范围算法），只重做了架构和界面：

| | v1 | v2 |
|---|---|---|
| 登录 | 三种方式并列（账密直连/网页/粘贴Cookie） | **只保留一种**：WebView 包装成原生体验 |
| 导航结构 | 设备列表 / 地图 / 设置 三个独立 Tab | **设备为中心**：首页设备列表 → 设备详情页（地图嵌入）→ 活动范围页 |
| 设备分组 | 不分组 | 按"我的设备"/"联系人共享"分组 |
| 地图入口 | 独立 Tab，需要来回切换 | 嵌入设备详情页，图层开关（位置/轨迹/范围）三选 |
| 轨迹回放 | 无 | 按天时间轴拖拽回放，联动地图高亮 |
| 活动范围展示 | 热力点堆叠（离散点，易显脏） | 半透明凸包色块 + 簇状气泡（到访次数数字） |
| 活动范围页面 | 无独立页面 | 独立页：常去地点列表 + 围栏管理 |
| 免打扰 | 无 | 每设备 + 时间段矩阵式配置 |
| 空状态/异常态 | 报错 Toast | 图标+文案+行动按钮（Cookie 过期直接给"重新登录"按钮）|
| 视觉 | Material 默认外观 | 自定义墨绿色系克制调性，深浅双主题从头设计 |

---

## 已验证可复用、原样迁移的业务逻辑

基础域名：`https://cloud.huawei.com`

### 核心接口（与 v1 完全一致，未改动协议）
| 用途 | 方法 | 路径 |
|---|---|---|
| 设备列表 | POST | `/findDevice/getMobileDeviceList`（tabLocation=2 手机/穿戴，=1 Tag） |
| 联系人/家人共享设备 | POST | `/findDevice/getShareGrantInfo` → `shareGrantInfoList[]` |
| 下发定位（唤醒设备）| POST | `/findDevice/locate` |
| 查询定位结果 | POST | `/findDevice/queryLocateResult`（轮询，`sequence` 递增） |
| 心跳 | GET | `/heartbeatCheck` |
| 响铃/停止 | POST | `/findDevice/portalBellReq` / `portalStopBellReq` |

### 鉴权要点
- Cookie 必须含 `USER_ID`，请求头 `userId` 取其值，`CSRFToken` 头等于同名 Cookie
- `code=401`/`990` 均按登录失效处理
- 设备唯一键：自有设备 `key=deviceId`；共享设备 `key=senderUserId:deviceId`（避免不同联系人分享同型号设备时 deviceId 冲突）
- 批量定位每批最多并发 3 台，避免触发华为限流

### 迁移的模块
- `net/`：CookieStore、HuaweiApi、HuaweiAuth、HuaweiConstants、Models —— 原样迁移，只改包名
- `coord/CoordConverter.kt` —— GCJ02/WGS84/BD09 互转算法，原样迁移
- `range/RangeCalculator.kt` —— 凸包、DBSCAN 聚类、围栏判定算法原样迁移；新增 `clusterBubbles()` 供 v2 新可视化使用
- `maps/` —— 可插拔地图 Provider 架构（百度/高德/腾讯/系统地图 + 注册表 + 导航拉起器），原样迁移
- `service/` —— LocateWorker（WorkManager 周期定位）、TrackForegroundService（前台保活）、Notifier、BootReceiver，原样迁移
- `data/TrackerRepository.kt` —— 重写并扩展：新增常去地点查询、围栏管理、免打扰时间段判断

---

## 新的信息架构

```
登录页（唯一路径：WebView 包装成原生体验，见下）
 ↓ 登录成功
首页（设备总览）
 ├─ "我的设备"分组
 ├─ "XX共享给我"分组（按联系人分组，v1 没有）
 │
 ├─ 点击设备卡片 → 设备详情页
 │    ├─ 大地图（WebView + Leaflet + 高德瓦片，嵌入页面而非独立Tab）
 │    ├─ 图层开关：当前位置 / 历史轨迹 / 活动范围
 │    ├─ 底部时间轴：按天拖拽回放，联动地图高亮
 │    ├─ "立即定位"（唤醒设备）vs "自动刷新"（只读云端，不唤醒）明确分离
 │    └─ 设备专属设置：记录轨迹、事件通知开关
 │
 ├─ 活动范围页（独立页，可从首页快捷卡片或设备详情页进入）
 │    ├─ 常去地点 Tab：到访次数、最近到访时间
 │    └─ 地理围栏 Tab：新增/删除/启停，围栏进出触发通知
 │
 └─ 我的（设置）
      ├─ 登录状态卡片（过期直接给"重新登录"按钮）
      ├─ 外观：浅色/深色/跟随系统
      ├─ 后台采样间隔滑块（5–720 分钟）
      ├─ 通知与免打扰 → 每设备时间段矩阵设置页
      ├─ 隐私与数据
      └─ 关于
```

## 登录方案

华为没有开放第三方登录 API，所有方式本质都基于冒用官方网页/CAS 登录态，无法绕开 WebView。v1 把三种方式都暴露给用户选择，不专业；v2 的做法是**只保留 WebView 一条路径，但包装成原生体验**：

- 隐藏 WebView 自带的地址栏/工具栏，顶部换自定义标题栏
- 直接跳转到登录表单页（`cloud.huawei.com/webFindPhone.html`），不停在华为首页
- 注入 CSS 隐藏扫码登录等无关入口，只留账号密码表单；验证码保持华为原生交互，不做自动识别
- 轮询检测 Cookie 含 `USER_ID` 后自动完成登录并跳转，不需要用户手动确认
- 文案不出现"网页/WebView/Cookie"等技术词汇；失败态用人话提示（"登录遇到问题，请重试"），不暴露错误码

## 可视化重做

- **轨迹**：Leaflet 折线，淡色全量轨迹 + 深色高亮时间轴选中段
- **活动范围凸包**：半透明色块叠加（`fillOpacity: .18`），不用生硬描边多边形
- **常去地点**：簇状气泡 + 到访次数数字，替代 v1 大量离散点堆叠的热力点（这种画法在视觉上最容易显脏）

实现见 `app/src/main/assets/map/map.html`，JS 接口：`updateDevice` / `drawTrack` / `highlightTrack` / `drawHull` / `drawBubbles` / `clearAll` / `setTheme`。

---

## 技术栈（与 v1 一致）

- Kotlin + Jetpack Compose（Material 3 作交互行为基础，视觉外观自定义覆盖）
- OkHttp + Gson（网络）、Room + KSP（数据库）、WorkManager（后台定时定位）、EncryptedSharedPreferences（Cookie/账号加密存储）
- 地图：外部导航走 intent 拉起已装 App（不集成地图 SDK，免 Key）；内嵌地图走 WebView + Leaflet + 高德瓦片
- Android 14 (API 34)

---

## 已知问题 / 排查中

**设备详情页地图空白、定位数据不显示**（截至本文档生成时仍在排查）：

已排查并修复的点：
1. WebView 最初缺少 `webViewClient`，可能导致 asset 加载被系统转手处理 —— 已补上 `WebViewClient` + `loadWithOverviewMode`/`useWideViewPort`/`allowFileAccess`
2. 页面未加载完成时调用 JS 接口会静默失败 —— 新增 `mapReady` 状态门控，只有 `onPageFinished` 后才调用 `updateDevice`/`drawTrack` 等
3. WebView 创建完成时机可能晚于数据加载，导致地图首次渲染为空 —— 新增 `LaunchedEffect(mapReady)` 补一次刷新
4. 已加上 `WebChromeClient.onConsoleMessage`，把地图页内部 JS 报错/日志打到 Logcat（标签 `FDT_MAP_JS`），用于后续排查

**仍待确认**（需要看 Logcat `FDT_MAP_JS` 标签的具体输出才能定位）：
- 模拟器网络环境下，高德瓦片域名（`webrd0{s}.is.autonavi.com`）是否可达
- Leaflet（`leaflet.js`/`leaflet.css`）本身是否正确加载初始化
- `evaluateJavascript` 调用的 JSON 字符串转义是否在某些设备坐标数据上出错

---

## 项目目录

```
FindDeviceTracker-v2/
├── app/src/main/java/com/kiro/finddevicetracker/
│   ├── MainActivity.kt / FindDeviceApplication.kt
│   ├── coord/CoordConverter.kt
│   ├── net/                   HuaweiApi / HuaweiAuth / CookieStore / Models / HuaweiConstants
│   ├── data/                  Entities（Room） / TrackerRepository
│   ├── range/RangeCalculator.kt
│   ├── maps/                  MapProvider 体系 + 四个 Provider + NavLauncher
│   ├── service/                LocateWorker / TrackForegroundService / Notifier / BootReceiver
│   └── ui/
│       ├── theme/              ColorPalette / Theme / Typography（浅深双主题）
│       ├── navigation/         FindDeviceApp（NavHost） / NavDestinations
│       ├── components/         DeviceCard / EmptyState
│       └── screens/             Login / Home / DeviceDetail / ActivityRange /
│                                 Settings / NotificationSettings / PrivacySettings / About
└── app/src/main/assets/map/    map.html（Leaflet + 高德瓦片）/ leaflet.js / leaflet.css
```
