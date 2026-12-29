# OriginOS 5 的 App 资源库

适用于 iQOO 9、OriginOS 5 和 Android 15。模块基于 libxposed API 101，保留系统桌面 `com.bbk.launcher2`。在最后一屏继续向左滑动进入资源库，向右滑动返回。

## v1.7.0 · Kyant0 液态玻璃光学与 Mochi 弹簧动效

**[前往 v1.7.0 Release 下载](https://github.com/zsdrssbndd/OriginOS5-Apple-AppLibrary/releases/tag/v1.7.0)** · **[直接下载 AppleAppLibrary-LSPosed.apk](https://github.com/zsdrssbndd/OriginOS5-Apple-AppLibrary/raw/main/dist/AppleAppLibrary-LSPosed.apk)**　版本码 15 · 包名 `com.shibo.applibrary`

- **Kyant0/AndroidLiquidGlass 原生 AGSL 光学透镜**：保持纯原生 Android View + AGSL `RuntimeShader` + 硬件 `RenderEffect` 架构（零 Jetpack Compose 运行时注入），移植 [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) 7 波段光谱色散凸透镜（`RoundedRectSDF`、`circleMap`、向内折射与 `vibrancy()` 色彩增强）及裁剪后的 `BlendMode.PLUS` 45° SDF 高光边；双层壁纸缓存同时保留柔和整页背景与 `540px` 轻柔微模糊光学透镜底图，悬浮搜索胶囊同步升级半屏级实时滚过采样条，折射自然柔和、亮色/雪景壁纸下防过曝无刺眼白边。
- **收紧大文件夹同心圆角比例**：将分类大文件夹（`AppLibraryPodView`）圆角收紧至更利落的 `16.4%`（`24–26dp`），与内部图标圆角和留白形成同心几何比例，并同步驱动透镜 SDF 与高光描边。
- **Mochi Compose Q 弹弹簧物理与按压节奏**：移植 [feice11/mochi-compose](https://github.com/feice11/mochi-compose) 弹簧物理档位（`Page`、`Present`、`Pop`、`Control`、`Settle`、`QuickSettle`、`ElasticRebound`、`PressDown` / `PressRelease`），在文件夹/搜索展开、长按菜单弹出、按压回弹及下拉取消/底部橡皮筋回弹中保留速度继承与自然 Q 弹过冲，同时保持 1:1 推挤翻页与文件夹关闭零重影临界阻尼；新增滚动容器内 `90ms` 延迟防误触按压与 `90ms` 快点脉冲回弹（`MochiPressRhythm`），并尊重系统减弱动态效果。
- **Apache-2.0 致谢与文档**：随 APK 附带 `Kyant0/AndroidLiquidGlass` 与 `feice11/mochi-compose` 声明，完整移植说明见 [Kyant0 液态玻璃与 Mochi 动效文档](docs/KyantLiquidGlass-MochiMotion.md)。

可从同签名旧版直接覆盖安装（无需先卸载，**只需重启系统桌面，无需重启手机**）。更新前请确认临时 Root 与 LSPosed 正常运行，核对系统桌面 `com.bbk.launcher2` 与模块自身 `com.shibo.applibrary` 作用域后，在模块内点击「刷新并重启 OriginOS 桌面生效」。

SHA-256: `8b8f385aa1655ed7b86b5135fa4e8e836d2b31220cef530497309a06defdb51d`

## v1.6.0 · iOS 27 Liquid Glass UI 与动效

**[前往 v1.6.0 Release 下载](https://github.com/zsdrssbndd/OriginOS5-Apple-AppLibrary/releases/tag/v1.6.0)**　版本码 14 · 包名 `com.shibo.applibrary`

- **Glasmio v0.1.7 原生材质光学方程**：基于纯原生 Android View + AGSL `RuntimeShader` + 硬件 `RenderEffect`（零 Compose 运行时注入），接入 Glasmio v0.1.7 还原的 QuartzCore `maxLuma` 亮度/色度保持变换、外折射边缘混合、饱和度增强与 360° 玻璃倒角及对角菲涅尔高光边。
- **悬浮搜索胶囊实时滚过折射**：分类网格支持直接从悬浮搜索胶囊下方滚过并柔和融入状态栏顶部淡出区；内置零帧分配离屏采样器（`LiveGlassStripCapture`），仅在图标经过胶囊后方时捕捉局部模糊切片并送入 AGSL 凸透镜折射与色散着色器，静止与横向滑页时零 CPU 额外开销。
- **通透液态玻璃分类卡片**：升级连续大圆角与内部留白比例，采用通透高光玻璃材质取代灰暗底色，搭配微弹性按压反馈与跟随手指的高光晕散，在亮色/浅色壁纸下同样清晰立体。
- **透光壁纸自适应展开文件夹背景**：完整保留 v1.5.6 逐图标共享元素飞入飞出、临界阻尼可逆弹簧与景深缩放，将展开背景升级为保留壁纸色彩层次的透光磨砂纱幕，并补充退场网格柔和景深模糊。
- **实时模糊进出搜索转场与精修 A–Z 列表**：进入/退出搜索及顶部下拉预过渡时，分类网格通过硬件 `RenderEffect` 实时平滑模糊/去模糊（静止自动清除零 GPU 占用）；搜索胶囊以零重排（layout-free）方式向左平滑收窄并浮现简洁白色无边框「取消」按钮；同步优化 A–Z 列表分隔线、字母索引条、长按液态玻璃菜单与模块内 `PreviewActivity` 预览体验。

可从同签名旧版直接覆盖安装（无需先卸载，**只需重启系统桌面，无需重启手机**）。更新前请确认临时 Root 与 LSPosed 正常运行，核对系统桌面 `com.bbk.launcher2` 与模块自身 `com.shibo.applibrary` 作用域后，在模块内点击「刷新并重启 OriginOS 桌面生效」。

SHA-256: `d8b379cd73b20ce68a197d66a4b4b9a95a72af22d736199b62c258f8e6c08fee`

## v1.5.6 · 逐图标文件夹缩放动画与顶部搜索栏精简

**[前往 v1.5.6 Release 下载](https://github.com/zsdrssbndd/OriginOS5-Apple-AppLibrary/releases/tag/v1.5.6)**　版本码 13 · 包名 `com.shibo.applibrary`

- **逐图标共享元素文件夹展开与收回动画**：展开或关闭分类文件夹时，不再整体缩放单个方框；卡片内前 3 个大图标与右下角 2×2 小图标组各自独立从原位缩放飞入 4 列网格对应槽位，超出预览的图标从 2×2 区域中心柔和缩放显隐；展开期间隐藏源卡片对应预览图标，杜绝重影，并使用无边框全屏暗色磨砂背景；列表向下滚动后关闭仍保持当前可见图标直接飞回而不跳回首行。
- **背景分类网格景深缩放与淡出**：展开文件夹时，背景 App 资源库网格与搜索胶囊整体平滑向景深缩小（`1.0 -> 0.89`）并在前半程干净淡出；关闭时完全对称地放大回归至 `1.0` 与原透明度。
- **标题与图标名称分阶段淡入淡出 + 临界阻尼弹簧**：采用无回弹临界阻尼 `GlassSpring` 物理曲线（约 340ms 视觉落位），图标名称在高速飞行初期隐藏并在落位阶段渐显（关闭时最先淡出防文字缩放抖动），大标题中后段微升微缩放淡入；支持展开/关闭途中随时返回、点空白或再点卡片无缝反向衔接，保持连续速度与透明度。
- **顶部搜索栏精简**：移除搜索胶囊右侧附加的应用数量数字，统一显示简洁的「App 资源库」（仍保留长按刷新与页内顶部下拉搜索）。

可从同签名旧版直接覆盖安装（无需先卸载，**只需重启系统桌面，无需重启手机**）。更新前请确认临时 Root 与 LSPosed 正常运行，核对系统桌面 `com.bbk.launcher2` 与模块自身 `com.shibo.applibrary` 作用域后，在模块内点击「刷新并重启 OriginOS 桌面生效」。

SHA-256: `4f12e88aa502664d2e65f75b83b8f0a69ed1ccf58790051838bf90a3ab548c23`

## v1.5.5 · 1:1 平滑推开转场与页内顶部下拉搜索

**[前往 v1.5.5 Release 下载](https://github.com/zsdrssbndd/OriginOS5-Apple-AppLibrary/releases/tag/v1.5.5)**　版本码 12 · 包名 `com.shibo.applibrary`

- **1:1 平滑推开页面转场**：进入或退出 App 资源库时，桌面、Dock 与页码指示器与资源库页面保持 1:1 同步平推，不再缩放或重叠；壁纸模糊背景层下沉至桌面下方，转场过程中保持可见桌面图标清晰。
- **App 资源库页内顶部下拉搜索**：在资源库主网格页顶部（分类列表位于顶部或搜索胶囊/顶部区域）下拉即可进入搜索，自动聚焦搜索框并弹出系统软键盘；点击搜索胶囊继续可用。
- **跟手预过渡与无缝弹簧衔接动画**：下拉时分类网格平滑阻尼下移并柔和退让，搜索胶囊高亮微放大并伴随阈值触感反馈；未过阈值松手自然弹簧回弹归位，过阈值松手零跳变衔接搜索展开与反向退出动画。
- **边界与原生手势隔离**：保留顶部状态栏下拉区（正常呼出系统通知/控制中心），向下浏览后再滑回顶部不误触发搜索，底部上滑不触发搜索，OriginOS 桌面原有上下滑动手势保持不变。
- **完整保留 v1.5.4 修复**：包含系统桌面激活探测、LauncherApps 与 PackageManager 应用清单合并回退、搜索栏应用数量展示及长按刷新。

可从同签名旧版直接覆盖安装（无需先卸载，**只需重启系统桌面，无需重启手机**）。更新前请确认临时 Root 与 LSPosed 正常运行，核对系统桌面 `com.bbk.launcher2` 与模块自身 `com.shibo.applibrary` 作用域后，在模块内点击「刷新并重启 OriginOS 桌面生效」。

SHA-256: `8e36d913b1a3b1c0a6dbe5cd7b7d061696680b1d271ccc820685de45601b8bb4`

## v1.5.4 · 激活状态与应用列表修复（测试版）

**[下载 v1.5.4 测试版 APK](https://github.com/zsdrssbndd/OriginOS5-Apple-AppLibrary/releases/tag/v1.5.4)**　版本码 11 · 包名 `com.shibo.applibrary`

- 使用系统桌面响应探测模块是否已加载，区分已激活、已关闭、需重启桌面和待确认。
- 合并 LauncherApps 和 PackageManager 的应用查询结果，补充应用图标和标签回退机制。
- 搜索栏显示应用数量，长按可刷新；应用读取失败时保留原列表并提示重试。

更新前确认 Root 与 LSPosed 正常运行。可从同签名的 v1.5.3 覆盖安装，核对系统桌面和模块自身作用域，点击「刷新并重启 OriginOS 桌面生效」，无需重启手机。安装后检查激活状态、应用数量和长按搜索栏刷新功能。

本测试包已编译并验证签名与 SHA-256，尚未确认在 iQOO 9 上安装或验证本次修复。稳定发布版仍为 v1.5.3。

SHA-256: `430ecc3a60d6c2142d03fdb53fdb9784c6101976ac0c0732e14fc35d49ca5f46`

## 更新到 v1.5.3

**[下载 AppleAppLibrary-LSPosed.apk](https://github.com/zsdrssbndd/OriginOS5-Apple-AppLibrary/raw/07f417f3d45312737ef7217bd93319b3ecaa9ce9/dist/AppleAppLibrary-LSPosed.apk)**　版本码 10 · 包名 `com.shibo.applibrary`

从本仓库的 v1.5.0、v1.5.1 或 v1.5.2 更新时，可直接覆盖安装，无需逐版升级。**安装后只需重启系统桌面，无需重启手机。** 使用临时 Root 的用户请先确认 Root 和 LSPosed 仍在运行。

1. **覆盖安装。** 在手机上打开下载的 APK，按系统提示选择「更新」或「继续安装」。无需先卸载，原有设置会保留。
2. **核对作用域。** 打开 LSPosed，确认「Apple App 资源库」已启用，作用域勾选「系统桌面」`com.bbk.launcher2` 和模块自身 `com.shibo.applibrary`。首次安装也按此设置。
3. **加载新版。** 打开「Apple App 资源库」，确认「启用桌面最右页 App 资源库」已开启。点「刷新并重启 OriginOS 桌面生效」，如出现 Root 提示，确认请求来自本模块后授权。等桌面图标重新出现。
4. **检查效果。** 在系统的应用信息里确认版本为 `1.5.3`。滑到桌面最后一屏，再向左滑进入资源库。点分类右下角的小图标组展开文件夹，连续向右滑两次，第一次收回文件夹，第二次回到桌面。

### 常见问题与停用方法

- **新版本已安装，图标仍大小不一。** 桌面进程可能还在运行旧代码。检查模块的 Root 授权，重新执行第 3 步。「立即预览苹果 App 资源库」只打开预览，不会重新加载桌面模块。
- **系统提示签名冲突。** 先保留已安装的版本，核对安装包来源。自行编译的 APK 可能使用不同证书，需用与旧版签名一致的安装包覆盖。
- **需要恢复原生桌面。** 在 LSPosed 中停用本模块，再重启系统桌面。无需清除系统桌面数据。

<details>
<summary>核对 v1.5.3 安装包的 SHA-256</summary>

```text
e2e9e5ac07a58be22bab7b338c331b34c329ac002c34d0c049f95963341016d5
```

</details>

## v1.5.3 · 滑动时的壁纸模糊

- 静态壁纸可读取时，在后台生成一张低分辨率的模糊底图。滑动时只改变底图透明度，保留分类卡片的折射效果。
- 更换壁纸或调整模糊半径后会更新缓存。动态壁纸或无法取得底图时仍使用系统窗口模糊。

## v1.5.2 · 连续右滑

- 资源库收回过半后，在已露出的桌面区域再次右滑，可以直接翻到上一屏。反向左滑仍能接管过渡。
- 页面距终点不足一个像素且仍在靠近终点时结束动画。保留最近打开的一个文件夹布局，避免在关闭的最后一帧移除全部图标。
- 安装更新后需重新启动系统桌面进程，才能让 LSPosed 加载新代码。

## v1.5.1 · 连续返回与文件夹动画

- 连续向右滑动时，第二次按下不会打断正在进行的退出动画。反向拖过触摸阈值后才会接管，滑到页面边界就交还触摸。
- 文件夹从点击的卡片位置线性展开，默认用时 260 毫秒。展开途中返回会从当前进度缩回。向下滚动后关闭时，当前内容整体缩回卡片，避免跳回首行。
- 自动裁掉图标的透明边距，保留原始比例。展开后使用等大的四列图标，最大边长为 56 dp。

## Glasmio 与资源库交互

- 手指移动多少，资源库页面就移动多少，桌面、Dock 与页码指示器以 1:1 同步向左推开（模糊背景层位于桌面下方）。松手时结合速度和距离决定打开或收回，回弹途中反向拖动可以从当前位置接管。
- 顶部搜索框、双列分类和图标菜单使用 [Glasmio 的折射与色散着色器](https://github.com/NEORUAA/Glasmio/blob/53cd0dd45f6cd39244bfd060a06a675632c2bcb1/glasmio-glass/src/main/java/io/github/neoruaa/glasmio/glass/render/optics/NativeGlassRefraction.kt)。按压时高光跟随手指。壁纸不可读取时改用半透明渐变，着色器不可用时保留基础圆角背景。
- 点分类内的大图标直接打开应用，点右下角小图标组从原卡片位置展开。长按菜单贴近图标，在屏幕下方会改向上展开。
- 点击顶部胶囊，或在搜索胶囊与网格顶部下拉，即可带跟手预过渡与无缝弹簧动画打开搜索并自动弹出软键盘。输入框缩短并显示取消按钮，字母列表复用可见行。支持中文、拼音、首字母及包名。
- 直接沿用 v1.4.1 的分类规则和系统桌面作用域。建议排序需要系统使用情况数据，无法读取时采用原有回退规则。

## 开发

使用 JDK 17、Android SDK 35 和仓库内的 Gradle Wrapper。在 Windows 上执行以下命令。

```powershell
cd android
.\gradlew.bat :app:assembleDebug
```

生成文件位于 `android/app/build/outputs/apk/debug/app-debug.apk`。自行编译会使用本机签名。覆盖安装需要签名与已安装版本一致。

[Glasmio 移植说明与测试清单](docs/Glasmio.md) 与 [Kyant0 液态玻璃与 Mochi 动效说明](docs/KyantLiquidGlass-MochiMotion.md) 记录了上游源码版本、验证范围及真机检查步骤。

## 贡献者

| 贡献者 | 参与内容 |
| --- | --- |
| [@zsdrssbndd](https://github.com/zsdrssbndd) | 项目作者与维护者 |
| ChatGPT（OpenAI Codex） | 协助移植 Glasmio 液态玻璃效果、优化手势与转场动画，并编写动画测试 |
| Google Antigravity | AI 辅助开发 |
