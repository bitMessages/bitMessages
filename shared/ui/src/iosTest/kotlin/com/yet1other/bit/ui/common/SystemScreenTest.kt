package com.yet1other.bit.ui.common

import platform.UIKit.UIViewController
import kotlin.test.Test
import kotlin.test.assertEquals

class SystemScreenTest {
    private class Screen(private val over: UIViewController?) : UIViewController(nibName = null, bundle = null) {
        val dismissed = mutableListOf<Boolean>()

        override fun presentedViewController(): UIViewController? = over

        override fun dismissViewControllerAnimated(flag: Boolean, completion: (() -> Unit)?) {
            dismissed += flag
        }
    }

    @Test
    fun whatIsOverTheAppGoesAtOnce() {
        val covered = Screen(over = Screen(null))
        SystemScreen.close(covered)
        assertEquals(listOf(false), covered.dismissed)
    }

    @Test
    fun withNothingOverTheAppNothingHappens() {
        val app = Screen(over = null)
        SystemScreen.close(app)
        SystemScreen.close(null)
        assertEquals(emptyList(), app.dismissed)
    }
}
