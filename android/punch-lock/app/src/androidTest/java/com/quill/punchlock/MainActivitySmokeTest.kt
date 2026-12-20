package com.quill.punchlock

import android.Manifest
import android.os.Build
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.quill.punchlock.ui.MainActivity
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@LargeTest
class MainActivitySmokeTest {
    @get:Rule
    val permissionRule: GrantPermissionRule =
        if (Build.VERSION.SDK_INT >= 33) {
            GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            GrantPermissionRule.grant()
        }

    @get:Rule
    val rule = ActivityScenarioRule(MainActivity::class.java)

    @Before
    fun wakeAndFocus() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            var focused = false
            rule.scenario.onActivity { focused = it.hasWindowFocus() }
            if (focused) return
            Thread.sleep(250)
        }
    }

    private fun shell(command: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand(command)
            .use { pfd -> java.io.FileInputStream(pfd.fileDescriptor).use { it.readBytes() } }
    }

    @Test
    fun showsBrandAndInButton() {
        onView(withText("PUNCH LOCK")).check(matches(isDisplayed()))
        // Fresh install is off duty (seeded closed shifts), so the control shows IN.
        onView(withId(R.id.clockAction)).check(matches(withText("IN")))
        onView(withId(R.id.punchBtn)).check(matches(isDisplayed()))
    }
}
