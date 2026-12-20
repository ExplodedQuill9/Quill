package com.quill.punchlock

import android.view.View
import com.quill.punchlock.ui.MainActivity
import com.quill.punchlock.util.TimeMath
import java.util.Calendar

/** Week offset from the current Sunday–Saturday week to the week that contains [dateKey]. */
fun historyOffset(dateKey: String): Int {
    val target = TimeMath.startOfWeek(TimeMath.parseDateKey(dateKey))
    val current = TimeMath.startOfWeek()
    var weeks = 0
    val cursor = current.clone() as Calendar
    while (TimeMath.dateKey(cursor) != TimeMath.dateKey(target)) {
        if (cursor.before(target)) {
            cursor.add(Calendar.DAY_OF_MONTH, 7)
            weeks += 1
        } else {
            cursor.add(Calendar.DAY_OF_MONTH, -7)
            weeks -= 1
        }
        check(kotlin.math.abs(weeks) <= 520) { "Could not reach week for $dateKey" }
    }
    return weeks
}

/** Opens History on the Sunday–Saturday week that contains [dateKey], even after that week has ended. */
fun showHistoryWeek(activity: MainActivity, dateKey: String) {
    activity.findViewById<View>(R.id.tabHistory).performClick()
    val weeks = historyOffset(dateKey)
    val button = if (weeks < 0) R.id.prevWeekBtn else R.id.nextWeekBtn
    repeat(kotlin.math.abs(weeks)) {
        activity.findViewById<View>(button).performClick()
    }
}
