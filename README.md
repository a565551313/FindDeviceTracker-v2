# FindDeviceTracker v2（安卓）

基于华为云「查找设备」门户接口（`cloud.huawei.com`）的设备定位与轨迹管理工具。

**数据源**：家人/自己其它华为设备的云端定位，非本机 GPS。  
**坐标系**：云端返回 GCJ02，内部同存 GCJ02 + WGS84，按目标地图自动转换（百度 BD09 / 高德·腾讯 GCJ02 / 系统 WGS84）。

---

## 核心特性

- **设备为中心的导航架构**：登录页 → 设备总览（分组展示我的设备/家人共享设备）→ 设备详情（内嵌地图与历史回放）→ 活动范围与围栏
- **优雅内嵌地图**：WebView + Leaflet + 高德瓦片（免 Key），支持当前位置、历史轨迹、活动范围凸包与常去地点簇状气泡
- **深浅双色主题**：全局联动（含 Compose 原生界面与 Leaflet 地图 HUD）
- **后台高保活同步**：兼容 Android 14（API 34）前台服务与 WorkManager 周期定时定位
- **免打扰矩阵**：按设备与时间段独立配置免打扰规则（支持跨午夜时间段与工作日/周末筛选）
- **现代化工程**：Gradle Version Catalog 依赖统一管理 + 单元测试覆盖核心算法与业务逻辑 + GitHub Actions CI

---

## 这一版和 v1 的核心区别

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
| 异常处理 | 报错 Toast | 人话空状态与异常引导卡片（Cookie 过期一键重登）|
| 视觉 | Material 默认外观 | 自定义墨绿色系克制调性，深浅双主题一等公民 |

---

## 架构与数据流

```
+-----------------------------------------------------------+
|                   华为云查找设备门户                      |
| (cloud.huawei.com / id1.cloud.huawei.com CAS 网关)       |
+-----------------------------------------------------------+
                             |  HTTPS (OkHttp / CookieStore)
                             v
+-----------------------------------------------------------+
|              数据层 (TrackerRepository)                    |
|   - Room 数据库 (设备/轨迹点/地理围栏/免打扰规则)         |
|   - 坐标转换 (GCJ02 / WGS84 / BD09)                       |
|   - 活动范围计算 (凸包 ConvexHull / DBSCAN 聚类)          |
+-----------------------------------------------------------+
        |                                        |
        v                                        v
+-----------------------+              +--------------------+
| 后台服务              |              | UI 层 (Compose)    |
| - LocateWorker        |              | - HomeScreen       |
| - TrackForegroundSvc  |              | - DeviceDetail     |
| - Notifier            |              | - ActivityRange    |
| - BootReceiver        |              | - SettingsScreen   |
+-----------------------+              +--------------------+
                                                 |
                                                 v
                                       +--------------------+
                                       | 内嵌地图 (WebView) |
                                       | Leaflet + 高德瓦片 |
                                       +--------------------+
```

---

## 开发与编译构建指南

### 环境要求
- **JDK**：Java 17 或以上
- **Android SDK**：API 34（Android 14）
- **Gradle**：8.5+（建议直接使用自带 `gradlew`）

### 编译与测试命令
```bash
# 给予脚本执行权限
chmod +x gradlew

# 执行单元测试
./gradlew testDebugUnitTest

# 构建 Debug APK
./gradlew assembleDebug

# 构建 Release APK
./gradlew assembleRelease
```

---

## 模块结构

```
FindDeviceTracker-v2/
├── gradle/
│   └── libs.versions.toml              # Gradle Version Catalog 依赖统一版本管理
├── .github/workflows/
│   └── ci.yml                          # GitHub Actions 自动化测试与构建工作流
├── app/src/main/
│   ├── AndroidManifest.xml             # Android 14 规范配置
│   ├── assets/map/
│   │   ├── map.html                    # Leaflet 地图核心（免外置图元依赖，纯 CSS 标记）
│   │   ├── leaflet.js
│   │   └── leaflet.css
│   └── java/com/kiro/finddevicetracker/
│       ├── FindDeviceApplication.kt    # 全局 Application & 单例注入
│       ├── MainActivity.kt             # 单 Activity & 主题状态联动
│       ├── coord/CoordConverter.kt     # GCJ02 / WGS84 / BD09 坐标系高精度互转
│       ├── net/                        # 华为云 API 协议客户端与 Cookie 加密存储
│       ├── data/                       # Room 数据库实体、DAO 与 Repository
│       ├── range/RangeCalculator.kt    # 凸包、DBSCAN 聚类与围栏判定算法
│       ├── maps/                       # 可插拔地图 Provider 体系与 Intent 导航
│       ├── service/                    # WorkManager 定位任务、前台服务与开机监听
│       └── ui/
│           ├── theme/                  # 墨绿主题色系、深浅配色与 Typography
│           ├── navigation/             # 页面导航路由与鉴权拦截
│           ├── components/             # 设备卡片、空状态组件、电量指示器
│           └── screens/                # 8 个业务屏幕
└── app/src/test/                       # 完整的单元测试套件（坐标转换、算法、免打扰、Cookie 解析等）
```
