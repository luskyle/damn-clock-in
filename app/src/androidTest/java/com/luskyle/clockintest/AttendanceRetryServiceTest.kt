package com.luskyle.clockintest

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.app.AlertDialog
import android.app.UiAutomation
import android.os.Handler
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Button
import android.widget.LinearLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AttendanceRetryServiceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun field(service: NavigationService, name: String) =
        NavigationService::class.java.getDeclaredField(name).apply { isAccessible = true }

    private fun fixture(action: (NavigationService) -> Unit) {
        check(InstrumentationRegistry.getArguments().getString("barkTestDevice") == "true")
        check(!BoeLoginSettings(context).configured() && !BarkSettings(context).configured())
        check(!WakeSession.active() && NavigationService.instance == null)
        instrumentation.runOnMainSync {
            val service = NavigationService()
            ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java)
                .apply { isAccessible = true }.invoke(service, context)
            try {
                field(service, "instance").set(null, service)
                field(service, "running").setBoolean(service, true)
                field(service, "automatic").setBoolean(service, true)
                field(service, "retryDeadline").setLong(service, System.currentTimeMillis() + 120_000)
                field(service, "retryElapsedDeadline").setLong(service, SystemClock.elapsedRealtime() + 120_000)
                action(service)
            } finally {
                service.cancelCurrent("模拟器测试清理；不执行 BOE")
                field(service, "instance").set(null, null)
            }
        }
    }

    private fun queued(service: NavigationService): Boolean =
        (field(service, "handler").get(service) as Handler)
            .hasCallbacks(field(service, "retryFlow").get(service) as Runnable)

    @Test fun tappingAppTitleShowsInstalledVersionWithoutChangingPlans() {
        check(InstrumentationRegistry.getArguments().getString("barkTestDevice") == "true")
        check(!WakeSession.active() && NavigationService.instance == null)
        NotificationDelivery.schedule(context)
        val original = Store(context).prefs.all
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            instrumentation.runOnMainSync {
                fun nodes(view: View): List<View> = listOf(view) +
                    if (view is ViewGroup) (0 until view.childCount).flatMap {
                        nodes(view.getChildAt(it))
                    } else emptyList()
                val title = nodes(activity.window.decorView).filterIsInstance<TextView>()
                    .single { it.text.toString() == "永不迟到" }
                assertTrue(title.performClick())
                val dialog = MainActivity::class.java.getDeclaredField("versionPanel")
                    .apply { isAccessible = true }.get(activity) as AlertDialog
                @Suppress("DEPRECATION")
                val installed = context.packageManager.getPackageInfo(context.packageName, 0)
                val labels = nodes(dialog.window!!.decorView).filterIsInstance<TextView>()
                assertTrue(labels.any { it.text.toString() == "v${installed.versionName}" })
                assertTrue(labels.any { it.text.toString() == "版本代码 ${installed.longVersionCode}" })
                assertTrue(labels.any { it.text.toString() == "检查更新" && it.isClickable })
                assertTrue(dialog.isShowing)
                labels.single { it.text.toString() == "关闭" }.performClick()
                assertEquals(original, Store(context).prefs.all)
            }
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val dialog = MainActivity::class.java.getDeclaredField("versionPanel")
                    .apply { isAccessible = true }.get(activity)
                assertNull(dialog)
            }
        } finally { instrumentation.runOnMainSync { activity.finish() } }
    }

    @Test fun homepageHasOnlyOpenAndRealAttendanceManualActions() {
        check(InstrumentationRegistry.getArguments().getString("barkTestDevice") == "true")
        check(!WakeSession.active() && NavigationService.instance == null)
        val store = Store(context)
        ScheduleSlot.entries.forEach { store.startAttendance(it, AttendanceMode.LOCATION) }
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            instrumentation.runOnMainSync {
                fun labels(view: View): List<String> =
                    (if (view is TextView) listOf(view.text.toString()) else emptyList()) +
                        (if (view is ViewGroup) (0 until view.childCount).flatMap {
                            labels(view.getChildAt(it))
                        } else emptyList())
                val text = labels(activity.window.decorView)
                assertTrue("立即打卡 · 只到打卡页面" in text)
                assertTrue("立即打卡 · 执行一次真实打卡" in text)
                assertFalse(text.any { it.contains("停止本次自动任务") || it.contains("保留计划") ||
                    it.contains("打卡预检") || it.contains("停止测试并关闭全部计划") ||
                    it.contains("立即测试 · 只到页面") || it.contains("立即打卡 · 需再次确认") ||
                    it.contains("最近真实打卡尝试") || it.contains("立即打开 · 只到打卡页面") })
                ScheduleSlot.entries.forEach { assertNotNull(store.lastAttendance(it)) }
            }
        } finally { instrumentation.runOnMainSync { activity.finish() } }
    }

    @Test fun transientFailureQueuesOnlyOneRetryAndManualTakeoverRemovesIt() = fixture { service ->
        service.stop("模拟临时页面不可读")
        assertTrue(field(service, "running").getBoolean(service))
        assertTrue(field(service, "retryWaiting").getBoolean(service))
        assertTrue(queued(service))
        service.prepareManualOperation()
        assertFalse(field(service, "running").getBoolean(service))
        assertFalse(queued(service))
        assertFalse(WakeSession.active())
    }

    @Test fun pageTestStartupRetryKeepsNavigationModeAndCancelsOnTakeover() = fixture { service ->
        field(service, "automatic").setBoolean(service, false)
        field(service, "deadline").setLong(service, System.currentTimeMillis() + 45_000)
        field(service, "elapsedDeadline").setLong(service, SystemClock.elapsedRealtime() + 45_000)
        val attempt = AttendanceAttempt(AttendanceMode.NAVIGATION, false)
        field(service, "attempt").set(service, attempt)
        val retry = NavigationService::class.java.getDeclaredMethod("retryBoeLaunch", String::class.java)
            .apply { isAccessible = true }
        repeat(2) { assertEquals(true, retry.invoke(service, "模拟 BOE 启动退出")) }
        assertEquals(1, field(service, "launchRestarts").getInt(service))
        assertTrue(field(service, "launchRetryWaiting").getBoolean(service))
        assertSame(attempt, field(service, "attempt").get(service))
        assertFalse(attempt.clicked)
        assertNull(field(service, "attendanceSlot").get(service))
        val handler = field(service, "handler").get(service) as Handler
        val pending = field(service, "retryLaunch").get(service) as Runnable
        assertTrue(handler.hasCallbacks(pending))
        MainActivity().onUserInteraction()
        assertTrue(field(service, "running").getBoolean(service))
        assertTrue(handler.hasCallbacks(pending))
        service.prepareManualOperation()
        assertFalse(field(service, "running").getBoolean(service))
        assertFalse(handler.hasCallbacks(pending))
        pending.run()
        assertNull(field(service, "boeStopTask").get(service))
        assertEquals(false, retry.invoke(service, "迟到启动失败回调"))
    }

    @Test fun startupRetriesPastThreeRenewExpiredPageSessionWithoutSubmitting() = fixture { service ->
        field(service, "automatic").setBoolean(service, false)
        field(service, "deadline").setLong(service, System.currentTimeMillis() - 1)
        field(service, "elapsedDeadline").setLong(service, SystemClock.elapsedRealtime() - 1)
        field(service, "launchRestarts").setInt(service, 3)
        val retry = NavigationService::class.java.getDeclaredMethod("retryBoeLaunch", String::class.java)
            .apply { isAccessible = true }
        assertEquals(true, retry.invoke(service, "模拟启动失败"))
        assertEquals(4, field(service, "launchRestarts").getInt(service))
        assertTrue(field(service, "deadline").getLong(service) > System.currentTimeMillis() + 40_000)
        assertTrue(field(service, "elapsedDeadline").getLong(service) > SystemClock.elapsedRealtime() + 40_000)
        assertEquals(AttendanceMode.NAVIGATION, (field(service, "attempt").get(service) as AttendanceAttempt).mode)
        assertNull(field(service, "attendanceSlot").get(service))
        field(service, "launchRetryWaiting").setBoolean(service, false)
        service.prepareManualOperation()
        assertFalse(field(service, "running").getBoolean(service))
    }

    @Test fun startupRetryCannotExtendAutomaticTotalDeadline() = fixture { service ->
        val total = System.currentTimeMillis() + 10_000
        val elapsedTotal = SystemClock.elapsedRealtime() + 10_000
        field(service, "retryDeadline").setLong(service, total)
        field(service, "retryElapsedDeadline").setLong(service, elapsedTotal)
        field(service, "launchRestarts").setInt(service, 10)
        val retry = NavigationService::class.java.getDeclaredMethod("retryBoeLaunch", String::class.java)
            .apply { isAccessible = true }
        assertEquals(true, retry.invoke(service, "模拟第十一次启动失败"))
        assertEquals(total, field(service, "deadline").getLong(service))
        assertEquals(elapsedTotal, field(service, "elapsedDeadline").getLong(service))
        field(service, "retryElapsedDeadline").setLong(service, SystemClock.elapsedRealtime())
        (field(service, "retryLaunch").get(service) as Runnable).run()
        assertFalse(field(service, "running").getBoolean(service))
        assertFalse(field(service, "launchRetryWaiting").getBoolean(service))
        assertNull(field(service, "boeStopTask").get(service))
    }

    @Test fun automaticAttendanceExhaustsThreeClicksBeforeQueuingForceStop() = fixture { service ->
        val attempt = AttendanceAttempt(AttendanceMode.LOCATION, false)
        field(service, "attempt").set(service, attempt)
        field(service, "reentered").setBoolean(service, true)
        val retry = NavigationService::class.java.getDeclaredMethod("retryAfterResultWait")
            .apply { isAccessible = true }
        repeat(3) { index ->
            attempt.markClick(emptySet())
            retry.invoke(service)
            assertEquals(index == 2, queued(service))
            assertEquals(index == 2, field(service, "retryWaiting").getBoolean(service))
            assertTrue(field(service, "running").getBoolean(service))
            assertEquals(index + 1, attempt.clicks)
        }
    }

    @Test fun recordMethodLabelsAreNotButtonsButTwoClickableButtonsStillStop() = fixture { service ->
        val inspect = NavigationService::class.java.getDeclaredMethod(
            "inspectAttendance", List::class.java, Set::class.java).apply { isAccessible = true }
        val page = setOf("考勤打卡", "打卡记录", "定位打卡")
        val nodes = List(3) { index ->
            AccessibilityNodeInfo.obtain().apply {
                packageName = TestPolicy.targetPackage
                text = "定位打卡"
                isVisibleToUser = true
                isEnabled = true
                isClickable = index == 0
            }
        }
        try {
            field(service, "automatic").setBoolean(service, false)
            field(service, "attempt").set(service, AttendanceAttempt(AttendanceMode.LOCATION, true))
            inspect.invoke(service, nodes, page)
            assertFalse(field(service, "running").getBoolean(service))
            assertTrue(Store(context).history().lineSequence().first().contains("预检通过"))
            nodes[1].isClickable = true
            field(service, "running").setBoolean(service, true)
            field(service, "attempt").set(service, AttendanceAttempt(AttendanceMode.LOCATION, true))
            inspect.invoke(service, nodes, page)
            assertFalse(field(service, "running").getBoolean(service))
            assertTrue(Store(context).history().lineSequence().first().contains("不唯一"))
        } finally { nodes.forEach { it.recycle() } }
    }

    @Test fun splitRecordNormalizationStaysWithinNonInteractiveSiblingRows() {
        check(InstrumentationRegistry.getArguments().getString("barkTestDevice") == "true")
        check(NavigationService.instance == null && !WakeSession.active())
        val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            instrumentation.runOnMainSync {
                val page = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                fun row(time: String, method: String? = null, interactive: Boolean = false) {
                    page.addView(LinearLayout(activity).apply {
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                        addView(TextView(activity).apply { text = time })
                        if (method != null) {
                            addView((if (interactive) Button(activity) else TextView(activity)).apply {
                                text = method
                            })
                        }
                    })
                }
                row("2026-11-30 17:39:01", "定位打卡")
                row("2026-11-30 17:39:02", "蓝牙打卡")
                row("2026-11-30 17:39:03", "定位打卡", interactive = true)
                row("2026-11-30 17:39:04")
                row("定位打卡")
                activity.setContentView(page)
            }
            instrumentation.waitForIdleSync()
            fun nodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
                listOf(root) + (0 until root.childCount).mapNotNull(root::getChild).flatMap(::nodes)
            val texts = NavigationService().attendanceTexts(nodes(requireNotNull(automation.rootInActiveWindow)))
            assertTrue("2026-11-30 17:39:01定位打卡" in texts)
            assertTrue("2026-11-30 17:39:02蓝牙打卡" in texts)
            assertFalse("2026-11-30 17:39:03定位打卡" in texts)
            assertFalse("2026-11-30 17:39:04定位打卡" in texts)
        } finally { instrumentation.runOnMainSync { activity.finish() } }
    }

    @Test fun unverifiedForceStopEndsRetryWithoutReopeningOrReportingSuccess() = fixture { service ->
        service.stop("模拟更新弹窗阻塞")
        NavigationService::class.java.getDeclaredMethod("onRetryBoeStopped", String::class.java)
            .apply { isAccessible = true }.invoke(service, "未确认 BOE 已强行停止，请手动检查")
        assertFalse(field(service, "running").getBoolean(service))
        assertEquals(1, field(service, "flowNumber").getInt(service))
        assertFalse(queued(service))
        assertTrue(Store(context).history().contains("未确认 BOE 已强行停止，请手动检查"))
    }

    @Test fun manualTakeoverCancelsForceStopPollingAndLateCompletionCannotRestart() = fixture { service ->
        service.stop("模拟弹窗阻塞")
        val handler = field(service, "handler").get(service) as Handler
        val poll = Runnable { fail("已取消的强行停止回调不应执行") }
        field(service, "boeStopTask").set(service, poll)
        handler.postDelayed(poll, 30_000)
        service.prepareManualOperation()
        assertFalse(handler.hasCallbacks(poll))
        assertNull(field(service, "boeStopTask").get(service))
        NavigationService::class.java.getDeclaredMethod("onRetryBoeStopped", String::class.java)
            .apply { isAccessible = true }.invoke(service, *arrayOf<String?>(null))
        assertFalse(field(service, "running").getBoolean(service))
        assertEquals(1, field(service, "flowNumber").getInt(service))
        assertFalse(queued(service))
    }

    @Test fun explicitStopAndPermissionFailureDoNotQueueAnotherRound() = fixture { service ->
        service.stop("模拟权限阻断", terminal = true)
        assertFalse(field(service, "running").getBoolean(service))
        assertFalse(queued(service))
    }

    @Test fun anotherWakeRequestCannotCreateATimeoutThatKillsTheActiveRetryTask() = fixture { service ->
        service.stop("模拟自动重试等待")
        WakeSession.request(context, System.currentTimeMillis() + 60_000, ScheduleSlot.EVENING)
        assertFalse(WakeSession.active())
        assertTrue(field(service, "running").getBoolean(service))
        assertTrue(queued(service))
    }

    @Test fun newFlowBudgetPreservesOriginalSubmissionTimeAndPendingResult() = fixture {
        val store = Store(context)
        store.startAttendance(ScheduleSlot.MORNING, AttendanceMode.LOCATION)
        assertTrue(store.reserveAttendanceClick(ScheduleSlot.MORNING))
        store.attendanceResult(ScheduleSlot.MORNING, "模拟待核验", false)
        val started = store.attendanceStartedAt(ScheduleSlot.MORNING)
        val result = store.lastAttendance(ScheduleSlot.MORNING)
        store.resetAttendanceBudget(ScheduleSlot.MORNING)
        assertEquals(0, store.attendanceClicks(ScheduleSlot.MORNING))
        assertEquals(started, store.attendanceStartedAt(ScheduleSlot.MORNING))
        assertEquals(result, store.lastAttendance(ScheduleSlot.MORNING))
        assertTrue(store.reserveAttendanceClick(ScheduleSlot.MORNING))
    }

    @Test fun closingOtherSlotDoesNotCancelButClosingActiveSlotDoes() = fixture { service ->
        field(service, "attendanceSlot").set(service, ScheduleSlot.MORNING)
        service.stop("模拟等待重试")
        service.cancelAutomaticSlot(ScheduleSlot.EVENING)
        assertTrue(queued(service))
        service.cancelAutomaticSlot(ScheduleSlot.MORNING)
        assertFalse(queued(service))
    }

    @Test fun successAndExpiredDeadlineNeverRetry() = fixture { service ->
        // No clicks or BOE page: exercise termination without success cleanup or external notification.
        service.stop("模拟终止分支（非真实打卡）", success = true)
        assertFalse(queued(service))
        field(service, "running").setBoolean(service, true)
        field(service, "automatic").setBoolean(service, true)
        field(service, "retryDeadline").setLong(service, System.currentTimeMillis())
        service.stop("模拟截止")
        assertFalse(queued(service))
    }

    @Test fun idleBoeLoginEventsCannotCreateAnAttendanceOrLoginTask() = fixture { service ->
        service.cancelCurrent("转为空闲")
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
            packageName = TestPolicy.targetPackage
            className = "com.meicloud.login.activity.LoginActivity"
            text.add("此账号在其他地方登陆")
        }
        try {
            repeat(10) { service.onAccessibilityEvent(event) }
            assertFalse(field(service, "running").getBoolean(service))
            assertFalse(queued(service))
        } finally { event.recycle() }
    }
}
