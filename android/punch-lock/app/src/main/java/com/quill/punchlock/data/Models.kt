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

data class PunchStore(
    val workerName: String = "",
    val days: Map<String, DayRecord> = emptyMap(),
    val lastPurgeNote: String? = null,
    val overlayEnabled: Boolean = true,
)
