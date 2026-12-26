package com.shibo.applibrary

import android.app.AppOpsManager
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.shibo.applibrary.config.AppLibraryConfig
import com.shibo.applibrary.ui.IosStyleUtils

class MainActivity : AppCompatActivity() {

    private var config = AppLibraryConfig.Snapshot()
    private lateinit var statusBadge: TextView
    private lateinit var scopeHint: TextView
    private var probeId = 0
    private lateinit var usageBadge: TextView

    // Hooked by AppLibraryHook to return true when LSPosed module is active
    fun isModuleActivated(): Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        config = AppLibraryConfig.read(this)
        setContentView(buildContentView())
    }

    override fun onResume() {
        super.onResume()
        refreshStatusBadges()
    }

    private fun buildContentView(): View {
        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0D14"))
            isVerticalScrollBarEnabled = false
        }

        val statusBarH = resources.getIdentifier("status_bar_height", "dimen", "android")
            .let { if (it > 0) resources.getDimensionPixelSize(it) else IosStyleUtils.dp(this, 36f) }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                IosStyleUtils.dp(this@MainActivity, 20f),
                statusBarH + IosStyleUtils.dp(this@MainActivity, 20f),
                IosStyleUtils.dp(this@MainActivity, 20f),
                IosStyleUtils.dp(this@MainActivity, 44f)
            )
        }

        // Title header
        val title = TextView(this).apply {
            text = "Apple App 资源库"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val subtitle = TextView(this).apply {
            text = "OriginOS 5 桌面最右页原版 iOS App Library 模块"
            setTextColor(Color.parseColor("#9AA3B5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setPadding(0, IosStyleUtils.dp(this@MainActivity, 6f), 0, IosStyleUtils.dp(this@MainActivity, 20f))
        }
        container.addView(title)
        container.addView(subtitle)

        // Status Card
        val statusCard = createCard()
        val statusRow = createRow("LSPosed 模块状态")
        statusBadge = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(
                IosStyleUtils.dp(this@MainActivity, 10f),
                IosStyleUtils.dp(this@MainActivity, 4f),
                IosStyleUtils.dp(this@MainActivity, 10f),
                IosStyleUtils.dp(this@MainActivity, 4f)
            )
        }
        statusRow.addView(statusBadge)
        statusCard.addView(statusRow)

        addDivider(statusCard)
        scopeHint = TextView(this).apply {
            text = "正在检查系统桌面是否已接入资源库…"
            setTextColor(Color.parseColor("#8C95A8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(
                IosStyleUtils.dp(this@MainActivity, 16f),
                IosStyleUtils.dp(this@MainActivity, 10f),
                IosStyleUtils.dp(this@MainActivity, 16f),
                IosStyleUtils.dp(this@MainActivity, 14f)
            )
        }
        statusCard.addView(scopeHint)
        statusCard.setOnClickListener { refreshStatusBadges() }
        container.addView(statusCard)

        // Main Controls Card
        val controlCard = createCard()

        val enableSwitch = Switch(this).apply {
            isChecked = config.enabled
            setOnCheckedChangeListener { _, isChecked ->
                updateConfig(config.copy(enabled = isChecked))
            }
        }
        val enableRow = createRow("启用桌面最右页 App 资源库")
        enableRow.addView(enableSwitch)
        controlCard.addView(enableRow)

        addDivider(controlCard)

        val squircleSwitch = Switch(this).apply {
            isChecked = config.iosSquircleIcons
            setOnCheckedChangeListener { _, isChecked ->
                updateConfig(config.copy(iosSquircleIcons = isChecked))
            }
        }
        val squircleRow = createRow("iOS 连续圆角图标裁剪")
        squircleRow.addView(squircleSwitch)
        controlCard.addView(squircleRow)

        addDivider(controlCard)

        // Blur intensity selector
        val blurRow = createRow("背景毛玻璃风格")
        val blurBtn = TextView(this).apply {
            text = blurStyleLabel(config.blurRadius)
            setTextColor(Color.parseColor("#0A84FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setOnClickListener {
                val (nextBlur, nextScrim) = when {
                    config.blurRadius < 75 -> 96 to 68
                    config.blurRadius < 115 -> 132 to 92
                    else -> 60 to 46
                }
                updateConfig(config.copy(blurRadius = nextBlur, scrimAlpha = nextScrim))
                text = blurStyleLabel(nextBlur)
            }
        }
        blurRow.addView(blurBtn)
        controlCard.addView(blurRow)

        addDivider(controlCard)

        // Usage stats permission row (for accurate "建议" pod)
        val usageRow = createRow("「建议」分类使用情况权限")
        usageBadge = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        usageRow.addView(usageBadge)
        usageRow.setOnClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        }
        controlCard.addView(usageRow)

        container.addView(controlCard)

        // Action Buttons
        container.addView(createActionButton("立即预览苹果 App 资源库", "#0A84FF") {
            startActivity(Intent(this, PreviewActivity::class.java))
        })

        container.addView(createActionButton("刷新并重启 OriginOS 桌面生效", "#242A3A") {
            sendBroadcast(Intent(AppLibraryConfig.ACTION_REFRESH).setPackage(AppLibraryConfig.LAUNCHER))
            val ok = runCatching {
                val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "am force-stop com.bbk.launcher2"))
                p.waitFor() == 0
            }.getOrDefault(false)
            Toast.makeText(
                this,
                if (ok) "已重启系统桌面，返回桌面滑到最右试试吧" else "请手动返回桌面或授权 Root 重启桌面",
                Toast.LENGTH_SHORT
            ).show()
        })

        root.addView(container)
        return root
    }

    private fun refreshStatusBadges() {
        val id = ++probeId
        val self = runCatching { isModuleActivated() }.getOrDefault(false)
        showStatus("检测中", false, "正在检查系统桌面是否已接入资源库…")
        fun complete(code: Int, state: String?) {
            if (id != probeId || isDestroyed || isFinishing) return
            ++probeId
            when {
                code == BuildConfig.VERSION_CODE && state == "enabled" ->
                    showStatus("已激活", true, "系统桌面已接入 v${BuildConfig.VERSION_NAME}。在桌面最后一屏向左滑动即可打开资源库。")
                code == BuildConfig.VERSION_CODE && state == "disabled" ->
                    showStatus("已加载 · 已关闭", false, "桌面模块已加载，请打开下方的资源库开关。")
                code > 0 -> showStatus("请重启桌面", false, "桌面仍在使用其他版本，请重启系统桌面。")
                else -> showStatus(if (self) "自身已加载" else "桌面待确认", false,
                    "未收到系统桌面响应。请确认 LSPosed 已勾选系统桌面 (com.bbk.launcher2)，更新后重启桌面，回到此处点按重试。")
            }
        }
        val reply = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = complete(resultCode, resultData)
        }
        runCatching {
            sendOrderedBroadcast(Intent(AppLibraryConfig.ACTION_PROBE).setPackage(AppLibraryConfig.LAUNCHER)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND or Intent.FLAG_RECEIVER_REGISTERED_ONLY),
                null, reply, null, 0, null, null)
        }.onFailure { complete(0, null) }
        statusBadge.postDelayed({ complete(0, null) }, 3000L)
        val hasUsage = hasUsageStatsPermission()
        usageBadge.text = if (hasUsage) "已授权" else "去授权 >"
        usageBadge.setTextColor(if (hasUsage) Color.parseColor("#30D158") else Color.parseColor("#0A84FF"))
    }

    private fun showStatus(label: String, active: Boolean, hint: String) {
        statusBadge.text = label
        scopeHint.text = hint
        statusBadge.setTextColor(if (active) Color.parseColor("#30D158") else Color.parseColor("#FF9F0A"))
        statusBadge.background = GradientDrawable().apply {
            cornerRadius = IosStyleUtils.dpF(this@MainActivity, 8f)
            setColor(if (active) Color.argb(38, 48, 209, 88) else Color.argb(38, 255, 159, 10))
        }
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun updateConfig(next: AppLibraryConfig.Snapshot) {
        if (!Settings.System.canWrite(this)) {
            Toast.makeText(this, "请先授予「修改系统设置」权限以实时同步桌面配置", Toast.LENGTH_LONG).show()
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                )
            }
            return
        }
        config = next
        AppLibraryConfig.write(this, next)
        sendBroadcast(Intent(AppLibraryConfig.ACTION_REFRESH).setPackage(AppLibraryConfig.LAUNCHER))
    }

    private fun blurStyleLabel(radius: Int): String = when {
        radius < 75 -> "通透轻磨砂"
        radius < 115 -> "原版标准毛玻璃"
        else -> "深邃高模糊"
    }

    private fun createCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = IosStyleUtils.dpF(this@MainActivity, 18f)
                setColor(Color.parseColor("#161923"))
                setStroke(IosStyleUtils.dp(this@MainActivity, 0.7f).coerceAtLeast(1), Color.parseColor("#252B3B"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = IosStyleUtils.dp(this@MainActivity, 16f)
            }
        }
    }

    private fun createRow(label: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                IosStyleUtils.dp(this@MainActivity, 16f),
                IosStyleUtils.dp(this@MainActivity, 15f),
                IosStyleUtils.dp(this@MainActivity, 16f),
                IosStyleUtils.dp(this@MainActivity, 15f)
            )
        }
        val tv = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(tv)
        return row
    }

    private fun addDivider(parent: LinearLayout) {
        val v = View(this).apply {
            setBackgroundColor(Color.parseColor("#232838"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                IosStyleUtils.dp(this@MainActivity, 0.6f).coerceAtLeast(1)
            ).apply {
                leftMargin = IosStyleUtils.dp(this@MainActivity, 16f)
            }
        }
        parent.addView(v)
    }

    private fun createActionButton(label: String, colorHex: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = IosStyleUtils.dpF(this@MainActivity, 14f)
                setColor(Color.parseColor(colorHex))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                IosStyleUtils.dp(this@MainActivity, 50f)
            ).apply {
                bottomMargin = IosStyleUtils.dp(this@MainActivity, 12f)
            }
            setOnClickListener { onClick() }
        }
    }
}
