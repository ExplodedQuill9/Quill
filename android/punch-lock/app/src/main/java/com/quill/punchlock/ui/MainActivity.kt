package com.quill.punchlock.ui

import android.app.DatePickerDialog
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.quill.punchlock.PunchLockApp
import com.quill.punchlock.R
import com.quill.punchlock.data.Expense
import com.quill.punchlock.data.ExpenseMath
import com.quill.punchlock.data.PunchStore
import com.quill.punchlock.databinding.ActivityMainBinding
import com.quill.punchlock.util.TimeMath
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Punch Lock 1.0.6: Today tab (punch button, today's punches and expenses) and History tab
 * (browse any Sun-Sat week). "+ Add expense" on both. Punches cannot be edited or deleted.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val handler = Handler(Looper.getMainLooper())
    private var weekOffset = 0
    private var lastPunchAt = 0L
    private var showHistory = false

    private val tick = object : Runnable {
        override fun run() {
            renderClockOnly()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // 1.0.6: Android 15+ draws edge-to-edge; keep the header below the status bar and
        // the content above the navigation bar.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout(),
            )
            v.setPadding(v.paddingLeft, bars.top + dp(10), v.paddingRight, bars.bottom + dp(8))
            insets
        }
        androidx.core.view.ViewCompat.requestApplyInsets(binding.root)

        binding.punchBtn.setOnClickListener { onPunch() }
        binding.lockTodayBtn.setOnClickListener { onLockToday() }
        binding.addExpenseBtn.setOnClickListener { showAddExpenseDialog() }
        binding.tabToday.setOnClickListener { showHistory = false; renderAll() }
        binding.tabHistory.setOnClickListener { showHistory = true; renderAll() }
        binding.prevWeekBtn.setOnClickListener { weekOffset -= 1; renderHistory() }
        binding.nextWeekBtn.setOnClickListener { weekOffset += 1; renderHistory() }
        showHistory = savedInstanceState?.getBoolean("showHistory") ?: false
        weekOffset = savedInstanceState?.getInt("weekOffset") ?: 0
        renderAll()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("showHistory", showHistory)
        outState.putInt("weekOffset", weekOffset)
    }

    override fun onStart() {
        super.onStart()
        handler.post(tick)
        renderAll()
    }

    override fun onStop() {
        handler.removeCallbacks(tick)
        super.onStop()
    }

    private fun onPunch() {
        val now = System.currentTimeMillis()
        if (now - lastPunchAt < 700) return
        lastPunchAt = now
        val result = PunchLockApp.instance.controller.punch()
        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
        renderAll()
    }

    private fun onLockToday() {
        val result = PunchLockApp.instance.controller.toggleLockToday()
        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
        renderAll()
    }

    private fun renderAll() {
        val store = PunchLockApp.instance.repository.load()
        binding.todayPage.visibility = if (showHistory) View.GONE else View.VISIBLE
        binding.historyPage.visibility = if (showHistory) View.VISIBLE else View.GONE
        binding.tabToday.setBackgroundResource(if (showHistory) R.drawable.bg_tab_off else R.drawable.bg_tab_on)
        binding.tabToday.setTextColor(color(if (showHistory) R.color.text_main else R.color.white))
        binding.tabHistory.setBackgroundResource(if (showHistory) R.drawable.bg_tab_on else R.drawable.bg_tab_off)
        binding.tabHistory.setTextColor(color(if (showHistory) R.color.white else R.color.text_main))
        renderClockOnly()
        renderToday(store)
        renderHistory()
    }

    private fun renderClockOnly() {
        val ctrl = PunchLockApp.instance.controller
        val open = ctrl.openSegment()
        if (open != null) {
            binding.clockAction.text = getString(R.string.action_out)
            binding.clockTime.text = TimeMath.formatElapsed(TimeMath.segmentDurationMs(open.second))
            binding.clockCaption.text = getString(R.string.tap_out)
            binding.clockFace.setBackgroundResource(R.drawable.bg_overlay_face_out)
            binding.punchBtn.contentDescription = getString(R.string.action_out)
        } else {
            binding.clockAction.text = getString(R.string.action_in)
            binding.clockTime.text = TimeMath.formatClock()
            binding.clockCaption.text = getString(R.string.tap_in)
            binding.clockFace.setBackgroundResource(R.drawable.bg_overlay_face_in)
            binding.punchBtn.contentDescription = getString(R.string.action_in)
        }
        val hours = TimeMath.msToHours(ctrl.weekTotalMs(PunchLockApp.instance.repository.load(), 0))
        binding.fortyMeter.text = "This week: ${fmt2(hours)} / ${TimeMath.HOUR_GOAL.toInt()} h"
    }

    private fun renderToday(store: PunchStore) {
        val todayKey = TimeMath.dateKey()
        binding.todayDate.text = longDate(TimeMath.parseDateKey(todayKey))
        val day = store.days[todayKey]
        val total = if (day != null) TimeMath.dayTotalMs(day) else 0L
        binding.todayTotal.text = "${fmt2(TimeMath.msToHours(total))} h"
        binding.lockTodayBtn.text = getString(if (day?.locked == true) R.string.unlock_today else R.string.lock_today)
        binding.todaySegments.removeAllViews()
        if (day == null || day.segments.isEmpty()) {
            binding.todaySegments.addView(subText(getString(R.string.no_punches_today)))
        } else {
            day.segments.forEachIndexed { i, seg ->
                val label = if (day.segments.size == 1) "Punch" else "Punch ${i + 1}"
                val status = if (seg.outAt == null) "On duty now" else if (day.locked) "Locked" else null
                binding.todaySegments.addView(
                    row(
                        "$label: ${TimeMath.formatTime(seg.inAt)} → ${TimeMath.formatTime(seg.outAt)}",
                        "${fmt2(TimeMath.msToHours(TimeMath.segmentDurationMs(seg)))} h",
                        status,
                    ),
                )
            }
        }
        val todays = store.expenses.filter { it.date == todayKey }
        binding.todayExpenseTotal.text = money(todays.sumOf { it.amount })
        binding.todayExpenses.removeAllViews()
        if (todays.isEmpty()) {
            binding.todayExpenses.addView(subText(getString(R.string.no_expenses_day)))
        } else {
            for (e in todays) binding.todayExpenses.addView(expenseRow(e, showDate = false))
        }
    }

    private fun renderHistory() {
        val ctrl = PunchLockApp.instance.controller
        val store = PunchLockApp.instance.repository.load()
        val dates = TimeMath.weekDates(weekOffset)
        binding.weekRange.text = "${TimeMath.formatDayLabel(dates.first())} – ${TimeMath.formatDayLabel(dates.last())}" +
            when {
                weekOffset == 0 -> "\nThis week"
                weekOffset < 0 -> "\n${-weekOffset} week${if (weekOffset == -1) "" else "s"} ago"
                else -> "\n$weekOffset week${if (weekOffset == 1) "" else "s"} ahead"
            }
        val hours = TimeMath.msToHours(ctrl.weekTotalMs(store, weekOffset))
        binding.weekTotal.text = "${fmt2(hours)} h"
        binding.weekProgress.progress = ((hours / TimeMath.HOUR_GOAL) * 100).toInt().coerceIn(0, 100)

        binding.weekDays.removeAllViews()
        val weekKeys = dates.map { TimeMath.dateKey(it) }
        dates.forEachIndexed { idx, cal ->
            val key = TimeMath.dateKey(cal)
            val day = store.days[key]
            val dayExpenses = store.expenses.filter { it.date == key }
            if (idx > 0) binding.weekDays.addView(divider())
            val block = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            val dayHours = if (day != null) TimeMath.msToHours(TimeMath.dayTotalMs(day)) else 0.0
            block.addView(
                row(
                    TimeMath.formatDayLabel(cal) + if (day?.locked == true) "  · Locked" else "",
                    "${fmt2(dayHours)} h",
                    null,
                    bold = true,
                    size = 16f,
                ),
            )
            if (day != null) {
                day.segments.forEachIndexed { i, seg ->
                    val n = if (day.segments.size == 1) "" else " ${i + 1}"
                    block.addView(
                        row(
                            "    Punch$n   ${TimeMath.formatTime(seg.inAt)} → ${TimeMath.formatTime(seg.outAt)}" +
                                if (seg.outAt == null) "  (on duty)" else "",
                            "${fmt2(TimeMath.msToHours(TimeMath.segmentDurationMs(seg)))} h",
                            null,
                            size = 15f,
                        ),
                    )
                }
            }
            for (e in dayExpenses) {
                block.addView(row("    Expense: ${e.description}", money(e.amount), milesLine(e), size = 14f, valueColor = R.color.money))
            }
            binding.weekDays.addView(block)
        }

        val weekExpenses = store.expenses.filter { it.date in weekKeys }.sortedBy { it.date }
        binding.weekExpenseTotal.text = money(weekExpenses.sumOf { it.amount })
        binding.expensesList.removeAllViews()
        if (weekExpenses.isEmpty()) {
            binding.expensesList.addView(subText(getString(R.string.no_expenses_week)))
        } else {
            for (e in weekExpenses) binding.expensesList.addView(expenseRow(e, showDate = true))
        }
    }

    // ---------- Add / delete expense ----------

    private fun showAddExpenseDialog() {
        val repo = PunchLockApp.instance.repository
        val pad = dp(20)
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.white))
            setPadding(pad, dp(4), pad, dp(4))
        }
        val decimal = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL

        // Date: defaults to today, tap to change.
        val chosen = Calendar.getInstance()
        val dateBtn = Button(this).apply {
            isAllCaps = false
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.text_main))
            setBackgroundResource(R.drawable.bg_tab_off)
        }
        fun refreshDate() {
            dateBtn.text = "Date: ${longDate(chosen)}\n(today by default, tap to change)"
        }
        refreshDate()
        dateBtn.setOnClickListener {
            DatePickerDialog(
                this,
                { _, y, m, d -> chosen.set(y, m, d); refreshDate() },
                chosen.get(Calendar.YEAR), chosen.get(Calendar.MONTH), chosen.get(Calendar.DAY_OF_MONTH),
            ).show()
        }

        val desc = labeledField("Description", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        val start = labeledField("Start odometer", decimal, "start odometer")
        val end = labeledField("End odometer", decimal, "end odometer")
        start.second.id = R.id.expenseStartOdometer
        end.second.id = R.id.expenseEndOdometer
        val odoRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        odoRow.addView(start.first, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        odoRow.addView(end.first, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8) })

        val lastEnd = ExpenseMath.lastEndOdometer(repo.load().expenses)
        if (lastEnd != null) start.second.setText(ExpenseMath.fmtOdo(lastEnd))

        val rate = labeledField("Rate per mile ($)", decimal)
        val remembered = repo.lastRate() ?: ExpenseMath.lastRate(repo.load().expenses)
        rate.second.setText(String.format(Locale.US, "%.2f", remembered))

        val milesOut = TextView(this).apply {
            id = R.id.expenseMilesOut
            setTextColor(color(R.color.text_main))
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(10), 0, 0)
        }
        val amountOut = TextView(this).apply {
            id = R.id.expenseAmountOut
            setTextColor(color(R.color.money))
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(2), 0, 0)
        }
        val errorOut = TextView(this).apply {
            id = R.id.expenseErrorOut
            setTextColor(color(R.color.delete))
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(4), 0, 0)
            visibility = View.GONE
        }

        val manual = labeledField("Amount ($)", decimal)
        manual.first.visibility = View.GONE
        var manualMode = false
        val manualToggle = TextView(this).apply {
            id = R.id.expenseManualToggle
            text = "Manual amount instead (non-mileage expense)"
            setTextColor(color(R.color.ink_soft))
            textSize = 14f
            paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            setPadding(0, dp(14), 0, dp(6))
            isClickable = true
            isFocusable = true
        }

        fun refreshPreview() {
            if (manualMode) {
                milesOut.visibility = View.GONE
                amountOut.text = "Manual amount (no mileage)"
                amountOut.setTextColor(color(R.color.text_main))
                errorOut.visibility = View.GONE
                return
            }
            milesOut.visibility = View.VISIBLE
            amountOut.setTextColor(color(R.color.money))
            val p = ExpenseMath.previewOdometer(
                start.second.text?.toString(), end.second.text?.toString(), rate.second.text?.toString(),
            )
            milesOut.text = "Miles: ${p.milesText}"
            amountOut.text = p.amountText
            errorOut.text = p.error ?: ""
            errorOut.visibility = if (p.error == null) View.GONE else View.VISIBLE
        }
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = refreshPreview()
        }
        start.second.addTextChangedListener(watcher)
        end.second.addTextChangedListener(watcher)
        rate.second.addTextChangedListener(watcher)

        manualToggle.setOnClickListener {
            manualMode = !manualMode
            val odoVis = if (manualMode) View.GONE else View.VISIBLE
            odoRow.visibility = odoVis
            rate.first.visibility = odoVis
            manual.first.visibility = if (manualMode) View.VISIBLE else View.GONE
            manualToggle.text = if (manualMode) "Use odometer instead" else "Manual amount instead (non-mileage expense)"
            refreshPreview()
        }
        refreshPreview()

        listOf<View>(
            dateBtn, desc.first, odoRow, rate.first, manual.first, milesOut, amountOut, errorOut, manualToggle,
        ).forEach { form.addView(it) }
        val scroll = android.widget.ScrollView(this).apply {
            setBackgroundColor(color(R.color.white))
            addView(form)
        }

        val title = TextView(this).apply {
            text = "Add expense"
            setTextColor(color(R.color.text_main))
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setBackgroundColor(color(R.color.white))
            setPadding(pad + dp(4), dp(20), pad, dp(8))
        }

        // Light dialog theme so the dialog stays white with dark text even when the phone is in dark mode.
        val dialog = AlertDialog.Builder(this, R.style.Theme_PunchLock_LightDialog)
            .setCustomTitle(title)
            .setView(scroll)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color(R.color.white)))
            val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            val cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
            for (b in listOf(save, cancel)) {
                b.isAllCaps = false
                b.textSize = 16f
                b.setTypeface(b.typeface, Typeface.BOLD)
            }
            cancel.setTextColor(color(R.color.text_main))
            // Save: dark filled button with white text, clearly visible on the white dialog.
            save.setTextColor(color(R.color.white))
            save.backgroundTintList = null
            save.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(color(R.color.ink))
                cornerRadius = dp(8).toFloat()
            }
            save.minWidth = 0
            save.minimumWidth = 0
            save.setPadding(dp(24), dp(8), dp(24), dp(8))
            (save.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.marginStart = dp(8)
            save.setOnClickListener {
                val d = desc.second.text?.toString().orEmpty()
                val res = if (manualMode) ExpenseMath.computeManual(d, manual.second.text?.toString())
                    else ExpenseMath.computeOdometer(
                        d, start.second.text?.toString(), end.second.text?.toString(), rate.second.text?.toString(),
                    )
                when (res) {
                    is ExpenseMath.Result.Error -> {
                        errorOut.text = res.message
                        errorOut.visibility = View.VISIBLE
                        Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                    }
                    is ExpenseMath.Result.Ok -> {
                        PunchLockApp.instance.controller.addExpense(
                            TimeMath.dateKey(chosen), d, res.miles, res.rate, res.amount,
                            res.startOdometer, res.endOdometer,
                        )
                        if (!manualMode) repo.saveLastRate(res.rate)
                        Toast.makeText(this, "Expense saved: ${money(res.amount)}", Toast.LENGTH_SHORT).show()
                        dialog.dismiss()
                        renderAll()
                    }
                }
            }
        }
        dialog.show()
    }

    /** Label above a field (always readable) plus the field itself. */
    private fun labeledField(label: String, type: Int, hint: String? = null): Pair<LinearLayout, EditText> {
        val edit = field(hint ?: label, type).apply {
            setTextColor(color(R.color.text_main))
            setHintTextColor(color(R.color.text_sub))
            backgroundTintList = android.content.res.ColorStateList.valueOf(color(R.color.ink))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        box.addView(TextView(this).apply {
            text = label
            setTextColor(color(R.color.text_main))
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
        })
        box.addView(edit, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        return box to edit
    }

    private fun confirmDelete(e: Expense) {
        AlertDialog.Builder(this)
            .setTitle("Delete expense?")
            .setMessage("${e.description}\n${money(e.amount)} on ${TimeMath.formatDayLabel(TimeMath.parseDateKey(e.date))}")
            .setPositiveButton(R.string.delete) { _, _ ->
                PunchLockApp.instance.controller.deleteExpense(e.id)
                renderAll()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // ---------- view helpers ----------

    private fun field(hint: String, type: Int) = EditText(this).apply {
        this.hint = hint
        inputType = type
        setTextColor(color(R.color.text_main))
        setHintTextColor(color(R.color.text_sub))
        textSize = 16f
    }

    private fun milesLine(e: Expense): String? {
        val parts = mutableListOf<String>()
        val odo = ExpenseMath.odometerLine(e)
        if (odo != null) parts += odo
        else if (e.miles > 0) parts += "${fmt1(e.miles)} mi x ${money(e.rate)}/mi"
        if (!e.note.isNullOrBlank()) parts += e.note!!
        return if (parts.isEmpty()) null else parts.joinToString("\n")
    }

    private fun expenseRow(e: Expense, showDate: Boolean): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = (if (showDate) "${TimeMath.formatDayLabel(TimeMath.parseDateKey(e.date))}: " else "") + e.description
        val content = row(title, money(e.amount), milesLine(e), valueColor = R.color.money)
        box.addView(content, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (e.userAdded) {
            box.addView(Button(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = getString(R.string.delete)
                isAllCaps = false
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(color(R.color.delete))
                setOnClickListener { confirmDelete(e) }
            })
        }
        return box
    }

    private fun row(
        title: String,
        value: String,
        meta: String?,
        bold: Boolean = false,
        size: Float = 15f,
        valueColor: Int = R.color.text_main,
    ): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        line.addView(TextView(this).apply {
            text = title
            setTextColor(color(R.color.text_main))
            textSize = size
            if (bold) setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        line.addView(TextView(this).apply {
            text = value
            setTextColor(color(valueColor))
            textSize = size + 1f
            setTypeface(typeface, Typeface.BOLD)
        })
        box.addView(line)
        if (!meta.isNullOrBlank()) box.addView(TextView(this).apply {
            text = meta
            setTextColor(color(R.color.text_sub))
            textSize = 13f
        })
        return box
    }

    private fun subText(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(color(R.color.text_sub))
        textSize = 15f
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun divider() = View(this).apply {
        setBackgroundResource(R.drawable.divider)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
    }

    private fun color(id: Int) = ContextCompat.getColor(this, id)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun fmt2(v: Double) = String.format(Locale.US, "%.2f", v)
    private fun fmt1(v: Double) = String.format(Locale.US, "%.1f", v)
    private fun money(v: Double) = String.format(Locale.US, "$%.2f", v)
    private fun longDate(cal: Calendar) = SimpleDateFormat("EEEE, MMM d, yyyy", Locale.US).format(cal.time)
}
