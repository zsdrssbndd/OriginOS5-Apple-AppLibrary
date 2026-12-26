package com.shibo.applibrary.model

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.ComponentName
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Process
import android.util.Log
import java.util.Locale

object AppCategoryEngine {

    const val CAT_SUGGESTIONS = "suggestions"
    const val CAT_RECENTLY_ADDED = "recently_added"
    const val CAT_SOCIAL = "social"
    const val CAT_UTILITIES = "utilities"
    const val CAT_PRODUCTIVITY_FINANCE = "productivity_finance"
    const val CAT_INFO_READING = "info_reading"
    const val CAT_ENTERTAINMENT = "entertainment"
    const val CAT_GAMES = "games"
    const val CAT_CREATIVITY = "creativity"
    const val CAT_SHOPPING_FOOD = "shopping_food"
    const val CAT_TRAVEL = "travel"
    const val CAT_HEALTH = "health"
    const val CAT_OTHER = "other"

    private val categoryTitles = mapOf(
        CAT_SUGGESTIONS to "建议",
        CAT_RECENTLY_ADDED to "最近添加",
        CAT_SOCIAL to "社交",
        CAT_UTILITIES to "实用工具",
        CAT_PRODUCTIVITY_FINANCE to "效率与财务",
        CAT_INFO_READING to "信息与阅读",
        CAT_ENTERTAINMENT to "娱乐",
        CAT_GAMES to "游戏",
        CAT_CREATIVITY to "创意",
        CAT_SHOPPING_FOOD to "购物与美食",
        CAT_TRAVEL to "出行",
        CAT_HEALTH to "健康与健美",
        CAT_OTHER to "其他"
    )

    // Priority order when two categories tie in app count
    private val categoryOrder = listOf(
        CAT_SOCIAL,
        CAT_UTILITIES,
        CAT_PRODUCTIVITY_FINANCE,
        CAT_ENTERTAINMENT,
        CAT_GAMES,
        CAT_SHOPPING_FOOD,
        CAT_INFO_READING,
        CAT_CREATIVITY,
        CAT_TRAVEL,
        CAT_HEALTH,
        CAT_OTHER
    )

