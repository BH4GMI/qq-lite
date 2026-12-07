# QQ极速精简 (QQ Lite)

针对 QQ `9.3.25` 的轻量级 LSPosed 模块（基于 `libxposed` API 101），聚焦**冷启动加速、后台省电、内存精简与重型业务裁剪**。

## 核心功能

1. **冷启动 DAG 裁剪**（`StartupOptHooks`）
   - 拦截 `NtStartupDispatcher` 非必要启动任务（保留完整依赖链回调，不卡死启动流程）：
     - 小程序：`WxMiniInitTask`、`WxMiniMainInitTask`、`MiniBoxInitTask`
     - 重型框架/预加载：`QShadowInitTask`、`RFWInitTask`、`GroupVideoInitTask`、`BrowserPreloadTask`、`BrowserGlobalSettingTask`、`TabSdkInitTask`、`NoLoginTabInitTask`、`TuxSdkInitTask`、`ArgusPreloadTask`
     - 监控与埋点上报：`BeaconSDKInitTask`、`DtSdkInitTask`、`LoadAllDtSampleConfigTask`、`CrashInitTask`、`NativeMonitorTask`、`RdmInitTask`、`MSFBuglyABTagInitTask`、`MatrixBatteryInitTask`、`MonitorInitTask`、`Dex2oatMonitorTask`、`MMKVMonitorTask`、`RaftKitInitTask`

2. **重型模块彻底删除**（`ModuleBlockHooks`）
   - **小程序 / 小游戏 / QQ经典农场**：拦截页面跳转、入口处理器、`bindService`/`startService`（禁止拉起 `Ilink2Service` 及 `:mini`/`:wxa_container` 子进程），并移除消息列表二楼下拉小程序抽屉（`MiniAppRefreshPart`）。
   - **小世界 (`QCircle`) / 频道 (`Guild`) / 超级QQ秀 (`ZPlan`) / 脑洞秀 / 漫剧**：禁用后台初始化、入口跳转与非必要服务。
   - **广告 SDK (`GDT` / `Tangram`) & 端侧推理 (`QNE` / `OPR`)**：跳过初始化与 SO 加载。

3. **按需懒加载**（`LazyLocationMapHooks` & `ModuleBlockHooks`）
   - **底部「动态」Tab**：将 `LEBA` 聚合页直接重定向至原生 `QZONE`（`QzoneFrame`）空间动态，仅点击 Tab 时加载。
   - **地图与定位引擎**（`txmapengine`、`tencentloc`、`tencentlocsapp`）：冷启动与后台拦截 SO 加载与静默 `requestLocationUpdates`，仅在打开位置/地图界面时自动放行。
   - **视频下载代理**（`DownloadProxy`）：仅在进入视频/媒体/空间界面时放行加载。

## 构建说明

在项目根目录创建 `keystore.properties`（可选，未配置时 Release 自动回退 debug 签名）：

```properties
storeFile=/path/to/keystore
storePassword=***
keyAlias=***
keyPassword=***
```

使用 Gradle 构建：

```bash
gradle assembleRelease
```
