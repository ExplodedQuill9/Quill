package com.quill.punchlock.data

import java.util.Calendar
import java.util.Locale

/**
 * 1.0.8: turns the text read from a receipt (on-device OCR) into expense fields.
 * Pure Kotlin so it is unit-testable. Everything it returns is shown in the review form
 * so the user can correct it before saving.
 */
object ReceiptParser {
    data class Parsed(
        /** yyyy-MM-dd, or null if no date was found. */
        val date: String? = null,
        val merchant: String? = null,
        val total: Double? = null,
        val gallons: Double? = null,
        val pricePerGallon: Double? = null,
        /** Other lines from the receipt worth keeping (address, fuel grade, time, pump, payment...). */
        val details: String? = null,
        val rawText: String = "",
    )

    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
    )

    private val NUM_DATE = Regex("""\b(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{2,4})\b""")
    private val ISO_DATE = Regex("""\b(20\d{2})[/.\-](\d{1,2})[/.\-](\d{1,2})\b""")
    private val MON_DATE = Regex("""\b(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{2,4})\b""", RegexOption.IGNORE_CASE)
    private val DAY_MON_DATE = Regex("""\b(\d{1,2})\s*(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?,?\s+(\d{2,4})\b""", RegexOption.IGNORE_CASE)

    private val MONEY = Regex("""(?<![A-Za-z\d.])\$?\s*(\d{1,5}(?:,\d{3})*\.\d{2})(?!\d)""")
    private val GALLONS_WORD = Regex("""\b(gallons?|gals?|gl)\b""", RegexOption.IGNORE_CASE)
    private val PPG_WORD = Regex("""(price\s*/?\s*gal|price\s+per\s+gal|\$\s*/\s*gal|/\s*gal\b|ppg|unit\s*price|per\s+gallon|price\s*@|@\s*\$?\d|price\s*/\s*g\b)""", RegexOption.IGNORE_CASE)
    private val DECIMAL3 = Regex("""(?<!\d)(\d{1,2}\.\d{3})(?!\d)""")
    private val DECIMAL_ANY = Regex("""(?<!\d)(\d{1,4}\.\d{1,3})(?!\d)""")

    private val TOTAL_STRONG = Regex("""\b(grand\s*total|total\s*sale|sale\s*total|total\s*due|amount\s*due|balance\s*due|total\s*paid|amount\s*paid|fuel\s*total|total)\b""", RegexOption.IGNORE_CASE)
    private val TOTAL_WEAK = Regex("""\b(amount|purchase|debit|credit|visa|mastercard|amex|paid)\b""", RegexOption.IGNORE_CASE)
    private val NOT_TOTAL = Regex("""\b(sub\s*-?\s*total|subtotal|tax|change|tender(ed)?\s*change|savings|you\s*saved|discount)\b""", RegexOption.IGNORE_CASE)

    private val SKIP_MERCHANT = Regex("""^(receipt|customer\s*copy|merchant\s*copy|welcome|thank\s*you.*|sale|invoice|order.*|store\s*#?\d*|\W*)$""", RegexOption.IGNORE_CASE)
    private val ADDRESS = Regex("""^\d+\s+\w+.*\b(st|street|rd|road|ave|avenue|blvd|hwy|highway|route|rte|dr|drive|ln|lane|way|pkwy|pike|tpke|turnpike)\b""", RegexOption.IGNORE_CASE)
    private val PHONE = Regex("""\(?\d{3}\)?[\s.\-]*\d{3}[\s.\-]\d{4}""")

    private fun year(y: String): Int = if (y.length == 2) 2000 + y.toInt() else y.toInt()

    private fun valid(y: Int, m: Int, d: Int): String? {
        if (m !in 1..12 || d !in 1..31 || y !in 2000..2099) return null
        val c = Calendar.getInstance().apply { isLenient = false; clear(); set(y, m - 1, d) }
        return try {
            c.time
            String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
        } catch (_: Exception) {
            null
        }
    }

    fun findDate(text: String): String? {
        ISO_DATE.find(text)?.let { m -> valid(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let { return it } }
        NUM_DATE.find(text)?.let { m ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); val y = year(m.groupValues[3])
            // US format first (month/day); fall back to day/month if that is the only valid reading.
            valid(y, a, b)?.let { return it }
            valid(y, b, a)?.let { return it }
        }
        MON_DATE.find(text)?.let { m ->
            valid(year(m.groupValues[3]), MONTHS[m.groupValues[1].lowercase().take(3)] ?: 0, m.groupValues[2].toInt())?.let { return it }
        }
        DAY_MON_DATE.find(text)?.let { m ->
            valid(year(m.groupValues[3]), MONTHS[m.groupValues[2].lowercase().take(3)] ?: 0, m.groupValues[1].toInt())?.let { return it }
        }
        return null
    }

    private fun moneyValues(line: String): List<Double> =
        MONEY.findAll(line).mapNotNull { it.groupValues[1].replace(",", "").toDoubleOrNull() }.toList()

    fun parse(text: String): Parsed {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val date = findDate(text)

        // Merchant: first line near the top that looks like a name.
        var merchant: String? = null
        for (l in lines.take(6)) {
            if (SKIP_MERCHANT.matches(l)) continue
            if (ADDRESS.containsMatchIn(l) || PHONE.containsMatchIn(l)) continue
            if (findDate(l) != null && l.length < 24) continue
            val letters = l.count { it.isLetter() }
            if (letters < 3 || letters < l.length / 3) continue
            merchant = l.replace(Regex("""\s{2,}"""), " ")
            break
        }

        // Gallons and price per gallon.
        var gallons: Double? = null
        var ppg: Double? = null
        for ((i, l) in lines.withIndex()) {
            if (ppg == null && PPG_WORD.containsMatchIn(l)) {
                val at = Regex("""@\s*\$?\s*(\d{1,2}\.\d{2,3})""").find(l)?.groupValues?.get(1)?.toDoubleOrNull()
                val v = at ?: DECIMAL3.findAll(l).map { it.value.toDouble() }.lastOrNull()
                    ?: DECIMAL_ANY.findAll(l).map { it.value.toDouble() }.lastOrNull { it < 20 }
                    ?: lines.getOrNull(i + 1)?.let { n -> DECIMAL_ANY.findAll(n).map { it.value.toDouble() }.firstOrNull { it < 20 } }
                    // 1.0.9: Circle K layout prints the price above its label ("$3.259" then "PRICE/G").
                    ?: lines.getOrNull(i - 1)?.takeIf { it.matches(Regex("""\$?\s*\d{1,2}\.\d{2,3}""")) }
                        ?.let { n -> DECIMAL_ANY.findAll(n).map { it.value.toDouble() }.firstOrNull { it < 20 } }
                if (v != null) ppg = v
            }
        }
        for ((i, l) in lines.withIndex()) {
            if (gallons == null && GALLONS_WORD.containsMatchIn(l) && !PPG_WORD.containsMatchIn(l)) {
                val v = DECIMAL_ANY.findAll(l).map { it.value.toDouble() }.firstOrNull()
                    ?: lines.getOrNull(i + 1)?.let { n -> if (n.matches(Regex("""\d{1,4}\.\d{1,3}\s*(gal\w*)?""", RegexOption.IGNORE_CASE))) DECIMAL_ANY.find(n)?.value?.toDouble() else null }
                if (v != null) gallons = v
            }
        }
        // "12.345 GAL @ 3.199" on one line.
        for (l in lines) {
            val m = Regex("""(\d{1,3}\.\d{1,3})\s*(?:gal\w*|g)\s*@\s*\$?\s*(\d{1,2}\.\d{2,3})""", RegexOption.IGNORE_CASE).find(l)
            if (m != null) {
                if (gallons == null) gallons = m.groupValues[1].toDouble()
                if (ppg == null) ppg = m.groupValues[2].toDouble()
            }
        }

        // Total.
        var total: Double? = null
        val strong = mutableListOf<Pair<Int, Double>>()
        for ((i, l) in lines.withIndex()) {
            if (!TOTAL_STRONG.containsMatchIn(l) || NOT_TOTAL.containsMatchIn(l)) continue
            var vals = moneyValues(l)
            if (vals.isEmpty()) vals = lines.getOrNull(i + 1)?.let { moneyValues(it) } ?: emptyList()
            val v = vals.lastOrNull() ?: continue
            val grand = Regex("""grand\s*total|total\s*due|amount\s*due|balance\s*due""", RegexOption.IGNORE_CASE).containsMatchIn(l)
            strong += (if (grand) 1 else 0) to v
        }
        total = strong.lastOrNull { it.first == 1 }?.second ?: strong.lastOrNull()?.second
        if (total == null) {
            for ((i, l) in lines.withIndex()) {
                if (!TOTAL_WEAK.containsMatchIn(l) || NOT_TOTAL.containsMatchIn(l)) continue
                if (PPG_WORD.containsMatchIn(l) || GALLONS_WORD.containsMatchIn(l)) continue
                val vals = moneyValues(l).ifEmpty { lines.getOrNull(i + 1)?.let { moneyValues(it) } ?: emptyList() }
                if (vals.isNotEmpty()) total = vals.last()
            }
        }
        if (total == null && gallons != null && ppg != null) {
            total = ExpenseMath.roundCents(gallons * ppg)
        }
        if (total == null) {
            // Last resort: the largest money value on the receipt.
            total = lines.filterNot { NOT_TOTAL.containsMatchIn(it) }.flatMap { moneyValues(it) }.maxOrNull()
        }

        // Other details: remaining informative lines, in receipt order.
        val used = mutableSetOf<String>()
        merchant?.let { used += it }
        val details = lines.filter { l ->
            if (l in used) return@filter false
            if (l.count { it.isLetterOrDigit() } < 2) return@filter false
            if (TOTAL_STRONG.containsMatchIn(l) && !NOT_TOTAL.containsMatchIn(l)) return@filter false
            true
        }.take(14)
        return Parsed(
            date = date,
            merchant = merchant,
            total = total,
            gallons = gallons,
            pricePerGallon = ppg,
            details = if (details.isEmpty()) null else details.joinToString("\n"),
            rawText = lines.joinToString("\n"),
        )
    }
}

/** 1.0.8: season totals for the Expenses page. */
object ExpenseSummary {
    data class Season(val total: Double, val companyPaid: Double, val owed: Double, val count: Int)

    fun season(expenses: List<Expense>): Season {
        val total = ExpenseMath.roundCents(expenses.sumOf { it.amount })
        val paid = ExpenseMath.roundCents(expenses.sumOf { it.companyPaid ?: 0.0 })
        return Season(total, paid, ExpenseMath.roundCents(total - paid), expenses.size)
    }
}
