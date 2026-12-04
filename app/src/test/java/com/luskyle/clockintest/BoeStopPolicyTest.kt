package com.luskyle.clockintest

import org.junit.Assert.*
import org.junit.Test

class BoeStopPolicyTest {
    @Test fun onlyExactBoeAppDetailsMayBeStopped() {
        assertTrue(BoeStopPolicy.isBoeDetails("com.android.settings", "BOE移动门户"))
        assertFalse(BoeStopPolicy.isBoeDetails("another.app", "BOE移动门户"))
        assertFalse(BoeStopPolicy.isBoeDetails("com.android.settings", "永不迟到"))
        assertFalse(BoeStopPolicy.isBoeDetails("com.android.settings", ""))
    }

    @Test fun onlyConfirmAfterRequestAndOnlyExactSystemForceStopDialog() {
        assertTrue(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS, BoeStopPolicy.MESSAGE, "强行停止", true))
        assertFalse(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS, BoeStopPolicy.MESSAGE, "强行停止", false))
        assertFalse(BoeStopPolicy.isConfirmation("another.app", BoeStopPolicy.MESSAGE, "强行停止", true))
        assertFalse(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS, "删除所有数据？", "强行停止", true))
        assertFalse(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS, BoeStopPolicy.MESSAGE, "卸载", true))
    }

    @Test fun huaweiDialogStillRequiresPriorRequestExactPackageAndDestructiveAction() {
        assertTrue(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS,
            "可能导致异常。是否强行停止该应用？", "强行停止", true, "HUAWEI"))
        assertFalse(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS,
            BoeStopPolicy.HUAWEI_MESSAGE, "强行停止", false, "HUAWEI"))
        assertFalse(BoeStopPolicy.isConfirmation("another.app",
            BoeStopPolicy.HUAWEI_MESSAGE, "强行停止", true, "HUAWEI"))
        assertFalse(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS,
            BoeStopPolicy.HUAWEI_MESSAGE, "取消", true, "HUAWEI"))
        assertFalse(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS,
            "是否清除该应用的所有数据？", "强行停止", true, "HUAWEI"))
    }

    @Test fun nonHuaweiManufacturersKeepOriginalControlsAndRejectHuaweiOnlyDialog() {
        for (manufacturer in listOf("OnePlus", "OPPO", "samsung", "Google", "", "Unknown")) {
            assertEquals("com.android.settings:id/app_name", BoeStopPolicy.appNameId(manufacturer))
            assertEquals("com.android.settings:id/middle_button", BoeStopPolicy.stopButtonId(manufacturer))
            assertTrue(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS,
                BoeStopPolicy.MESSAGE, "强行停止", true, manufacturer))
            assertFalse(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS,
                BoeStopPolicy.HUAWEI_MESSAGE, "强行停止", true, manufacturer))
        }

        assertFalse(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS,
            BoeStopPolicy.HUAWEI_MESSAGE, "强行停止", true))
    }

    @Test fun honorUsesVerifiedRightButtonAndExactConfirmation() {
        for (manufacturer in listOf("HONOR", "Honor", "honor")) {
            assertEquals("android:id/title", BoeStopPolicy.appNameId(manufacturer))
            assertEquals("com.android.settings:id/right_button", BoeStopPolicy.stopButtonId(manufacturer))
            assertTrue(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS,
                BoeStopPolicy.HUAWEI_MESSAGE, "强行停止", true, manufacturer))
            assertFalse(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS,
                BoeStopPolicy.HUAWEI_MESSAGE, "强行停止", false, manufacturer))
            assertFalse(BoeStopPolicy.isConfirmation("another.app",
                BoeStopPolicy.HUAWEI_MESSAGE, "强行停止", true, manufacturer))
            assertFalse(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS,
                "是否清除该应用的所有数据？", "强行停止", true, manufacturer))
        }
    }

    @Test fun huaweiControlsAreSelectedOnlyForExactManufacturerIgnoringCase() {
        for (manufacturer in listOf("HUAWEI", "Huawei", "huawei")) {
            assertEquals("android:id/title", BoeStopPolicy.appNameId(manufacturer))
            assertEquals("com.android.settings:id/right_button", BoeStopPolicy.stopButtonId(manufacturer))
            assertTrue(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS,
                BoeStopPolicy.HUAWEI_MESSAGE, "强行停止", true, manufacturer))
            assertTrue(BoeStopPolicy.isConfirmation(BoeStopPolicy.SETTINGS,
                BoeStopPolicy.MESSAGE, "强行停止", true, manufacturer))
        }
    }
}
