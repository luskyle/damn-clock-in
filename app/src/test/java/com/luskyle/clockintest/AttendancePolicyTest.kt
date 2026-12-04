package com.luskyle.clockintest

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class AttendancePolicyTest {
    private val page = setOf("考勤打卡", "打卡记录", "蓝牙打卡", "定位打卡")
    private val pkg = TestPolicy.targetPackage

    @Test fun navigationNeverBecomesSubmissionReady() {
        assertFalse(AttendanceAttempt(AttendanceMode.NAVIGATION, false).ready(pkg, page, 1))
    }

    @Test fun locationRequiresKnownPageAndUniqueButton() {
        for (mode in listOf(AttendanceMode.LOCATION)) {
            val run = AttendanceAttempt(mode, false)
            assertTrue(run.ready(pkg, page, 1))
            assertFalse(run.ready("other.app", page, 1))
            assertFalse(run.ready(pkg, page - "考勤打卡", 1))
            assertFalse(run.ready(pkg, page - "打卡记录", 1))
            assertFalse(run.ready(pkg, page - mode.button!!, 1))
            assertFalse(run.ready(pkg, page, 0))
            assertFalse(run.ready(pkg, page, 2))
        }
    }

    @Test fun dryRunCanInspectButCannotMarkSubmission() {
        val run = AttendanceAttempt(AttendanceMode.LOCATION, true)
        assertTrue(run.ready(pkg, page, 1))
        assertThrows(IllegalStateException::class.java) { run.markClick(page) }
        assertFalse(run.clicked)
        assertFalse(run.hasNewSuccess(page + "打卡成功"))
    }

    @Test fun incompleteReentryWaitsWithoutResettingClicksOrAcceptingAmbiguousButtons() {
        val run = AttendanceAttempt(AttendanceMode.LOCATION, false)
        repeat(2) {
            run.markClick(page)
            assertTrue(run.prepareRetry())
        }
        assertTrue(run.awaitingPage(pkg, setOf("打卡记录", "定位打卡"), 0))
        assertTrue(run.awaitingPage(pkg, page - "考勤打卡", 1))
        assertFalse(run.ready(pkg, page, 0))
        assertEquals(2, run.clicks)
        assertTrue(run.ready(pkg, page, 1))
        assertFalse(run.awaitingPage(pkg, page, 1))
        assertFalse(run.awaitingPage(pkg, page, 2))
        assertFalse(run.awaitingPage("other.app", page, 0))
        run.markClick(page)
        assertFalse(run.awaitingPage(pkg, page, 0))
    }

    @Test fun clickCanOnlyBeClaimedOnce() {
        val run = AttendanceAttempt(AttendanceMode.LOCATION, false)
        run.markClick(page)
        assertTrue(run.clicked)
        assertFalse(run.ready(pkg, page, 1))
        assertThrows(IllegalStateException::class.java) { run.markClick(page) }
    }

    @Test fun retryRequiresWaitingAndStopsAtThreeClicks() {
        val run = AttendanceAttempt(AttendanceMode.LOCATION, false)
        assertFalse(run.prepareRetry())
        repeat(3) { index ->
            assertTrue(run.ready(pkg, page, 1))
            run.markClick(page)
            assertEquals(index + 1, run.clicks)
            assertTrue(run.waitingForResult)
            assertEquals(index < 2, run.prepareRetry())
        }
        assertFalse(run.ready(pkg, page, 1))
        assertThrows(IllegalStateException::class.java) { run.markClick(page) }
    }

    @Test fun newSessionsDoNotInheritPriorSuccessOrExhaustedRetryBudget() {
        repeat(5) {
            val run = AttendanceAttempt(AttendanceMode.LOCATION, false)
            assertEquals(0, run.clicks)
            repeat(AttendanceAttempt.MAX_CLICKS) {
                assertTrue(run.ready(pkg, page, 1))
                run.markClick(page)
                run.prepareRetry()
            }
            assertFalse(run.ready(pkg, page, 1))
            assertTrue(run.hasNewSuccess(page + "打卡成功"))
        }
    }

    @Test fun resumedAttemptPreservesBudgetAndOriginalSuccessBaselineAcrossRetry() {
        val resumed = AttendanceAttempt(AttendanceMode.LOCATION, false, 2)
        resumed.markClick(page)
        assertEquals(3, resumed.clicks)
        assertFalse(resumed.prepareRetry())
        val run = AttendanceAttempt(AttendanceMode.LOCATION, false)
        run.markClick(page)
        assertTrue(run.prepareRetry())
        run.markClick(page)
        assertTrue(run.hasNewSuccess(page + "打卡成功"))
    }

    @Test fun paddedRecordsMatchWithoutTurningBaselineWhitespaceChangesIntoNewRecords() {
        val now = time("2026-12-04T07:41:08")
        val record = "2026-12-04 07:41:08定位打卡"
        val run = AttendanceAttempt(AttendanceMode.LOCATION, false)
        run.markClick(page)
        assertTrue(run.hasNewRecord(page + "$record  ", now, now + 1_000))
        val existing = AttendanceAttempt(AttendanceMode.LOCATION, false)
        existing.markClick(page + " $record ")
        assertFalse(existing.hasNewRecord(page + "$record  ", now, now + 1_000))
        assertFalse(run.hasNewRecord(page + "2026-12-04 07:40:00定位打卡  ", now, now + 1_000))
        assertFalse(run.hasNewRecord(page + "2026-12-04 07:41:08蓝牙打卡  ", now, now + 1_000))
    }

    @Test fun delayedFirstResultStillMatchesAfterAnotherClick() {
        val run = AttendanceAttempt(AttendanceMode.LOCATION, false)
        val firstTime = time("2026-10-29T17:35:00")
        val delayedRecord = "2026-10-29 17:35:01定位打卡"
        run.markClick(page)
        assertTrue(run.prepareRetry())
        run.markClick(page)
        assertTrue(run.hasNewRecord(page + delayedRecord, firstTime, firstTime + 12_000))
        assertThrows(IllegalArgumentException::class.java) {
            AttendanceAttempt(AttendanceMode.LOCATION, false, 4)
        }
    }

    @Test fun successRequiresClickAndNewExactVisibleMarker() {
        val run = AttendanceAttempt(AttendanceMode.LOCATION, false)
        assertFalse(run.hasNewSuccess(page + "打卡成功"))
        run.markClick(page)
        assertFalse(run.hasNewSuccess(page))
        assertFalse(run.hasNewSuccess(page + "打卡失败"))
        assertFalse(run.hasNewSuccess(page + "上次打卡成功"))
        assertTrue(run.hasNewSuccess(page + "打卡成功"))
    }

    @Test fun oldSuccessCannotBeMistakenForThisRequest() {
        val run = AttendanceAttempt(AttendanceMode.LOCATION, false)
        run.markClick(page + "打卡成功")
        assertFalse(run.hasNewSuccess(page + "打卡成功"))
    }

    @Test fun onlyConfirmedActualSuccessRequestsScreenLock() {
        val actual = AttendanceAttempt(AttendanceMode.LOCATION, false)
        assertFalse(actual.shouldLockScreen(true))
        actual.markClick(page)
        assertTrue(actual.shouldLockScreen(true))
        assertFalse(actual.shouldLockScreen(false))
        assertFalse(AttendanceAttempt(AttendanceMode.NAVIGATION, false).shouldLockScreen(true))
        assertFalse(AttendanceAttempt(AttendanceMode.LOCATION, true).shouldLockScreen(true))
        assertFalse(AttendanceAttempt(AttendanceMode.LOCATION, true, 1).shouldLockScreen(true))
    }

    private fun time(value: String): Long = LocalDateTime.parse(value)
        .atZone(TestPolicy.zone).toInstant().toEpochMilli()

    @Test fun newMethodRecordWithinRequestWindowConfirmsResult() {
        val run = AttendanceAttempt(AttendanceMode.LOCATION, false)
        val requestedAt = time("2026-10-29T17:35:00")
        val record = "2026-10-29 17:35:01定位打卡"
        assertFalse(run.hasNewRecord(page + record, requestedAt, requestedAt + 3000))
        run.markClick(page)
        assertTrue(run.hasNewRecord(page + record, requestedAt, requestedAt + 3000))
        assertFalse(run.hasNewRecord(page + "2026-10-29 17:35:01蓝牙打卡", requestedAt, requestedAt + 3000))
        assertFalse(run.hasNewRecord(page + "2026-10-29 17:34:00定位打卡", requestedAt, requestedAt + 3000))
        assertFalse(run.hasNewRecord(page + "2026-10-29 17:40:00定位打卡", requestedAt, requestedAt + 3000))
        assertFalse(run.hasNewRecord(page + record, requestedAt, requestedAt - 1000))
    }

    @Test fun preexistingAndMalformedRecordsCannotConfirmResult() {
        val requestedAt = time("2026-10-29T17:35:00")
        val record = "2026-10-29 17:35:01定位打卡"
        val run = AttendanceAttempt(AttendanceMode.LOCATION, false)
        run.markClick(page + record)
        assertFalse(run.hasNewRecord(page + record, requestedAt, requestedAt + 3000))
        assertFalse(run.hasNewRecord(page + "2026-02-30 17:35:01定位打卡", requestedAt, requestedAt + 3000))
        assertFalse(run.hasNewRecord(page + "2026-10-29 17:35:01定位打卡失败", requestedAt, requestedAt + 3000))
    }

    @Test fun splitRecordMatchesMergedBaselineAndStillRequiresNewLocationWithinWindow() {
        val requestedAt = time("2026-11-30T17:39:00")
        val old = requireNotNull(AttendanceAttempt.recordFromRow(listOf("2026-11-30 17:38:59", "定位打卡")))
        val run = AttendanceAttempt(AttendanceMode.LOCATION, false)
        run.markClick(page + old)
        assertFalse(run.hasNewRecord(page + old, requestedAt, requestedAt + 3000))
        val fresh = requireNotNull(AttendanceAttempt.recordFromRow(listOf("2026-11-30 17:39:01", "定位打卡")))
        assertTrue(run.hasNewRecord(page + fresh, requestedAt, requestedAt + 3000))
        for (row in listOf(
            listOf("2026-11-30 17:39:01", "蓝牙打卡"),
            listOf("2026-11-30 17:30:01", "定位打卡"),
            listOf("2026-11-30 17:49:01", "定位打卡"),
            listOf("2026-02-30 17:39:01", "定位打卡")
        )) {
            val record = requireNotNull(AttendanceAttempt.recordFromRow(row))
            assertFalse(run.hasNewRecord(page + record, requestedAt, requestedAt + 3000))
        }
    }

    @Test fun splitRecordRequiresExactlyOneTimestampAndOneKnownMethodInTheSameRow() {
        for (row in listOf(
            listOf("2026-11-30 17:39:01"),
            listOf("定位打卡"),
            listOf("2026-11-30 17:39:01", "定位打卡失败"),
            listOf("2026-11-30 17:39:01", "定位打卡", "蓝牙打卡"),
            listOf("2026-11-30 17:39:01", "2026-11-30 17:40:01", "定位打卡"),
            listOf("无关文字", "定位打卡")
        )) assertNull(AttendanceAttempt.recordFromRow(row))
    }
}
