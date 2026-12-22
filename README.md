# OriginOS 5 的 App 资源库

适用于 iQOO 9、OriginOS 5 和 Android 15。模块基于 libxposed API 101，保留系统桌面 `com.bbk.launcher2`。在最后一屏继续向左滑动进入资源库，向右滑动返回。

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

- 手指移动多少，资源库页面就移动多少。桌面和 Dock 以页面位移的 30% 向左退场。松手时结合速度和距离决定打开或收回，回弹途中反向拖动可以从当前位置接管。
- 顶部搜索框、双列分类和图标菜单使用 [Glasmio 的折射与色散着色器](https://github.com/NEORUAA/Glasmio/blob/53cd0dd45f6cd39244bfd060a06a675632c2bcb1/glasmio-glass/src/main/java/io/github/neoruaa/glasmio/glass/render/optics/NativeGlassRefraction.kt)。按压时高光跟随手指。壁纸不可读取时改用半透明渐变，着色器不可用时保留基础圆角背景。
- 点分类内的大图标直接打开应用，点右下角小图标组从原卡片位置展开。长按菜单贴近图标，在屏幕下方会改向上展开。
- 点击顶部胶囊或在网格顶部下拉打开搜索。输入框缩短并显示取消按钮，字母列表复用可见行。支持中文、拼音、首字母及包名。
- 直接沿用 v1.4.1 的分类规则和系统桌面作用域。建议排序需要系统使用情况数据，无法读取时采用原有回退规则。

## 安装或更新

1. 安装 [AppleAppLibrary-LSPosed.apk](dist/AppleAppLibrary-LSPosed.apk)。包名为 `com.shibo.applibrary`，版本码为 10。当前文件使用 Android 调试签名，和本仓库 v1.5.0 安装包证书相同。
2. 先打开模块，点「立即预览苹果 App 资源库」。预览可以测试搜索、分类、菜单和右滑退出，桌面联动需要下一步。
3. 在支持 API 101 的 LSPosed 中启用模块，勾选系统桌面 `com.bbk.launcher2` 和模块自身，回到模块点「刷新并重启 OriginOS 桌面生效」。使用临时 Root 时无需为此次更新重启整台手机。
4. 回到最后一页，向左滑动。要停用时，在 LSPosed 中关闭模块并重新启动系统桌面。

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
