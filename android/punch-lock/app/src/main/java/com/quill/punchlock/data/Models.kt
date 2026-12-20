package com.quill.punchlock.data

/**
 * 1.0.10: what a punch counts as.
 * REGULAR: normal shift time. WINCH_PERSONAL_OT: winch-out in the personal vehicle, guaranteed
 * overtime (time and a half), counted separately from regular hours. WINCH_COMPANY: winch-out in a
 * company vehicle, counted as regular time.
 * Punches saved before 1.0.10 have no kind and load as REGULAR.
 */
enum class PunchKind {
    REGULAR, WINCH_PERSONAL_OT, WINCH_COMPANY;

    val isWinch: Boolean get() = this != REGULAR

    /** Only personal-vehicle winch-outs are separated out as guaranteed OT. */
    val isWinchOt: Boolean get() = this == WINCH_PERSONAL_OT

    companion object {
        fun fromStored(value: String?): PunchKind = entries.firstOrNull { it.name == value } ?: REGULAR
    }
}

data class Segment(
    val id: String,
    val inAt: Long,
    val outAt: Long? = null,
    /** 1.0.10: punch category; REGULAR for every punch saved by earlier versions. */
    val kind: PunchKind = PunchKind.REGULAR,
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
    /** 1.0.8: amount the company already paid toward this expense (e.g. fuel on the company card). Null = blank. */
    val companyPaid: Double? = null,
    /** 1.0.8: fuel details read from a receipt (or typed). */
    val gallons: Double? = null,
    val pricePerGallon: Double? = null,
    /** 1.0.8: other details read from the receipt (station address, fuel grade, time, payment, ...). */
    val receiptDetails: String? = null,
    /** 1.0.8: file name of the saved receipt image in the app's private receipts folder; null if none. */
    val receiptImage: String? = null,
)

data class PunchStore(
    val workerName: String = "",
    val days: Map<String, DayRecord> = emptyMap(),
    val lastPurgeNote: String? = null,
    val overlayEnabled: Boolean = true,
    val expenses: List<Expense> = emptyList(),
)