    // Curated exact package rules for popular Chinese + Global apps
    private val exactPackageCategory = mapOf(
        // Social
        "com.tencent.mm" to CAT_SOCIAL,
        "com.tencent.mobileqq" to CAT_SOCIAL,
        "com.tencent.tim" to CAT_SOCIAL,
        "com.sina.weibo" to CAT_SOCIAL,
        "com.xingin.xhs" to CAT_SOCIAL,
        "com.twitter.android" to CAT_SOCIAL,
        "com.discord" to CAT_SOCIAL,
        "com.reddit.frontpage" to CAT_SOCIAL,
        "com.instagram.android" to CAT_SOCIAL,
        "org.telegram.messenger" to CAT_SOCIAL,
        "org.telegram.messenger.web" to CAT_SOCIAL,
        "com.whatsapp" to CAT_SOCIAL,
        "com.facebook.katana" to CAT_SOCIAL,
        "com.facebook.orca" to CAT_SOCIAL,
        "com.snapchat.android" to CAT_SOCIAL,
        "jp.naver.line.android" to CAT_SOCIAL,
        "com.immomo.momo" to CAT_SOCIAL,
        "cn.soulapp.android" to CAT_SOCIAL,
        "com.android.mms" to CAT_SOCIAL,
        "com.android.contacts" to CAT_SOCIAL,
        "com.android.dialer" to CAT_SOCIAL,
        "com.vivo.message" to CAT_SOCIAL,

        // Entertainment
        "com.ss.android.ugc.aweme" to CAT_ENTERTAINMENT,
        "com.ss.android.ugc.aweme.lite" to CAT_ENTERTAINMENT,
        "com.smile.gifmaker" to CAT_ENTERTAINMENT,
        "tv.danmaku.bili" to CAT_ENTERTAINMENT,
        "com.bilibili.app.in" to CAT_ENTERTAINMENT,
        "tv.twitch.android.app" to CAT_ENTERTAINMENT,
        "com.google.android.youtube" to CAT_ENTERTAINMENT,
        "com.qiyi.video" to CAT_ENTERTAINMENT,
        "com.tencent.qqlive" to CAT_ENTERTAINMENT,
        "com.youku.phone" to CAT_ENTERTAINMENT,
        "com.hunantv.imgo.activity" to CAT_ENTERTAINMENT,
        "com.netease.cloudmusic" to CAT_ENTERTAINMENT,
        "com.tencent.qqmusic" to CAT_ENTERTAINMENT,
        "com.kugou.android" to CAT_ENTERTAINMENT,
        "com.spotify.music" to CAT_ENTERTAINMENT,
        "com.apple.android.music" to CAT_ENTERTAINMENT,
        "com.netflix.mediaclient" to CAT_ENTERTAINMENT,
        "com.android.bbkmusic" to CAT_ENTERTAINMENT,
        "com.android.VideoPlayer" to CAT_ENTERTAINMENT,

        // Productivity & Finance
        "com.eg.android.AlipayGphone" to CAT_PRODUCTIVITY_FINANCE,
        "com.unionpay" to CAT_PRODUCTIVITY_FINANCE,
        "cmb.pb" to CAT_PRODUCTIVITY_FINANCE,
        "com.icbc" to CAT_PRODUCTIVITY_FINANCE,
        "com.chinamworld.main" to CAT_PRODUCTIVITY_FINANCE,
        "com.android.bankabc" to CAT_PRODUCTIVITY_FINANCE,
        "com.binance.dev" to CAT_PRODUCTIVITY_FINANCE,
        "com.bybit.app" to CAT_PRODUCTIVITY_FINANCE,
        "com.okinc.okex.gp" to CAT_PRODUCTIVITY_FINANCE,
        "com.tronlinkpro.wallet" to CAT_PRODUCTIVITY_FINANCE,
        "cn.wps.moffice_eng" to CAT_PRODUCTIVITY_FINANCE,
        "com.alibaba.android.rimet" to CAT_PRODUCTIVITY_FINANCE,
        "com.ss.android.lark" to CAT_PRODUCTIVITY_FINANCE,
        "com.tencent.wework" to CAT_PRODUCTIVITY_FINANCE,
        "com.tencent.wemeet.app" to CAT_PRODUCTIVITY_FINANCE,
        "com.microsoft.office.outlook" to CAT_PRODUCTIVITY_FINANCE,
        "com.microsoft.skydrive" to CAT_PRODUCTIVITY_FINANCE,
        "com.google.android.gm" to CAT_PRODUCTIVITY_FINANCE,
        "com.google.android.apps.docs" to CAT_PRODUCTIVITY_FINANCE,
        "com.vivo.notes" to CAT_PRODUCTIVITY_FINANCE,
        "com.bbk.calendar" to CAT_PRODUCTIVITY_FINANCE,
        "com.android.notes" to CAT_PRODUCTIVITY_FINANCE,
        "com.deepseek.chat" to CAT_PRODUCTIVITY_FINANCE,
        "com.openai.chatgpt" to CAT_PRODUCTIVITY_FINANCE,
        "com.google.android.apps.bard" to CAT_PRODUCTIVITY_FINANCE,

        // Shopping & Food
        "com.taobao.taobao" to CAT_SHOPPING_FOOD,
        "com.tmall.wireless" to CAT_SHOPPING_FOOD,
        "com.jingdong.app.mall" to CAT_SHOPPING_FOOD,
        "com.xunmeng.pinduoduo" to CAT_SHOPPING_FOOD,
        "com.sankuai.meituan" to CAT_SHOPPING_FOOD,
        "me.ele" to CAT_SHOPPING_FOOD,
        "com.taobao.idlefish" to CAT_SHOPPING_FOOD,
        "com.shizhuang.duapp" to CAT_SHOPPING_FOOD,
        "com.dianping.v1" to CAT_SHOPPING_FOOD,
        "com.lucky.luckyclient" to CAT_SHOPPING_FOOD,
        "com.starbucks.cn" to CAT_SHOPPING_FOOD,
        "com.mcdonalds.gma.cn" to CAT_SHOPPING_FOOD,
        "com.yek.android.kfc.activitys" to CAT_SHOPPING_FOOD,
        "com.amazon.mShop.android.shopping" to CAT_SHOPPING_FOOD,

        // Information & Reading
        "com.zhihu.android" to CAT_INFO_READING,
        "com.ss.android.article.news" to CAT_INFO_READING,
        "com.baidu.searchbox" to CAT_INFO_READING,
        "com.douban.frodo" to CAT_INFO_READING,
        "com.tencent.weread" to CAT_INFO_READING,
        "com.dragon.read" to CAT_INFO_READING,
        "com.qidian.QDReader" to CAT_INFO_READING,
        "com.microsoft.emmx" to CAT_INFO_READING,
        "com.android.chrome" to CAT_INFO_READING,
        "com.vivo.browser" to CAT_INFO_READING,
        "com.quark.browser" to CAT_INFO_READING,
        "com.UCMobile" to CAT_INFO_READING,
        "org.mozilla.firefox" to CAT_INFO_READING,
        "com.vivo.weather" to CAT_INFO_READING,

        // Travel
        "com.autonavi.minimap" to CAT_TRAVEL,
        "com.baidu.BaiduMap" to CAT_TRAVEL,
        "com.tencent.map" to CAT_TRAVEL,
        "com.google.android.apps.maps" to CAT_TRAVEL,
        "com.sdu.didi.psnger" to CAT_TRAVEL,
        "com.MobileTicket" to CAT_TRAVEL,
        "ctrip.android.view" to CAT_TRAVEL,
        "com.Qunar" to CAT_TRAVEL,
        "com.taobao.trip" to CAT_TRAVEL,
        "com.hellobike.hitch" to CAT_TRAVEL,

        // Creativity
        "com.android.camera" to CAT_CREATIVITY,
        "com.vivo.gallery" to CAT_CREATIVITY,
        "com.lemon.lv" to CAT_CREATIVITY,
        "com.mt.mtxx.mtxx" to CAT_CREATIVITY,
        "com.xt.retouch" to CAT_CREATIVITY,
        "com.niksoftware.snapseed" to CAT_CREATIVITY,
        "com.adobe.lrmobile" to CAT_CREATIVITY,
        "com.campmobile.snowcamera" to CAT_CREATIVITY,
        "com.gorgeous.lite" to CAT_CREATIVITY,

        // Games
        "com.valvesoftware.android.steam.community" to CAT_GAMES,
        "com.supercell.clashofclans" to CAT_GAMES,
        "com.mojang.minecraftpe" to CAT_GAMES,
        "com.roblox.client" to CAT_GAMES,
        "com.and.games505.TerrariaPaid" to CAT_GAMES,
        "com.tencent.tmgp.sgame" to CAT_GAMES,
        "com.tencent.tmgp.pubgmhd" to CAT_GAMES,
        "com.tencent.jkchess" to CAT_GAMES,
        "com.tencent.tmgp.cf" to CAT_GAMES,
        "com.miHoYo.Yuanshen" to CAT_GAMES,
        "com.miHoYo.hkrpg" to CAT_GAMES,
        "com.ChillyRoom.DungeonShooter" to CAT_GAMES,

        // Health
        "com.vivo.health" to CAT_HEALTH,
        "com.gotokeep.keep" to CAT_HEALTH,
        "com.huawei.health" to CAT_HEALTH,
        "com.xiaomi.hm.health" to CAT_HEALTH,

        // Utilities
        "com.android.settings" to CAT_UTILITIES,
        "com.android.bbkcalculator" to CAT_UTILITIES,
        "com.android.BBKClock" to CAT_UTILITIES,
        "com.android.filemanager" to CAT_UTILITIES,
        "com.bbk.appstore" to CAT_UTILITIES,
        "com.android.vending" to CAT_UTILITIES,
        "com.vivo.compass" to CAT_UTILITIES,
        "com.android.bbksoundrecorder" to CAT_UTILITIES,
        "com.vivo.translator" to CAT_UTILITIES,
        "me.weishu.kernelsu" to CAT_UTILITIES,
        "org.lsposed.manager" to CAT_UTILITIES,
        "com.shibo.applibrary" to CAT_UTILITIES
    )

