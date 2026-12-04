package com.luskyle.clockintest

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONException
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val ink = Color.rgb(27, 44, 59)
    private val muted = Color.rgb(105, 121, 134)
    private val teal = Color.rgb(16, 120, 110)
    private val page = Color.rgb(244, 247, 249)
    private val handler = Handler(Looper.getMainLooper())
    private var scroll: ScrollView? = null
    private var settingsPanel: AlertDialog? = null
    private var barkPanel: AlertDialog? = null
    private var boeLoginPanel: AlertDialog? = null
    private var versionPanel: AlertDialog? = null
    private val updateUi = Runnable { render() }
    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        handler.removeCallbacks(updateUi)
        handler.post(updateUi)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = page
        window.navigationBarColor = page
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }

    override fun onResume() {
        super.onResume()
        Store(this).prefs.registerOnSharedPreferenceChangeListener(changes)
        NotificationDelivery.schedule(this)
        render()
    }

    override fun onPause() {
        Store(this).prefs.unregisterOnSharedPreferenceChangeListener(changes)
        handler.removeCallbacks(updateUi)
        settingsPanel?.dismiss()
        settingsPanel = null
        barkPanel?.dismiss()
        barkPanel = null
        boeLoginPanel?.dismiss()
        boeLoginPanel = null
        super.onPause()
    }

    override fun onDestroy() {
        versionPanel?.dismiss()
        super.onDestroy()
    }

    // onUserInteraction also fires for programmatic activity transitions.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN)
            NavigationService.instance?.prepareManualOperation()
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode != KeyEvent.KEYCODE_WAKEUP)
            NavigationService.instance?.prepareManualOperation()
        return super.dispatchKeyEvent(event)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun round(color: Int, radius: Int = 20) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun text(value: String, size: Float = 14f, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setLineSpacing(dp(3).toFloat(), 1f)
        }

    private fun LinearLayout.space(height: Int) {
        addView(View(this@MainActivity), LinearLayout.LayoutParams(1, dp(height)))
    }

    private fun button(label: String, primary: Boolean = false, action: () -> Unit) =
        Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(if (primary) Color.WHITE else teal)
            background = round(if (primary) teal else Color.rgb(232, 244, 241), 14)
            stateListAnimator = null
            elevation = 0f
            minHeight = dp(48)
            minimumHeight = dp(48)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { action() }
        }

    private fun LinearLayout.card(content: LinearLayout.() -> Unit) {
        addView(column().apply {
            background = round(Color.WHITE)
            setPadding(dp(20), dp(20), dp(20), dp(20))
            content()
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
    }

    private fun feedback(message: String) {
        Notice.result(this, message)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun settings(intent: Intent) {
        try {
            startActivity(intent)
        } catch (error: ActivityNotFoundException) {
            feedback("本机没有该设置入口：${error.message}，请在系统设置中手动配置")
        }
    }

    private fun render() {
        val oldY = scroll?.scrollY ?: 0
        val store = Store(this)
        val scheduler = Scheduler(this)
        val content = column().apply { setPadding(dp(20), dp(24), dp(20), dp(24)) }
        content.addView(text(getString(R.string.app_name), 30f, bold = true).apply {
            contentDescription = "${getString(R.string.app_name)}，查看版本信息"
            setOnClickListener { showVersion() }
        })
        content.space(4)
        content.addView(text(getString(R.string.app_tagline), 15f, muted))
        content.space(20)
        content.addView(text("定位打卡  /  成功后强行停止 BOE 并息屏", 12f, teal).apply {
            background = round(Color.rgb(226, 242, 237), 10)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }, LinearLayout.LayoutParams(-1, -2))
        content.space(18)
        for (slot in ScheduleSlot.entries) {
            val enabled = store.enabled(slot)
            val window = store.window(slot)
            content.card {
                addView(row().apply {
                    addView(text("${slot.title}打卡", 20f, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(Switch(this@MainActivity).apply {
                        contentDescription = "${slot.title}计划开关"
                        isChecked = enabled
                        thumbTintList = ColorStateList.valueOf(if (enabled) teal else Color.rgb(143, 154, 164))
                        setOnCheckedChangeListener { _, on ->
                            if (on) confirmEnable(slot) else {
                                scheduler.disableSlot(slot)
                                store.log("${slot.title}计划已关闭")
                                render()
                            }
                        }
                    })
                })
                space(14)
                addView(text(window.toString(), 27f, bold = true))
                space(5)
                addView(text("时间段内随机一次 · 中国工作日", 12f, muted))
                space(16)
                addView(text(
                    if (enabled && store.next(slot) > 0) "下次  ${Store.format(store.next(slot))}"
                    else "尚未开启 · 只保存时间设置",
                    12f, if (enabled) teal else muted
                ))
                space(14)
                addView(button("设置${slot.title}时间段") { editWindow(slot) }, LinearLayout.LayoutParams(-1, -2))
            }
        }
        content.space(2)
        content.addView(button("立即打卡 · 只到打卡页面", true) {
            val service = NavigationService.instance
            service?.prepareManualOperation()
            val issue = NavigationAccess.read(this).issue
            if (issue != null) feedback(issue)
            else if (service == null) feedback("无障碍连接已变化，请重试")
            else service.begin(userInitiated = true)
        }, LinearLayout.LayoutParams(-1, dp(54)))
        content.space(10)
        content.addView(button("立即打卡 · 执行一次真实打卡") { confirmAttendance() },
            LinearLayout.LayoutParams(-1, -2))
        content.space(18)
        val ready = scheduler.requirements() == null
        content.card {
            addView(text(if (ready) "运行条件已就绪" else "需要完成运行设置", 15f, bold = true))
            space(5)
            addView(text("定时自动亮屏；安全锁屏需手动解锁。", 12f, muted))
            space(12)
            addView(row().apply {
                addView(button("运行设置") { showSettings() }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(View(this@MainActivity), LinearLayout.LayoutParams(dp(10), 1))
                addView(button("执行记录") { showHistory() }, LinearLayout.LayoutParams(0, -2, 1f))
            })
        }
        content.addView(text("中国大陆工作日 · 节假日休息，调休补班执行\n官方日历：${ChinaWorkdays.years.joinToString()} 年 · 缺失年份暂停\n当天未尝试且窗口未结束，当天生效；窗口内从剩余时间随机。\n更改时间段后需重新开启；已过期或已尝试不补执行。", 12f, muted).apply {
            gravity = Gravity.CENTER
        })
        val keep = store.prefs.getBoolean("stayAwake", false)
        if (keep) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        scroll = ScrollView(this).apply {
            setBackgroundColor(page)
            isFillViewport = true
            addView(content)
        }
        setContentView(scroll)
        scroll?.post { scroll?.scrollTo(0, oldY) }
    }

    internal fun showVersion(source: UpdateSource = GitHubUpdates) {
        val info = installedUpdateInfo(this)
        versionPanel?.dismiss()
        val worker = Executors.newSingleThreadExecutor()
        val dialog = AlertDialog.Builder(this).create()
        versionPanel = dialog
        dialog.setOnDismissListener {
            worker.shutdownNow()
            if (versionPanel === dialog) versionPanel = null
        }
        fun updateUi(action: () -> Unit) = runOnUiThread {
            if (versionPanel === dialog && dialog.isShowing) action()
        }
        val status = text("从 GitHub 检查新版本", color = ink, bold = true).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val description = text("只在你确认后下载，并由 Android 确认安装。", 13f, muted)
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressTintList = ColorStateList.valueOf(teal)
            visibility = View.GONE
        }
        val action = button("检查更新", primary = true) {}
        var offer: UpdateAsset? = null
        var apk: File? = null
        fun state(title: String, detail: String) {
            status.text = title
            description.text = detail
        }
        fun <T> work(failure: String, operation: () -> T, succeeded: (T) -> Unit) {
            action.isEnabled = false
            action.alpha = 0.55f
            worker.execute {
                fun finish(result: () -> Unit) = updateUi {
                    action.isEnabled = true
                    action.alpha = 1f
                    progress.visibility = View.GONE
                    result()
                }
                try {
                    val result = operation()
                    finish { succeeded(result) }
                } catch (error: IOException) {
                    finish { state(failure, error.localizedMessage ?: "请检查网络或设备存储后重试") }
                } catch (_: JSONException) {
                    finish { state(failure, "GitHub 返回的发布信息无法读取，请稍后重试") }
                } catch (_: SecurityException) {
                    finish { state(failure, "系统拒绝访问更新包，请检查系统设置后重试") }
                }
            }
        }
        action.setOnClickListener click@{
            val asset = offer
            val downloaded = apk
            when {
                asset == null -> {
                    state("正在检查更新", "正在读取 GitHub 发布列表…")
                    work("检查失败", { source.check(info.versionName.orEmpty()) }) { found ->
                        offer = found
                        if (found == null) state("已是最新版本", "GitHub 暂无更高版本。")
                        else {
                            action.text = "下载更新"
                            state("发现 v${found.version}", "下载后校验安装包，再由你确认升级。")
                        }
                    }
                }
                downloaded == null -> {
                    state("正在下载更新", "已下载 0%")
                    progress.progress = 0
                    progress.visibility = View.VISIBLE
                    work("下载或校验失败", {
                        val file = source.download(asset, File(cacheDir, "updates")) { percent ->
                            updateUi {
                                progress.progress = percent
                                description.text = "已下载 $percent%"
                            }
                        }
                        verifyUpdate(this, file, asset)
                        file
                    }) { file ->
                        apk = file
                        state("v${asset.version} 已下载", "安装包校验通过，可以覆盖安装。")
                        action.text = "安装更新"
                    }
                }
                else -> {
                    if (NavigationService.instance?.hasActiveRequest == true || WakeSession.active()) {
                        state("暂不能安装", "当前任务仍在运行，请等它结束后再安装。")
                        return@click
                    }
                    try {
                        if (!packageManager.canRequestPackageInstalls()) {
                            state("需要安装授权", "在系统设置允许此来源，返回后再点「安装更新」。")
                            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:$packageName")))
                        } else {
                            val uri = FileProvider.getUriForFile(this, "$packageName.updates", downloaded)
                            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,
                                "application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                            state("请在系统中确认", "选「安装」完成替换；取消后可以重试。")
                        }
                    } catch (_: ActivityNotFoundException) {
                        state("无法打开安装界面", "此设备没有可用的安装器或授权入口。")
                    } catch (_: SecurityException) {
                        state("系统拒绝安装", "请检查此应用的安装权限。")
                    } catch (_: IllegalArgumentException) {
                        state("无法读取安装包", "请关闭窗口并重新下载。")
                    }
                }
            }
        }
        val content = column().apply {
            background = round(page, 24)
            setPadding(dp(20), dp(20), dp(20), dp(16))
            addView(text("永不迟到", 22f, ink, bold = true).apply { isAccessibilityHeading = true })
            addView(text("版本与更新", 14f, teal, bold = true))
            space(16)
            card {
                addView(text("当前版本", 13f, muted))
                addView(text("v${info.versionName}", 28f, ink, bold = true))
                addView(text("版本代码 ${info.longVersionCode}", 13f, muted))
            }
            card {
                addView(status)
                space(4)
                addView(description)
                addView(progress)
            }
            addView(action, LinearLayout.LayoutParams(-1, -2))
            space(8)
            addView(button("关闭") { dialog.dismiss() }, LinearLayout.LayoutParams(-1, -2))
        }
        dialog.setView(ScrollView(this).apply { addView(content) })
        dialog.show()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    }

    private fun confirmEnable(slot: ScheduleSlot) {
        val scheduler = Scheduler(this)
        val issue = scheduler.requirements()
        if (issue != null) {
            feedback(issue)
            render()
            return
        }
        val store = Store(this)
        val action = "定位打卡，每轮最多三次点击，每次等待十秒核验，第二次后可返回重进一次；三次仍未成功或本轮超时/导航临时失败时，隔 30 秒强行停止 BOE，确认停止后重新打开完整打卡流程，成功即停止；从计划启动点起最多重试 30 分钟。可能产生重复记录，在助手中主动操作可手动接管，不改变后续计划。真实打卡任务及只到打卡页面、登录测试等本人主动操作可填写帐号密码，空闲不抢登录。强行停止失败或额外验证需本人处理。核验成功后强行停止 BOE 并息屏，不清除登录数据"
        AlertDialog.Builder(this).setTitle("开启${slot.title}计划？")
            .setMessage("中国大陆工作日北京时间 ${store.window(slot)} 随机一次，$action。跳过节假日和普通周末，调休补班执行。\n\n到时自动亮屏，无需助手首页在前台；安全锁屏需手动解锁。需允许后台运行、联网且 BOE 已登录，或在运行设置保存 BOE 帐号密码以自动重新登录。仅使用真实定位；遇到额外认证或不明页面停止。系统强行停止或关机无法保证执行。")
            .setPositiveButton("确认开启") { _, _ -> scheduler.enable(slot); render() }
            .setNegativeButton("取消") { _, _ -> render() }
            .setOnCancelListener { render() }.show()
    }

    private fun confirmAttendance() {
        val mode = AttendanceMode.LOCATION
        AlertDialog.Builder(this).setTitle("选择本次真实打卡时段")
            .setItems(ScheduleSlot.entries.map { it.title }.toTypedArray()) { _, index ->
                val slot = ScheduleSlot.entries[index]
                AlertDialog.Builder(this).setTitle("${slot.title}${mode.label}")
                    .setMessage("将发起新一轮真实定位打卡，不限制当天手动发起次数；今天已成功或之前用完重试次数也可以再次打卡。\n\n每轮最多自动点击三次，每次先等十秒核验，可返回重进一次；本轮结束后可以再次手动发起，不改动定时计划。\n\n重复请求可能生成多条真实记录，请确认本人实际出勤。核验成功后在系统应用详情强行停止 BOE，再返回桌面并锁屏息屏；BOE 后台服务及消息停止，直到下次打开，不清除登录数据。不批准额外考勤弹窗、不绕过验证。")
                    .setPositiveButton("确认真实打卡") { _, _ ->
                        val issue = NavigationAccess.read(this).issue
                        val service = NavigationService.instance
                        service?.prepareManualOperation()
                        if (issue != null || service == null) {
                            val reason = issue ?: "无障碍连接已变化，请重试"
                            feedback(reason)
                            NotificationDelivery.result(this, slot, System.currentTimeMillis(), false, false, reason)
                        }
                        else service.begin(slot = slot, userInitiated = true)
                    }.setNegativeButton("取消", null).show()
            }.setNegativeButton("取消", null).show()
    }

    private fun editWindow(slot: ScheduleSlot) {
        val current = Store(this).window(slot)
        var start = current.startMinute
        var end = current.endMinute
        val layout = column().apply { setPadding(dp(24), dp(8), dp(24), dp(12)) }
        fun wheels(label: String, minute: Int, changed: (Int) -> Unit): LinearLayout {
            var hour = minute / 60
            var min = minute % 60
            return column().apply {
                addView(text(label, 13f, muted).apply { gravity = Gravity.CENTER })
                space(8)
                addView(row().apply {
                    background = round(page, 14)
                    fun picker(max: Int, value: Int, unit: String, onChange: (Int) -> Unit) =
                        NumberPicker(this@MainActivity).apply {
                            minValue = 0
                            maxValue = max
                            setValue(value)
                            wrapSelectorWheel = true
                            setFormatter { String.format(Locale.ROOT, "%02d", it) }
                            contentDescription = "${slot.title}${label}$unit"
                            descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
                            setTextColor(ink)
                            setTextSize(dp(23).toFloat())
                            setSelectionDividerHeight(dp(1))
                            setOnValueChangedListener { _, _, newValue -> onChange(newValue) }
                        }
                    addView(picker(23, hour, "小时") {
                        hour = it; changed(hour * 60 + min)
                    }, LinearLayout.LayoutParams(0, dp(152), 1f))
                    addView(text(":", 22f, muted).apply { gravity = Gravity.CENTER },
                        LinearLayout.LayoutParams(dp(10), -2))
                    addView(picker(59, min, "分钟") {
                        min = it; changed(hour * 60 + min)
                    }, LinearLayout.LayoutParams(0, dp(152), 1f))
                })
            }
        }
        layout.addView(text("上下滑动选择时间 · 24 小时制 · 中国工作日", 13f, muted))
        layout.space(16)
        layout.addView(row().apply {
            addView(wheels("开始", start) { start = it }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(View(this@MainActivity), LinearLayout.LayoutParams(dp(16), 1))
            addView(wheels("结束", end) { end = it }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        layout.space(12)
        layout.addView(text("开始须早于结束，不支持跨午夜。\n上下班时间段不可重叠。保存修改后，该计划会关闭，等待你重新确认。", 12f, muted))
        val error = text("", 12f, Color.rgb(174, 45, 54)).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        layout.addView(error)
        val dialog = AlertDialog.Builder(this).setTitle("${slot.title}时间段")
            .setView(layout).setNegativeButton("取消", null).setPositiveButton("保存", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                when {
                    start >= end -> error.text = "开始时间必须早于结束时间，暂不支持跨午夜"
                    TimeWindow(start, end).overlaps(Store(this).window(ScheduleSlot.entries.single { it != slot })) ->
                        error.text = "上下班时间段不能重叠或共用端点"
                    else -> if (Scheduler(this).changeWindow(slot, TimeWindow(start, end))) {
                        dialog.dismiss()
                        render()
                    }
                }
            }
        }
        dialog.show()
    }

    private fun showSettings() {
        val store = Store(this)
        val notification = getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        val battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        val boeConfigured = BoeLoginSettings(this).configured()
        val barkConfigured = BarkSettings(this).configured()
        val access = NavigationAccess.read(this)
        val exact = Scheduler(this).exactAllowed()
        val layout = column().apply { setPadding(dp(24), dp(8), dp(24), dp(12)) }
        fun entry(label: String, complete: Boolean? = null, action: () -> Unit) {
            val backgroundColor = when (complete) {
                true -> Color.rgb(232, 244, 241)
                false -> Color.rgb(253, 235, 236)
                null -> page
            }
            val textColor = when (complete) {
                true -> teal
                false -> Color.rgb(157, 47, 57)
                null -> ink
            }
            layout.addView(button(label, action = action).apply {
                background = round(backgroundColor, 14)
                setTextColor(textColor)
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        entry("BOE 帐号与自动登录 · ${if (boeConfigured) "已配置" else "未配置"}", boeConfigured) {
            settingsPanel?.dismiss()
            settingsPanel = null
            boeLoginPanel = BoeLoginSettingsDialog.show(this)
        }
        entry("Bark 推送到 iPhone · ${if (barkConfigured) "已配置" else "未配置"}", barkConfigured) {
            settingsPanel?.dismiss()
            settingsPanel = null
            barkPanel = BarkSettingsDialog.show(this)
        }
        entry("无障碍服务 · ${access.label}", access == NavigationAccess.CONNECTED) {
            AlertDialog.Builder(this).setTitle("${getString(R.string.app_name)} · 考勤辅助")
                .setMessage(getString(R.string.service_description))
                .setPositiveButton("前往设置") { _, _ -> settings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                .setNegativeButton("取消", null).show()
        }
        entry("通知 · ${if (notification) "已允许" else "未允许"}", notification) {
            if (Build.VERSION.SDK_INT >= 33 && !notification)
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            else settings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
        entry("精确闹钟 · ${if (exact) "已允许" else "未允许"}", exact) {
            if (Build.VERSION.SDK_INT >= 31)
                settings(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        }
        entry("电池优化 · ${if (battery) "已豁免" else "未豁免"}", battery) {
            settings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        entry("自启动与后台保护（重要） · 需手动检查", false) {
            AlertDialog.Builder(this).setTitle("避免清理任务时关闭无障碍")
                .setMessage("一加 / OPPO：在应用详情 → 耗电管理，开启“允许完全后台行为”和“允许应用自启动”。这与普通电池优化豁免不是同一项；无需为此开启关联启动。\n\n其他品牌请检查本应用的自启动、后台运行和省电限制。允许后台运行可能增加耗电。\n\n正常返回桌面不应要求重新授权；若系统已关闭无障碍，仍需手动开启一次。不能阻止用户强行停止，也不能保证永久授权。")
                .setPositiveButton("打开应用详情") { _, _ ->
                    settings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }.setNegativeButton("取消", null).show()
        }
        entry("先检查锁屏显示权限（不导航） · 需实测", false) {
            startActivity(Intent(this, WakeActivity::class.java).putExtra("preview", true))
        }
        entry("2 分钟后息屏测试（仅一次）") {
            AlertDialog.Builder(this).setTitle("测试自动亮屏与后台启动")
                .setMessage("请先在亮屏时完成“锁屏显示权限检查”。确认后助手会关闭首页和最近任务，你可以熄屏，两分钟后尝试亮屏并导航到考勤页，不提交。安全锁屏不会绕过。\n\n不修改上下班计划，不影响每天尝试次数。失败会记录原因；这不是系统的“强行停止”。")
                .setPositiveButton("安排并退出助手") { _, _ ->
                    if (Scheduler(this).scheduleWakeTest()) {
                        settingsPanel?.dismiss()
                        finishAndRemoveTask()
                    }
                }.setNegativeButton("取消", null).show()
        }
        layout.addView(CheckBox(this).apply {
            text = "专用设备保持面板亮屏"
            textSize = 14f
            isChecked = store.prefs.getBoolean("stayAwake", false)
            setOnCheckedChangeListener { _, checked -> store.prefs.edit().putBoolean("stayAwake", checked).apply() }
        })
        layout.addView(text("绿色表示已配置或当前授权可用，淡红色表示未完成或待核验。配置完成不代表登录或推送已验证成功。" +
            "厂商自启动及锁屏显示无法自动读取，需手动检查和实测，不会仅因打开过设置就标为完成。\n\n" +
            "保持亮屏选项仅在本面板前台有效；定时任务另有短时唤醒机制。无法绕过安全锁屏、关机或系统强行停止。", 12f, muted))
        settingsPanel = AlertDialog.Builder(this).setTitle("运行设置")
            .setView(ScrollView(this).apply { addView(layout) }).setPositiveButton("完成") { _, _ -> render() }.show()
    }

    private fun showHistory() {
        HistoryDialog.show(this)
    }
}
