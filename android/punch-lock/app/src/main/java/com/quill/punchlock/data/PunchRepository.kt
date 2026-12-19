package com.quill.punchlock.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class PunchRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): PunchStore {
        val raw = prefs.getString(KEY, null) ?: return PunchStore()
        return try {
            decode(raw)
        } catch (_: Exception) {
            PunchStore()
        }
    }

    fun save(store: PunchStore) {
        val raw = encode(store)
        prefs.edit().putString(KEY, raw).commit()
        com.quill.punchlock.diag.PhoneFiles.mirrorPunches(appContext, raw)
    }

    /** Raw stored JSON (the punch data exactly as saved), for export. */
    fun rawJson(): String = prefs.getString(KEY, null) ?: encode(PunchStore())

    /** Pretty JSON of the current punches, for export. */
    fun exportJson(): String = try {
        JSONObject(rawJson()).toString(2)
    } catch (_: Exception) {
        rawJson()
    }

    /**
     * Replaces all punch data with [json] if it parses as a Punch Lock store.
     * Returns false (and changes nothing) if the JSON is not valid.
     */
    fun importJson(json: String): Boolean {
        val store = try {
            val root = JSONObject(json)
            if (!root.has("days")) return false
            decode(json)
        } catch (_: Exception) {
            return false
        }
        save(store)
        return true
    }

    /** Writes the mirror file if missing (e.g. right after updating from 1.0.0). */
    fun ensureMirror() {
        com.quill.punchlock.diag.PhoneFiles.mirrorPunches(appContext, rawJson())
    }

    /** 1.0.6: last mileage rate the user saved with; null if never saved. */
    fun lastRate(): Double? = if (prefs.contains(KEY_RATE)) prefs.getFloat(KEY_RATE, 0.76f).toDouble() else null

    fun saveLastRate(rate: Double) {
        if (rate > 0) prefs.edit().putFloat(KEY_RATE, rate.toFloat()).commit()
    }

    fun openSegment(store: PunchStore = load()): Pair<DayRecord, Segment>? {
        for (day in store.days.values) {
            for (seg in day.segments) {
                if (seg.outAt == null) return day to seg
            }
        }
        return null
    }

    fun newId(): String = "${System.currentTimeMillis().toString(36)}-${UUID.randomUUID().toString().take(6)}"

    private fun num(o: JSONObject, key: String): Double? =
        if (o.has(key) && !o.isNull(key)) o.optDouble(key).takeIf { !it.isNaN() } else null

    private fun encode(store: PunchStore): String {
        val root = JSONObject()
        root.put("workerName", store.workerName)
        root.put("overlayEnabled", store.overlayEnabled)
        if (store.lastPurgeNote != null) root.put("lastPurgeNote", store.lastPurgeNote)
        val days = JSONObject()
        for ((key, day) in store.days) {
            val d = JSONObject()
            d.put("date", day.date)
            d.put("locked", day.locked)
            d.put("shared", day.shared)
            val segs = JSONArray()
            for (seg in day.segments) {
                val s = JSONObject()
                s.put("id", seg.id)
                s.put("inAt", seg.inAt)
                if (seg.outAt != null) s.put("outAt", seg.outAt)
                if (seg.kind != PunchKind.REGULAR) s.put("kind", seg.kind.name)
                segs.put(s)
            }
            d.put("segments", segs)
            days.put(key, d)
        }
        root.put("days", days)
        val expenses = JSONArray()
        for (e in store.expenses) {
            val o = JSONObject()
            o.put("id", e.id)
            o.put("date", e.date)
            o.put("description", e.description)
            o.put("miles", e.miles)
            o.put("rate", e.rate)
            o.put("amount", e.amount)
            if (e.note != null) o.put("note", e.note)
            if (e.userAdded) o.put("userAdded", true)
            if (e.startOdometer != null) o.put("startOdometer", e.startOdometer)
            if (e.endOdometer != null) o.put("endOdometer", e.endOdometer)
            if (e.companyPaid != null) o.put("companyPaid", e.companyPaid)
            if (e.gallons != null) o.put("gallons", e.gallons)
            if (e.pricePerGallon != null) o.put("pricePerGallon", e.pricePerGallon)
            if (!e.receiptDetails.isNullOrBlank()) o.put("receiptDetails", e.receiptDetails)
            if (!e.receiptImage.isNullOrBlank()) o.put("receiptImage", e.receiptImage)
            expenses.put(o)
        }
        root.put("expenses", expenses)
        return root.toString()
    }

    private fun decode(raw: String): PunchStore {
        val root = JSONObject(raw)
        val daysJson = root.optJSONObject("days") ?: JSONObject()
        val days = mutableMapOf<String, DayRecord>()
        val keys = daysJson.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val d = daysJson.getJSONObject(key)
            val segsArr = d.optJSONArray("segments") ?: JSONArray()
            val segs = mutableListOf<Segment>()
            for (i in 0 until segsArr.length()) {
                val s = segsArr.getJSONObject(i)
                segs += Segment(
                    id = s.getString("id"),
                    inAt = s.getLong("inAt"),
                    outAt = if (s.has("outAt") && !s.isNull("outAt")) s.getLong("outAt") else null,
                    kind = PunchKind.fromStored(if (s.has("kind") && !s.isNull("kind")) s.optString("kind") else null),
                )
            }
            days[key] = DayRecord(
                date = d.optString("date", key),
                locked = d.optBoolean("locked", false),
                shared = d.optBoolean("shared", false),
                segments = segs,
            )
        }
        val expenses = mutableListOf<Expense>()
        val expArr = root.optJSONArray("expenses") ?: JSONArray()
        for (i in 0 until expArr.length()) {
            val o = expArr.getJSONObject(i)
            expenses += Expense(
                id = o.optString("id", "expense-$i"),
                date = o.optString("date", ""),
                description = o.optString("description", ""),
                miles = o.optDouble("miles", 0.0),
                rate = o.optDouble("rate", 0.0),
                amount = o.optDouble("amount", 0.0),
                note = if (o.has("note") && !o.isNull("note")) o.optString("note") else null,
                userAdded = o.optBoolean("userAdded", false),
                startOdometer = if (o.has("startOdometer") && !o.isNull("startOdometer")) o.optDouble("startOdometer") else null,
                endOdometer = if (o.has("endOdometer") && !o.isNull("endOdometer")) o.optDouble("endOdometer") else null,
                companyPaid = num(o, "companyPaid"),
                gallons = num(o, "gallons"),
                pricePerGallon = num(o, "pricePerGallon"),
                receiptDetails = if (o.has("receiptDetails") && !o.isNull("receiptDetails")) o.optString("receiptDetails") else null,
                receiptImage = if (o.has("receiptImage") && !o.isNull("receiptImage")) o.optString("receiptImage") else null,
            )
        }
        return PunchStore(
            workerName = root.optString("workerName", ""),
            days = days,
            expenses = expenses,
            lastPurgeNote = if (root.has("lastPurgeNote")) root.optString("lastPurgeNote") else null,
            overlayEnabled = root.optBoolean("overlayEnabled", true),
        )
    }

    companion object {
        private const val PREFS = "punch_lock_v1"
        private const val KEY = "store"

        private const val KEY_RATE = "last_expense_rate"
    }
}
