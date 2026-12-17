package com.quill.punchlock.data

data class Segment(
    val id: String,
    val inAt: Long,
    val outAt: Long? = null,
)

data class DayRecord(
    val date: String,
    val locked: Boolean = false,
    val shared: Boolean = false,
    val segments: List<Segment> = emptyList(),
)

/**
 * A recorded expense. Punches are never edited through expenses.
 * [userAdded] is true for expenses entered with Add expense (1.0.5+); only those can be deleted.
 * miles/rate are 0 when the expense was entered as a plain dollar amount.
 */
data class Expense(
    val id: String,
    val date: String,
    val description: String,
    val miles: Double,
    val rate: Double,
    val amount: Double,
    val note: String? = null,
    val userAdded: Boolean = false,
    /** 1.0.6: odometer readings entered with Add expense; null for older expenses. */
    val startOdometer: Double? = null,
    val endOdometer: Double? = null,
)

data class PunchStore(
    val workerName: String = "",
    val days: Map<String, DayRecord> = emptyMap(),
    val lastPurgeNote: String? = null,
    val overlayEnabled: Boolean = true,
    val expenses: List<Expense> = emptyList(),
)
