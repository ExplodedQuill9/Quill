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
import androidx.test.rule.GrantPermissionRule
import com.quill.punchlock.ui.MainActivity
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

    @Test
    fun showsBrandAndInButton() {
        onView(withText("PUNCH LOCK")).check(matches(isDisplayed()))
        // 1.0.1 one-time correction leaves Dec 16 punched in since 4:05 PM, so the button shows OUT.
        onView(withId(R.id.clockAction)).check(matches(withText("OUT")))
        onView(withId(R.id.punchBtn)).check(matches(isDisplayed()))
    }
}
