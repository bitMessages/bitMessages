package com.yet1other.bit.ui.common

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class OtherWindowsTest {

    /** Without it `setHideOverlayWindows` throws, and the wipe screen would crash the app. */
    @Test
    fun theAppMayHideOtherWindows() {
        val manifest = File("../../app/androidApp/src/main/AndroidManifest.xml").readText()
        assertTrue("<uses-permission android:name=\"android.permission.HIDE_OVERLAY_WINDOWS\" />" in manifest)
    }
}
