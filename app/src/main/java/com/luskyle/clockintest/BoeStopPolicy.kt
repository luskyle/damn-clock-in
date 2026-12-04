package com.luskyle.clockintest

object BoeStopPolicy {
    const val SETTINGS = "com.android.settings"
    const val APP_NAME = "com.android.settings:id/app_name"
    const val STOP_BUTTON = "com.android.settings:id/middle_button"
    const val CONFIRM = "android:id/button1"
    const val MESSAGE = "强行停止某个应用可能会导致其出现异常。"
    const val HUAWEI_MESSAGE = "可能导致异常。是否强行停止该应用？"

    private fun usesRightButton(manufacturer: String): Boolean =
        manufacturer.equals("HUAWEI", ignoreCase = true) ||
            manufacturer.equals("HONOR", ignoreCase = true)

    fun appNameId(manufacturer: String): String =
        if (usesRightButton(manufacturer)) "android:id/title" else APP_NAME

    fun stopButtonId(manufacturer: String): String =
        if (usesRightButton(manufacturer)) "com.android.settings:id/right_button" else STOP_BUTTON

    fun isBoeDetails(packageName: String, appName: String): Boolean =
        packageName == SETTINGS && appName == "BOE移动门户"

    fun isConfirmation(
        packageName: String, message: String, button: String, requested: Boolean,
        manufacturer: String = ""
    ): Boolean =
        requested && packageName == SETTINGS &&
            (message == MESSAGE || (usesRightButton(manufacturer) && message == HUAWEI_MESSAGE)) &&
            button == "强行停止"
}