    fun loadAllApps(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val usageMap = queryUsageScores(context)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        // Use the current user only. A launchable alias has its own component.
        val launcher = runCatching {
            context.getSystemService(LauncherApps::class.java)
                ?.getActivityList(null, Process.myUserHandle()).orEmpty()
                .associateBy { it.componentName }
        }.onFailure { Log.w("AppleAppLibrary", "LauncherApps unavailable", it) }
            .getOrDefault(emptyMap())
        val resolved = linkedMapOf<ComponentName, android.content.pm.ResolveInfo>()
        for (flags in listOf(0, PackageManager.MATCH_ALL)) {
            val matches = runCatching { pm.queryIntentActivities(intent, flags) }
                .onFailure { Log.w("AppleAppLibrary", "Launcher query failed ($flags)", it) }
                .getOrDefault(emptyList())
            for (ri in matches) {
                val ai = ri.activityInfo ?: continue
                if (!ai.enabled || !ai.exported || ai.packageName == null || ai.name == null) continue
                resolved.putIfAbsent(ComponentName(ai.packageName, ai.name), ri)
            }
        }
        val normalizer = IconNormalizer(context.resources)
        val result = ArrayList<AppEntry>()
        for (component in launcher.keys + resolved.keys) {
            val pkg = component.packageName
            val act = component.className
            if (pkg == "com.bbk.launcher2" || act == "android.app.AppDetailsActivity") continue
            val item = launcher[component]
            val ri = resolved[component]
            val appInfo = ri?.activityInfo?.applicationInfo
                ?: runCatching { item?.applicationInfo }.getOrNull() ?: continue
            if (!appInfo.enabled) continue
            val label = (runCatching { ri?.loadLabel(pm) }.getOrNull()
                ?: runCatching { item?.label }.getOrNull()
                ?: runCatching { appInfo.loadLabel(pm) }.getOrNull())
                ?.toString()?.trim().orEmpty().ifEmpty { pkg }
            val icon = runCatching { ri?.loadIcon(pm) }.getOrNull()
                ?: runCatching { item?.getIcon(0) }.getOrNull()
                ?: runCatching { appInfo.loadIcon(pm) }.getOrNull()
                ?: pm.defaultActivityIcon
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val firstInstall = runCatching { item?.firstInstallTime }.getOrNull()
                ?: runCatching { pm.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0L)
            val sortKeys = PinyinHelper.buildSortKeys(label)

            result.add(
                AppEntry(
                    packageName = pkg,
                    activityName = act,
                    label = label,
                    icon = runCatching { normalizer.normalize(icon) }.getOrDefault(icon),
                    firstInstallTime = firstInstall,
                    isSystemApp = isSystem,
                    androidCategory = appInfo.category,
                    sectionLetter = sortKeys.sectionLetter,
                    sortKey = sortKeys.sortKey,
                    pinyinFull = sortKeys.pinyinFull,
                    pinyinInitials = sortKeys.pinyinInitials,
                    usageScore = usageMap[pkg] ?: 0L
                )
            )
        }

        Log.i("AppleAppLibrary", "LauncherApps=${launcher.size} PM=${resolved.size} entries=${result.size}")
        result.sortWith(compareBy<AppEntry> { it.sortKey }.thenBy { it.label.lowercase(Locale.ROOT) })
        return result
    }

