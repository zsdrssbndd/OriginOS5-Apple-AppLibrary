# Kyant0 AndroidLiquidGlass & Mochi Compose 移植说明

在保持 LSPosed 原生 Android View 架构（**零 Jetpack Compose 运行时注入**）的前提下，本模块将以下两个 Apache-2.0 上游项目的核心光学与物理动效算法移植至 `com.bbk.launcher2` 宿主环境：

## 1. Kyant0/AndroidLiquidGlass（Copyright 2025 Kyant, Apache-2.0）

- 上游仓库：[Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)
- 移植文件：`KyantLiquidGlassShaders.kt`、`LiquidGlassEngine.kt`
- 光学管线升级：
  - **柔和高细节微模糊光学采样源**：`LiquidGlassBackdropCache` 保留柔和模糊的整页背景图（`cachedPageBackdropBitmap`）的同时，单独维护约 `540px` 宽、3px（约 4–5dp 等效）柔滑微模糊的壁纸图（`cachedGlassLensBitmap`）供液态玻璃透镜采样；悬浮搜索胶囊的 `LiveGlassStripCapture` 同步升级至半屏级清晰度与轻柔光学微模糊，折射自然不生硬。
  - **柔和 7 波段光谱色散凸透镜**：移植 `RoundedRectSDF`、`circleMap(x) = 1 - sqrt(1 - x²)`、`RoundedRectRefractionWithDispersionShaderString`（向内折射 `-refractionAmount`，卡片 `14dp/22dp/depth 0.65/chroma 0.42`，胶囊 `11dp/20dp/depth 0.65/chroma 0.48`）。
  - **`vibrancy()` 自然色彩增强与超清底色**：采用 Kyant0 `ColorFilter.kt` 精确矩阵（`0.213 / 0.715 / 0.072`，自然饱和度 `1.22–1.30`）配合极低雾度表面着色。
  - **`BlendMode.PLUS` 45° SDF 高光切割边**：移植 `DefaultHighlightShaderString`（`BlendMode.PLUS` 叠加）与 `AmbientHighlightShaderString`（方向性边缘对比，保证在雪景等亮色壁纸上轮廓依然锐利）。
- 大文件夹圆角比例收紧：分类卡片（`AppLibraryPodView`）圆角由 `~23.2%` 调整为 `~16.4%`（限制在 `24dp–26dp`），与内部图标圆角和内边距形成同心比例（`outerRadius ≈ innerIconRadius + innerPad`），并同步驱动着色器 SDF 与高光描边。

## 2. feice11/mochi-compose（Copyright 2026 mochi-compose contributors, Apache-2.0）

- 上游仓库：[feice11/mochi-compose](https://github.com/feice11/mochi-compose)
- 移植文件：`MochiMotion.kt`、`MochiPressRhythm.kt`、`GlassSpring.kt`、`LibraryMotion.kt`
- 弹簧物理档位（单位质量 `m = 1`，刚度 `k = (2π / response)²`）：
  - `Page` (`0.42s, 1.00`)：桌面 ↔ 资源库 1:1 推挤翻页落位（临界阻尼，无露边回弹）
  - `Present` (`0.40s, 0.72`)：文件夹展开与搜索展开（空间位移/缩放保留清晰 Q 弹过冲，仅约束透明度/模糊/裁剪）
  - `Pop` (`0.36s, 0.64`)：长按菜单气泡感弹出
  - `Control` (`0.34s, 0.70`)：控件与搜索胶囊形态切换
  - `Settle` (`0.28s, 1.00`)：文件夹收起、搜索退出（临界阻尼零重影落位）
  - `QuickSettle` (`0.16s, 1.00`)：长按菜单快速收束
  - `ElasticRebound` (`0.32s, 0.72`)：下拉取消回弹与底部橡皮筋回弹
  - `Bounce` (`0.34s, 0.55`) / `PressDown` (`0.22s, 0.52`) / `PressRelease` (`0.40s, 0.48`)：明显果冻感弹性按压与越过 `1.0` 的回弹反馈
- 按压节奏（`MochiPressRhythm`）：
  - 滚动容器内元素（分类卡片、图标、展开文件夹图标）：`ACTION_DOWN` 后延迟 `90ms` 再触发按压缩放与触摸光斑，滚动接管立即取消；快点（`<90ms` 抬手）补齐完整 `90ms` 脉冲按压与 `PressRelease` 回弹。
  - 滚动容器外元素（悬浮搜索胶囊、取消按钮、菜单项）：按下即刻响应。
- 完整尊重系统减弱动态效果（`Settings.Global.ANIMATOR_DURATION_SCALE == 0` 直接落位）。

## 许可证声明

完整第三方声明随 APK 分发在：
- `android/app/src/main/resources/META-INF/kyant-liquid-glass/NOTICE.txt`
- `android/app/src/main/resources/META-INF/mochi-compose/NOTICE.txt`
- `android/app/src/main/resources/META-INF/glasmio/NOTICE.txt` 与 `Apache-2.0.txt`
