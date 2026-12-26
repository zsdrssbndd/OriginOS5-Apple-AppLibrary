# OriginOS 5 的 App 资源库

适用于 iQOO 9、OriginOS 5 和 Android 15。模块基于 libxposed API 101，保留系统桌面 `com.bbk.launcher2`。在最后一屏继续向左滑动进入资源库，向右滑动返回。

## v1.5.5 · 1:1 平滑推开转场与页内顶部下拉搜索

**[前往 v1.5.5 Release 下载](https://github.com/zsdrssbndd/OriginOS5-Apple-AppLibrary/releases/tag/v1.5.5)** · **[直接下载 AppleAppLibrary-LSPosed.apk](https://github.com/zsdrssbndd/OriginOS5-Apple-AppLibrary/raw/main/dist/AppleAppLibrary-LSPosed.apk)**　版本码 12 · 包名 `com.shibo.applibrary`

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

[移植说明与测试清单](docs/Glasmio.md)记录了源码版本、验证范围及真机检查步骤。

## 贡献者

| 贡献者 | 参与内容 |
| --- | --- |
| [@zsdrssbndd](https://github.com/zsdrssbndd) | 项目作者与维护者 |
| ChatGPT（OpenAI Codex） | 协助移植 Glasmio 液态玻璃效果、优化手势与转场动画，并编写动画测试 |
| Google Antigravity | AI 辅助开发 |