    fun buildCategoryPods(allApps: List<AppEntry>): List<AppCategoryPod> {
        if (allApps.isEmpty()) return emptyList()
        val pods = ArrayList<AppCategoryPod>()

        // 1. 建议 (Top-Left, 4 most-used apps, falling back to non-system apps)
        val suggested = allApps
            .sortedWith(
                compareByDescending<AppEntry> { it.usageScore }
                    .thenBy { it.isSystemApp }
                    .thenByDescending { it.firstInstallTime }
            )
            .take(4)
        if (suggested.isNotEmpty()) {
            pods.add(AppCategoryPod(CAT_SUGGESTIONS, categoryTitles[CAT_SUGGESTIONS]!!, suggested, isPinned = true))
        }

        // 2. 最近添加 (Top-Right, newest installed user apps first)
        val recentlyAdded = allApps
            .filter { !it.isSystemApp && it.firstInstallTime > 0L }
            .ifEmpty { allApps }
            .sortedByDescending { it.firstInstallTime }
            .take(12)
        if (recentlyAdded.isNotEmpty()) {
            pods.add(AppCategoryPod(CAT_RECENTLY_ADDED, categoryTitles[CAT_RECENTLY_ADDED]!!, recentlyAdded, isPinned = true))
        }

        // 3. Group all apps into iOS categories
        val buckets = LinkedHashMap<String, MutableList<AppEntry>>()
        for (app in allApps) {
            val cat = classifyApp(app)
            buckets.getOrPut(cat) { ArrayList() }.add(app)
        }

        // Sort categories: non-Other categories by app count desc, and "其他" always last (matching iOS)
        val sortedCategories = buckets.entries
            .filter { it.value.isNotEmpty() }
            .sortedWith(
                compareBy<Map.Entry<String, MutableList<AppEntry>>> { if (it.key == CAT_OTHER) 1 else 0 }
                    .thenByDescending { it.value.size }
                    .thenBy { categoryOrder.indexOf(it.key).let { idx -> if (idx < 0) 99 else idx } }
            )

        for ((catId, list) in sortedCategories) {
            val sortedApps = list.sortedWith(
                compareByDescending<AppEntry> { it.usageScore }
                    .thenBy { it.sortKey }
            )
            pods.add(
                AppCategoryPod(
                    id = catId,
                    title = categoryTitles[catId] ?: "其他",
                    apps = sortedApps
                )
            )
        }

        return pods
    }

