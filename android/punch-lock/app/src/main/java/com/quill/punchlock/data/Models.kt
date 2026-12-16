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

/** A recorded expense (view only; punches are never edited through this). */
data class Expense(
    val id: String,
    val date: String,
    val description: String,
    val miles: Double,
    val rate: Double,
    val amount: Double,
    val note: String? = null,
)

data class PunchStore(
    val workerName: String = "",
    val days: Map<String, DayRecord> = emptyMap(),
    val lastPurgeNote: String? = null,
    val overlayEnabled: Boolean = true,
    val expenses: List<Expense> = emptyList(),
)
