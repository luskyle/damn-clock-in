package com.luskyle.clockintest

internal object PageTestPolicy {
    private val switchAccessPackages = setOf(
        "com.google.android.accessibility.switchaccess", "com.google.android.marvin.talkback"
    )

    fun isSwitchAccessSetup(packageName: String, className: String): Boolean =
        packageName in switchAccessPackages && className.startsWith("com.google.android.accessibility.switchaccess.setupwizard.") &&
            className.substringAfterLast('.') == "SetupWizardActivity"

    fun interruption(
        foreground: String, helperPackage: String, confirmedReturn: Boolean, setupPackage: String?
    ): String? = when {
        foreground == setupPackage ->
            "系统「开关控制」设置指南遮挡了 BOE；请退出指南后重试，未点击打卡"
        foreground == helperPackage && confirmedReturn ->
            "BOE 已离开前台，可能启动异常或已返回助手；请先手动打开 BOE，再重新测试，未点击打卡"
        else -> null
    }
}