    private fun classifyApp(app: AppEntry): String {
        exactPackageCategory[app.packageName]?.let { return it }

        val pkg = app.packageName.lowercase(Locale.ROOT)
        val name = app.label.lowercase(Locale.ROOT)

        // Keyword heuristics for Chinese & global apps
        if (containsAny(pkg, "game", "tmgp", "mihoyo", "supercell", "minecraft", "roblox", "terraria", "steam", "chess", "klei", "chillyroom") ||
            containsAny(name, "游戏", "王者", "和平精英", "原神", "崩坏", "部落", "铲铲", "穿越火线", "元气骑士", "饥荒", "我的世界", "鸭科夫", "droiddeck")) {
            return CAT_GAMES
        }
        if (containsAny(pkg, "bank", "wallet", "pay", "finance", "stock", "crypto", "bybit", "binance", "okex", "tron", "office", "mail", "outlook", "calendar", "notes", "lark", "ding", "wps", "deepseek", "openai", "claude", "gemini") ||
            containsAny(name, "银行", "钱包", "支付", "证券", "基金", "币安", "波宝", "理财", "记账", "办公", "邮箱", "日历", "笔记", "便签", "文档", "会议")) {
            return CAT_PRODUCTIVITY_FINANCE
        }
        if (containsAny(pkg, "shop", "mall", "taobao", "jd", "pinduoduo", "meituan", "ele", "dianping", "kfc", "starbucks", "delivery") ||
            containsAny(name, "购物", "商城", "外卖", "美食", "超市", "生鲜", "拼多多", "淘宝", "京东", "美团", "闲鱼", "得物", "咖啡", "奶茶")) {
            return CAT_SHOPPING_FOOD
        }
        if (containsAny(pkg, "map", "navi", "didi", "trip", "ctrip", "qunar", "flight", "train", "ticket", "bike", "car") ||
            containsAny(name, "地图", "导航", "打车", "出行", "火车", "机票", "高铁", "12306", "酒店", "公交", "地铁", "停车")) {
            return CAT_TRAVEL
        }
        if (containsAny(pkg, "social", "chat", "im", "weibo", "twitter", "discord", "reddit", "insta", "telegram", "whatsapp", "mms", "dialer", "contacts") ||
            containsAny(name, "微信", "社交", "聊天", "短信", "电话", "联系人", "小红书", "微博", "贴吧", "社区")) {
            return CAT_SOCIAL
        }
        if (containsAny(pkg, "video", "music", "audio", "tv", "bili", "aweme", "kuaishou", "iqiyi", "youku", "twitch", "spotify", "fm", "podcast") ||
            containsAny(name, "视频", "音乐", "影视", "直播", "听书", "播客", "唱吧", "影院", "动漫")) {
            return CAT_ENTERTAINMENT
        }
        if (containsAny(pkg, "camera", "gallery", "photo", "edit", "retouch", "snapseed", "lightroom", "cut", "draw", "paint") ||
            containsAny(name, "相机", "相册", "修图", "剪映", "美图", "滤镜", "绘画", "摄影", "P图")) {
            return CAT_CREATIVITY
        }
        if (containsAny(pkg, "news", "read", "book", "browser", "chrome", "firefox", "edge", "weather", "zhihu", "douban", "wiki") ||
            containsAny(name, "新闻", "阅读", "小说", "书城", "浏览器", "天气", "知乎", "头条", "百科", "资讯")) {
            return CAT_INFO_READING
        }
        if (containsAny(pkg, "health", "fitness", "keep", "sport", "run", "step", "sleep", "medical") ||
            containsAny(name, "健康", "运动", "健身", "跑步", "睡眠", "医疗", "步数")) {
            return CAT_HEALTH
        }
        if (containsAny(pkg, "settings", "calc", "clock", "file", "store", "market", "compass", "record", "translat", "vpn", "clash", "proxy", "magisk", "ksu", "lsposed", "shizuku", "adb", "termux", "tool", "clean", "guard") ||
            containsAny(name, "设置", "计算器", "时钟", "文件", "应用商店", "指南针", "录音", "翻译", "工具", "管家", "输入法", "扫描", "遥控")) {
            return CAT_UTILITIES
        }

        // Fall back to Android manifest category
        return when (app.androidCategory) {
            ApplicationInfo.CATEGORY_GAME -> CAT_GAMES
            ApplicationInfo.CATEGORY_SOCIAL -> CAT_SOCIAL
            ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_AUDIO -> CAT_ENTERTAINMENT
            ApplicationInfo.CATEGORY_IMAGE -> CAT_CREATIVITY
            ApplicationInfo.CATEGORY_NEWS -> CAT_INFO_READING
            ApplicationInfo.CATEGORY_MAPS -> CAT_TRAVEL
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> CAT_PRODUCTIVITY_FINANCE
            ApplicationInfo.CATEGORY_ACCESSIBILITY -> CAT_UTILITIES
            else -> if (app.isSystemApp) CAT_UTILITIES else CAT_OTHER
        }
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        for (k in keywords) {
            if (text.contains(k)) return true
        }
        return false
    }

    private fun queryUsageScores(context: Context): Map<String, Long> {
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return emptyMap()
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(
                UsageStatsManager.INTERVAL_WEEKLY,
                now - 7L * 24 * 60 * 60 * 1000,
                now
            ) ?: return emptyMap()
            val map = HashMap<String, Long>()
            for (s in stats) {
                val score = s.totalTimeInForeground + if (now - s.lastTimeUsed < 24L * 3600_000) 60_000L else 0L
                if (score > 0L) {
                    map[s.packageName] = (map[s.packageName] ?: 0L) + score
                }
            }
            map
        }.getOrDefault(emptyMap())
    }
}
