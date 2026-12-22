# Glasmio 移植与验收

本次修改基于 [v1.4.1 源码](https://github.com/zsdrssbndd/OriginOS5-Apple-AppLibrary/commit/313a95091ba3eccebd14c5054872f8aecec36914)。桌面仍然通过 DragLayer 接收触摸事件，应用分类、LSPosed 入口和权限保持不变。

## 引入的上游实现

上游为 [NEORUAA/Glasmio 的固定提交](https://github.com/NEORUAA/Glasmio/tree/53cd0dd45f6cd39244bfd060a06a675632c2bcb1)。为保留桌面的 Android View 层级和当前 Kotlin、Android Gradle 插件版本，采用源码接入，未引入 Compose 运行时或示例资源。

| 上游文件 | 接入方式 |
| --- | --- |
| `NativeGlassRefraction.kt` | 保留原文件。LiquidGlassEngine 在 AGSL 中调用位移、色散方向和七波段采样函数。中间平坦区域只采一次，屏幕坐标同时考虑层级缩放和位移。 |
| `HeaderMotion.kt` | 保留阻尼振子和所用弹簧配置，将 Compose 状态改为普通 Kotlin 字段。GlassSpring 由 Choreographer 按屏幕帧时间推进，并读取系统动画时长缩放。 |
| `IosNavigationMotion.kt` | 采用 0.235 秒临界阻尼响应和 0.30 背景视差比例。手势方向、取消、接管和速度预测由 LibraryMotion 及桌面控制器处理。 |

许可证及改动声明在 [META-INF/glasmio](../android/app/src/main/resources/META-INF/glasmio/) 中，也随 APK 分发。

## 可复现的纯 Kotlin 检查

从仓库根目录运行，需 Kotlin 2.x 命令行编译器。

```powershell
$src = "android/app/src/main/java"
kotlinc "$src/io/github/neoruaa/glasmio/scaffold/HeaderMotion.kt" "$src/com/shibo/applibrary/ui/LibraryMotion.kt" "$src/com/shibo/applibrary/model/IconBounds.kt" tools/MotionChecks.kt -include-runtime -d "$env:TEMP/MotionChecks.jar"
java -jar "$env:TEMP/MotionChecks.jar"
```

覆盖半屏拖动、速度反转、取消回到原页、连续右滑交还桌面和反向接管的判断、边界收尾、线性插值、图标透明边界，以及四种帧率下的弹簧收敛。帧率为模拟的时间步长，不能据此判断真机流畅度。

本次调试构建的 Windows 环境中，AAPT2 在直接链接压缩资源时异常退出。因此沿用相同提交的已编译资源和 R 类，重新链接版本清单，用 Gradle 完成 Kotlin 编译、DEX 合并、打包与签名。源码按正常 Gradle 流程配置，无须在其他电脑复制本机缓存。

## v1.5.3 真机复测

在 iQOO 9 上覆盖安装后重启桌面进程，使用静态壁纸和模糊强度 92。用 ADB 的 input swipe 连续右滑两次，每次从 (135, 1370) 滑至 (860, 1370)，用时 180 毫秒。记录系统桌面 gfxinfo framestats 中新增的有效帧。

- 从「社交」文件夹连续返回桌面，三次分别记录 62、60、60 帧，均未超过各自的 FrameDeadline。相邻有效呈现时间间隔约 8.4 毫秒。
- 从资源库连续右滑可以到达倒数第二屏，过程中测到一次约 50 毫秒的间隔，末帧未超时。首次滑入资源库或首次展开分类仍可能出现长帧。
- 测试期间系统刷新节奏有变化。这些数据仅反映上述样本，未验证动态壁纸或其他设备。

## iQOO 9 其他真机检查

- [ ] 从文件夹连续右滑两次，先回资源库再回桌面。重复测试系统边缘返回、快速滑到屏幕边缘、第二次按住不松手，确认桌面和 Dock 可立即点击。
- [ ] 从资源库连续右滑两次，确认桌面图标可点击，随后左滑可重新进入。切换到搜索、长按菜单后重试。
- [ ] 比较透明边距不同的图标，确认展开后同尺寸且未拉伸。分别从左右列及滚动后露出的卡片展开，确认预览图标移动连续，缩回位置正确。
- [ ] 普通桌面翻页、长按整理和上下滑动不触发资源库。末页左滑，轻拖撤销，快滑打开，回弹中再次按住并反向拖动。
- [ ] 从已打开页面右滑，取消后回到资源库。用系统返回和 Home 退出后，桌面图标、Dock 及原有模糊正确恢复。
- [ ] 分别切换亮色、暗色和动态壁纸，观察圆角、图标清晰度及拖动中的边缘折射。若壁纸读取受限，确认仍可正常使用。
- [ ] 第一次展开分类时立即返回，再次打开；滚动到底部后长按图标，确认菜单不会越界。
- [ ] 测试中文、拼音首字母、空搜索和右侧字母定位。调出键盘后取消，再打开应无残留输入。
- [ ] 关闭动画后重试打开、搜索、退出，确认没有透明区域拦截手势。
