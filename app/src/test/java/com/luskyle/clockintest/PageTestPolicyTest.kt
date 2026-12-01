package com.luskyle.clockintest

import org.junit.Assert.*
import org.junit.Test

class PageTestPolicyTest {
    private val helper = "com.luskyle.clockintest"
    private val switchAccess = "com.google.android.accessibility.switchaccess"

    @Test fun onlyReturningToHelperAfterBoeOpenedEndsAnOtherwisePendingTest() {
        assertNull(PageTestPolicy.interruption(helper, helper, false, null))
        assertNull(PageTestPolicy.interruption("com.android.systemui", helper, true, null))
        assertTrue(PageTestPolicy.interruption(helper, helper, true, null)!!.contains("手动打开 BOE"))
    }

    @Test fun onlyForegroundSetupWizardCountsAsSwitchAccessInterruption() {
        val wizard = "$switchAccess.setupwizard.activity.SetupWizardActivity"
        assertTrue(PageTestPolicy.isSwitchAccessSetup(switchAccess, wizard))
        assertTrue(PageTestPolicy.isSwitchAccessSetup("com.google.android.marvin.talkback", wizard))
        assertFalse(PageTestPolicy.isSwitchAccessSetup(switchAccess, "$switchAccess.SettingsActivity"))
        assertFalse(PageTestPolicy.isSwitchAccessSetup("another.app", wizard))
        assertNull(PageTestPolicy.interruption(switchAccess, helper, false, null))
        assertNull(PageTestPolicy.interruption(TestPolicy.targetPackage, helper, true, switchAccess))
        assertTrue(PageTestPolicy.interruption(switchAccess, helper, false, switchAccess)!!.contains("开关控制"))
    }
}
