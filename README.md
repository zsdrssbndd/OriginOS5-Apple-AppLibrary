# OriginOS 5 Apple App Library (苹果 App 资源库 LSPosed 模块)

为 **iQOO / vivo OriginOS 5 (Android 15)** 打造的 **原版 iOS 风格 App 资源库** LSPosed 模块（基于现代 `libxposed:api:101`）。

在 OriginOS 桌面（`com.bbk.launcher2`）滑动到最右侧页面后继续向左滑，即可 1:1 跟手滑出原版 iOS App 资源库，享受实时壁纸底层毛玻璃、2×2 分类文件夹与 A–Z 拼音字母检索体验。

## 主要特性

- **1:1 跟手滑动切换**：在桌面最后一页向左滑动，桌面与底部 Dock 平滑左移，App 资源库从右侧跟手滑入；支持向右滑、系统返回手势、Home 键平滑退出。
- **实时硬件壁纸毛玻璃**：调用 Android 12–15 `FLAG_BLUR_BEHIND` 实时渲染桌面壁纸高斯模糊。
- **原版 iOS 2×2 分类文件夹**：
  - 顶部居中毛玻璃胶囊搜索栏（`App 资源库`），适配灵动岛安全间距。
  - 首行固定 **`建议`**（基于系统使用情况统计）与 **`最近添加`**（按安装时间倒序）。
  - 内置中英文常用 App 智能分类引擎（社交、效率与财务、游戏、实用工具、娱乐、信息与阅读、创意、购物与美食、出行、健康与健美，「其他」自动置底）。
  - 单个分类 ≤4 个应用时 4 个图标均可直接点开；超过 4 个时右下角展示 **2×2 迷你缩略图组**，点击弹性放大展开 4 列完整分类视图。
- **A–Z 字母检索与下拉列表**：点击搜索栏或在资源库顶部下拉进入 A–Z 分组列表，支持中文、英文、全拼及拼音首字母搜索，右侧提供带震动反馈的 `A–Z#` 快捷索引条。
- **长按触感菜单**：长按图标弹出 iOS 毛玻璃菜单（应用信息、卸载 App、刷新资源库）。

## 环境要求

- Android 13–15（已在 **iQOO 9 / OriginOS 5 / Android 15** 实测）
- KernelSU / Magisk + Zygisk + **LSPosed**（支持 `libxposed API 101`）

## 安装与使用

1. 前往 [Releases](https://github.com/zsdrssbndd/OriginOS5-Apple-AppLibrary/releases) 下载 `AppleAppLibrary-LSPosed.apk` 并安装。
2. 打开 **LSPosed 管理器 → 模块 → Apple App 资源库**，启用模块并确认已勾选作用域：`系统桌面 (com.bbk.launcher2)` 与模块自身。
3. 打开 **Apple App 资源库**，点击 **「刷新并重启 OriginOS 桌面生效」**（或手动强行停止一次系统桌面）。
4. 回到桌面滑到最右一页，继续向左滑动即可唤出苹果 App 资源库。

## 本地编译

```bash
cd android
./gradlew assembleDebug
```
