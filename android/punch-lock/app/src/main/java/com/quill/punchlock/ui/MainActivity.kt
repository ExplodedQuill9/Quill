package com.quill.punchlock.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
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
import android.widget.ScrollView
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
    private var showExpenses = false

    // 1.0.8 receipt capture
    private var pendingCapture: java.io.File? = null
    private var pendingCapturePath: String? = null
    private lateinit var takePicture: androidx.activity.result.ActivityResultLauncher<android.net.Uri>
    private lateinit var pickImage: androidx.activity.result.ActivityResultLauncher<String>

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
        setupHiddenAdjustTrigger()
        binding.winchBtn.setOnClickListener { onWinch() }
        binding.lockTodayBtn.setOnClickListener { onLockToday() }
        registerReceiptLaunchers()
        binding.addExpenseBtn.setOnClickListener { showAddExpenseDialog() }
        binding.menuBtn.setOnClickListener { showMenu() }
        binding.scanReceiptBtn.setOnClickListener { showScanChoice() }
        binding.expensesBackBtn.setOnClickListener { showExpenses = false; renderAll() }
        binding.tabToday.setOnClickListener { showHistory = false; showExpenses = false; renderAll() }
        binding.tabHistory.setOnClickListener { showHistory = true; showExpenses = false; renderAll() }
        binding.prevWeekBtn.setOnClickListener { weekOffset -= 1; renderHistory() }
        binding.nextWeekBtn.setOnClickListener { weekOffset += 1; renderHistory() }
        showHistory = savedInstanceState?.getBoolean("showHistory") ?: false
        showExpenses = savedInstanceState?.getBoolean("showExpenses") ?: false
        pendingCapturePath = savedInstanceState?.getString("pendingCapturePath")
        weekOffset = savedInstanceState?.getInt("weekOffset") ?: 0
        renderAll()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("showHistory", showHistory)
        outState.putInt("weekOffset", weekOffset)
        outState.putBoolean("showExpenses", showExpenses)
        pendingCapturePath?.let { outState.putString("pendingCapturePath", it) }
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


    // ---------- 1.0.11 hidden Adjust Punches editor ----------
    // Five quick taps on the "PUNCH LOCK" title (within 2.5 s) open it. Nothing visible is added.

    private val titleTapTimes = ArrayDeque<Long>()

    private fun setupHiddenAdjustTrigger() {
        val title = binding.appTitle
        title.isSoundEffectsEnabled = false
        title.setOnClickListener {
            val now = android.os.SystemClock.elapsedRealtime()
            titleTapTimes.addLast(now)
            while (titleTapTimes.isNotEmpty() && now - titleTapTimes.first() > 2500L) titleTapTimes.removeFirst()
            if (titleTapTimes.size >= 5) {
                titleTapTimes.clear()
                showAdjustPunches()
            }
        }
    }

    private fun punchTypeLabel(seg: com.quill.punchlock.data.Segment) = if (seg.kind.isWinch) "Winch" else "Punch"

    private fun adjustTimeText(ts: Long?): String = if (ts == null) "Still running" else TimeMath.formatTime(ts)

    private fun showAdjustPunches() {
        val entries = com.quill.punchlock.data.PunchAdjust.allPunches(PunchLockApp.instance.repository.load())
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.white))
            setPadding(dp(20), dp(4), dp(20), dp(4))
        }
        lateinit var d: AlertDialog
        if (entries.isEmpty()) box.addView(subText("No punches recorded yet."))
        for (e in entries) {
            val seg = e.seg
            val hours = "${fmt2(TimeMath.msToHours(TimeMath.segmentDurationMs(seg)))} h"
            val label = TimeMath.formatDayLabel(TimeMath.parseDateKey(e.dayKey))
            val meta = "${punchTypeLabel(seg)}   ${TimeMath.formatTime(seg.inAt)} → ${adjustTimeText(seg.outAt)}" +
                (if (e.locked) "   · Locked" else "") +
                (if (seg.kind == com.quill.punchlock.data.PunchKind.WINCH_COMPANY) "   · Company vehicle" else "")
            val r = row(label, hours, meta)
            r.setPadding(0, dp(10), 0, dp(10))
            r.isClickable = true
            r.setOnClickListener {
                d.dismiss()
                showEditPunch(e.seg.id)
            }
            box.addView(r)
            box.addView(divider())
        }
        val scroll = ScrollView(this).apply { addView(box) }
        d = lightDialog().setTitle("Adjust Punches").setView(scroll).setNegativeButton("Close", null).create()
        d.setOnShowListener {
            d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color(R.color.white)))
            d.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply { isAllCaps = false; setTextColor(color(R.color.text_main)); setTypeface(typeface, Typeface.BOLD) }
        }
        d.show()
    }

    private fun timeButton(text: String) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 18f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(color(R.color.text_main))
        backgroundTintList = android.content.res.ColorStateList.valueOf(color(R.color.paper))
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setPadding(dp(14), 0, dp(14), 0)
    }

    private fun showEditPunch(id: String) {
        val repo = PunchLockApp.instance.repository
        val entry = com.quill.punchlock.data.PunchAdjust.find(repo.load(), id) ?: run { showAdjustPunches(); return }
        val seg = entry.seg
        val dayBase = TimeMath.parseDateKey(entry.dayKey).timeInMillis
        var newIn = seg.inAt
        var newOut: Long? = seg.outAt

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.white))
            setPadding(dp(20), dp(4), dp(20), dp(4))
        }
        box.addView(subText("${TimeMath.formatDayLabel(TimeMath.parseDateKey(entry.dayKey))}  ·  ${punchTypeLabel(seg)}" + if (entry.locked) "  ·  Locked" else ""))
        val inBtn = timeButton("")
        val outBtn = timeButton("")
        val hoursText = subText("")
        fun refresh() {
            inBtn.text = "Clock-In:  ${TimeMath.formatTime(newIn)}"
            outBtn.text = if (newOut == null) "Clock-Out:  Still running  (tap to set)" else "Clock-Out:  ${TimeMath.formatTime(newOut)}"
            val end = newOut
            hoursText.text = if (end == null) "Still running" else "${fmt2(TimeMath.msToHours(maxOf(0L, end - newIn)))} h"
        }
        inBtn.setOnClickListener {
            val c = Calendar.getInstance().apply { timeInMillis = newIn }
            TimePickerDialog(this, { _, h, m ->
                val candidate = com.quill.punchlock.data.PunchAdjust.clockInAt(dayBase, h, m, seg.inAt)
                newIn = candidate
                val o = newOut
                if (o != null && o <= newIn) {
                    // Keep a clock-out that now falls before the clock-in on the next day.
                    val oc = Calendar.getInstance().apply { timeInMillis = o }
                    newOut = com.quill.punchlock.data.PunchAdjust.clockOutAt(newIn, oc.get(Calendar.HOUR_OF_DAY), oc.get(Calendar.MINUTE), o)
                }
                refresh()
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show()
        }
        outBtn.setOnClickListener {
            val c = Calendar.getInstance().apply { timeInMillis = newOut ?: newIn }
            TimePickerDialog(this, { _, h, m ->
                newOut = com.quill.punchlock.data.PunchAdjust.clockOutAt(newIn, h, m, newOut)
                refresh()
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show()
        }
        refresh()
        box.addView(inBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)).apply { topMargin = dp(6) })
        box.addView(outBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)).apply { topMargin = dp(10) })
        box.addView(hoursText)
        box.addView(Button(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = "Delete this punch"
            isAllCaps = false
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.delete))
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity, R.style.Theme_PunchLock_LightDialog)
                    .setTitle("Delete this punch?")
                    .setMessage("${TimeMath.formatDayLabel(TimeMath.parseDateKey(entry.dayKey))}: ${punchTypeLabel(seg)} ${TimeMath.formatTime(seg.inAt)} → ${adjustTimeText(seg.outAt)}")
                    .setPositiveButton("Delete") { _, _ ->
                        val updated = com.quill.punchlock.data.PunchAdjust.delete(repo.load(), id)
                        if (updated != null) repo.save(updated)
                        renderAll()
                        showAdjustPunches()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        val d = lightDialog()
            .setTitle("Edit punch")
            .setView(box)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel") { _, _ -> showAdjustPunches() }
            .create()
        d.setOnShowListener {
            d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color(R.color.white)))
            styleDialogButtons(d)
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val o = newOut
                if (o != null && o <= newIn) {
                    Toast.makeText(this, "Clock-out must be after clock-in.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val updated = com.quill.punchlock.data.PunchAdjust.update(repo.load(), id, newIn, o)
                if (updated != null) repo.save(updated)
                renderAll()
                d.dismiss()
                showAdjustPunches()
            }
        }
        d.setOnCancelListener { showAdjustPunches() }
        d.show()
    }

    private fun onPunch() {
        val now = System.currentTimeMillis()
        if (now - lastPunchAt < 700) return
        lastPunchAt = now
        val result = PunchLockApp.instance.controller.punch()
        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
        renderAll()
    }

    /**
     * 1.0.10 secondary button:
     *  - off duty: Winch In (asks personal vs company vehicle)
     *  - on a winch-out: Switch to Regular Shift (ends the winch-out and starts a regular shift now)
     *  - on a regular shift: Switch to Winch-Out (asks vehicle, ends the shift and starts the winch-out now)
     */
    private fun onWinch() {
        val now = System.currentTimeMillis()
        if (now - lastPunchAt < 700) return
        lastPunchAt = now
        val ctrl = PunchLockApp.instance.controller
        val open = ctrl.openSegment()
        if (open != null && open.second.kind.isWinch) {
            val result = ctrl.switchWinchToRegular()
            Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
            renderAll()
            return
        }
        showWinchVehicleChoice(switchFromRegular = open != null)
    }

    private fun showWinchVehicleChoice(switchFromRegular: Boolean = false) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.white))
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        lateinit var d: AlertDialog
        fun choice(label: String, tint: Int, kind: com.quill.punchlock.data.PunchKind) = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.white))
            backgroundTintList = android.content.res.ColorStateList.valueOf(color(tint))
            setOnClickListener {
                d.dismiss()
                val c = PunchLockApp.instance.controller
                val result = if (switchFromRegular) c.switchRegularToWinch(kind) else c.winchIn(kind)
                Toast.makeText(this@MainActivity, result.message, Toast.LENGTH_SHORT).show()
                renderAll()
            }
        }
        box.addView(
            choice("Personal Vehicle (separate winch hours)", R.color.brass_deep, com.quill.punchlock.data.PunchKind.WINCH_PERSONAL_OT),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(60)),
        )
        box.addView(
            choice("Company Vehicle (Regular Time)", R.color.ink, com.quill.punchlock.data.PunchKind.WINCH_COMPANY),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(60)).apply { topMargin = dp(10) },
        )
        d = lightDialog().setTitle(if (switchFromRegular) "Switch to winch-out" else "Start winch-out").setView(box).setNegativeButton("Cancel", null).create()
        d.setOnShowListener {
            d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color(R.color.white)))
            d.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply { isAllCaps = false; setTextColor(color(R.color.text_main)); setTypeface(typeface, Typeface.BOLD) }
        }
        d.show()
    }

    private fun onLockToday() {
        val result = PunchLockApp.instance.controller.toggleLockToday()
        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
        renderAll()
    }

    private fun renderAll() {
        val store = PunchLockApp.instance.repository.load()
        binding.todayPage.visibility = if (!showHistory && !showExpenses) View.VISIBLE else View.GONE
        binding.historyPage.visibility = if (showHistory && !showExpenses) View.VISIBLE else View.GONE
        binding.expensesPage.visibility = if (showExpenses) View.VISIBLE else View.GONE
        val todayOn = !showHistory && !showExpenses
        val historyOn = showHistory && !showExpenses
        binding.tabToday.setBackgroundResource(if (todayOn) R.drawable.bg_tab_on else R.drawable.bg_tab_off)
        binding.tabToday.setTextColor(color(if (todayOn) R.color.white else R.color.text_main))
        binding.tabHistory.setBackgroundResource(if (historyOn) R.drawable.bg_tab_on else R.drawable.bg_tab_off)
        binding.tabHistory.setTextColor(color(if (historyOn) R.color.white else R.color.text_main))
        renderClockOnly()
        renderToday(store)
        renderHistory()
        renderExpenses(store)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (showExpenses) {
            showExpenses = false
            renderAll()
        } else {
            super.onBackPressed()
        }
    }

    // ---------- 1.0.8 menu, expenses page, receipts ----------

    private fun lightDialog(): AlertDialog.Builder = AlertDialog.Builder(this, R.style.Theme_PunchLock_LightDialog)

    private fun showMenu() {
        val items = arrayOf("Expenses")
        val d = lightDialog()
            .setTitle("Menu")
            .setItems(items) { _, which ->
                if (which == 0) { showExpenses = true; renderAll() }
            }
            .setNegativeButton("Close", null)
            .create()
        d.setOnShowListener {
            d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color(R.color.white)))
        }
        d.show()
        d.listView?.post {
            val lv = d.listView ?: return@post
            for (i in 0 until lv.childCount) (lv.getChildAt(i) as? TextView)?.apply {
                setTextColor(color(R.color.text_main)); textSize = 18f
            }
        }
    }

    private fun renderExpenses(store: PunchStore) {
        val season = com.quill.punchlock.data.ExpenseSummary.season(store.expenses)
        binding.seasonSummary.removeAllViews()
        binding.seasonSummary.addView(row("Total expenses", money(season.total), null, size = 16f, valueColor = R.color.money))
        binding.seasonSummary.addView(row("Company paid", money(season.companyPaid), null, size = 16f))
        binding.seasonSummary.addView(divider())
        binding.seasonSummary.addView(
            row("Company owes", money(season.owed), "Total expenses minus company paid", bold = true, size = 18f, valueColor = R.color.money),
        )
        binding.allExpensesList.removeAllViews()
        if (store.expenses.isEmpty()) {
            binding.allExpensesList.addView(subText("No expenses yet."))
        } else {
            val sorted = store.expenses.withIndex().sortedWith(compareByDescending<IndexedValue<Expense>> { it.value.date }.thenByDescending { it.index })
            for ((n, iv) in sorted.withIndex()) {
                if (n > 0) binding.allExpensesList.addView(divider())
                binding.allExpensesList.addView(expenseEntry(iv.value))
            }
        }
    }

    private fun expenseEntry(e: Expense): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        box.addView(row(TimeMath.formatDayLabel(TimeMath.parseDateKey(e.date)), "", null, bold = true, size = 14f))
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(row(e.description, money(e.amount), milesLine(e), bold = true, size = 16f, valueColor = R.color.money),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(head)

        val extra = mutableListOf<String>()
        if (e.gallons != null || e.pricePerGallon != null) {
            val g = e.gallons?.let { "Gallons: " + String.format(Locale.US, "%.3f", it) }
            val p = e.pricePerGallon?.let { "Price/gal: " + String.format(Locale.US, "$%.3f", it) }
            extra += listOfNotNull(g, p).joinToString("   ")
        }
        if (!e.receiptDetails.isNullOrBlank()) extra += e.receiptDetails!!.trim()
        if (extra.isNotEmpty()) box.addView(TextView(this).apply {
            text = extra.joinToString("\n")
            setTextColor(color(R.color.text_sub))
            textSize = 14f
            setPadding(0, dp(2), 0, dp(2))
        })

        box.addView(TextView(this).apply {
            text = "Company paid: " + (e.companyPaid?.let { money(it) } ?: "—")
            setTextColor(color(R.color.text_main))
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(2))
        })

        val buttons = com.google.android.material.chip.ChipGroup(this).apply { isSingleLine = false }
        fun smallBtn(label: String, tint: Int) = Button(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(tint))
        }
        buttons.addView(smallBtn("Company paid", R.color.ink).apply { setOnClickListener { showCompanyPaidDialog(e) } })
        buttons.addView(smallBtn("Edit", R.color.ink).apply { setOnClickListener { showAddExpenseDialog(existing = e) } })
        if (e.userAdded) {
            buttons.addView(smallBtn(getString(R.string.delete), R.color.delete).apply { setOnClickListener { confirmDelete(e) } })
        }
        box.addView(buttons)
        return box
    }

    private fun showCompanyPaidDialog(e: Expense) {
        val decimal = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        val f = labeledField("Company paid ($)", decimal, "")
        f.second.id = R.id.companyPaidField
        e.companyPaid?.let { f.second.setText(fmt2(it)) }
        val note = subText("What the company already paid toward this expense, such as fuel bought with the company card. Leave blank if nothing was paid.")
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.white))
            setPadding(dp(20), dp(4), dp(20), dp(4))
            addView(TextView(this@MainActivity).apply {
                text = e.description + "  " + money(e.amount)
                setTextColor(color(R.color.text_main)); textSize = 16f
            })
            addView(f.first)
            addView(note)
        }
        val err = TextView(this).apply { setTextColor(color(R.color.delete)); textSize = 15f; visibility = View.GONE }
        form.addView(err)
        val d = lightDialog().setTitle("Company paid").setView(form)
            .setPositiveButton("Save", null).setNegativeButton("Cancel", null).create()
        d.setOnShowListener {
            d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color(R.color.white)))
            styleDialogButtons(d)
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val t = f.second.text?.toString()?.trim().orEmpty()
                if (t.isEmpty()) {
                    PunchLockApp.instance.controller.setCompanyPaid(e.id, null)
                } else {
                    val v = ExpenseMath.parseNumber(t)
                    if (v == null) { err.text = "Company paid must be a dollar amount."; err.visibility = View.VISIBLE; return@setOnClickListener }
                    PunchLockApp.instance.controller.setCompanyPaid(e.id, ExpenseMath.roundCents(v))
                }
                d.dismiss()
                renderAll()
            }
        }
        d.show()
    }

    private fun styleDialogButtons(d: AlertDialog) {
        val save = d.getButton(AlertDialog.BUTTON_POSITIVE)
        val cancel = d.getButton(AlertDialog.BUTTON_NEGATIVE)
        for (b in listOfNotNull(save, cancel)) {
            b.isAllCaps = false
            b.textSize = 16f
            b.setTypeface(b.typeface, Typeface.BOLD)
        }
        cancel?.setTextColor(color(R.color.text_main))
        if (save != null) {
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
        }
    }

    private fun registerReceiptLaunchers() {
        takePicture = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { ok ->
            val f = pendingCapture ?: pendingCapturePath?.let { java.io.File(it) }
            if (ok && f != null && f.length() > 0) onReceiptImage(f) else f?.delete()
        }
        pickImage = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                val f = com.quill.punchlock.data.ReceiptStore.newCaptureFile(this)
                try {
                    contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
                    onReceiptImage(f)
                } catch (_: Exception) {
                    Toast.makeText(this, "Could not open that image.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showScanChoice() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.white))
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        lateinit var d: AlertDialog
        fun choice(label: String, action: () -> Unit) = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(color(R.color.white))
            backgroundTintList = android.content.res.ColorStateList.valueOf(color(R.color.ink))
            setOnClickListener { d.dismiss(); action() }
        }
        box.addView(choice("Take photo of receipt") { launchCamera() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)))
        box.addView(choice("Choose a saved receipt image") { pickImage.launch("image/*") },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)).apply { topMargin = dp(10) })
        d = lightDialog().setTitle("Scan receipt").setView(box).setNegativeButton("Cancel", null).create()
        d.setOnShowListener {
            d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(color(R.color.white)))
            d.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply { isAllCaps = false; setTextColor(color(R.color.text_main)); setTypeface(typeface, Typeface.BOLD) }
        }
        d.show()
    }

    private fun launchCamera() {
        val f = com.quill.punchlock.data.ReceiptStore.newCaptureFile(this)
        pendingCapture = f
        pendingCapturePath = f.absolutePath
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)
            takePicture.launch(uri)
        } catch (ex: Exception) {
            Toast.makeText(this, "No camera app available. Use Choose saved image.", Toast.LENGTH_LONG).show()
        }
    }

    /** Reads the receipt on the phone, then opens the expense form pre-filled for review. */
    private fun onReceiptImage(f: java.io.File) {
        Toast.makeText(this, "Reading receipt…", Toast.LENGTH_SHORT).show()
        com.quill.punchlock.data.ReceiptStore.readText(this, f) { text ->
            val parsed = com.quill.punchlock.data.ReceiptParser.parse(text ?: "")
            showExpenses = true
            renderAll()
            showAddExpenseDialog(receipt = parsed, receiptFile = f, readFailed = text == null)
        }
    }

    private fun renderClockOnly() {
        val ctrl = PunchLockApp.instance.controller
        val open = ctrl.openSegment()
        val openWinch = open != null && open.second.kind.isWinch
        if (openWinch) {
            val seg = open!!.second
            binding.clockAction.text = "WINCH\nOUT"
            binding.clockAction.textSize = 28f
            binding.clockTime.text = TimeMath.formatElapsed(TimeMath.segmentDurationMs(seg))
            binding.clockCaption.text = "Tap to end winch-out"
            binding.clockFace.setBackgroundResource(R.drawable.bg_overlay_face_out)
            binding.punchBtn.contentDescription = "Winch out"
            binding.winchBtn.text = "Switch to Regular Shift"
            binding.winchStatus.visibility = View.VISIBLE
            binding.winchStatus.text = "Winch-out running since ${TimeMath.formatTime(seg.inAt)}  ·  " +
                if (seg.kind == com.quill.punchlock.data.PunchKind.WINCH_PERSONAL_OT) "Personal vehicle" else "Company vehicle · Regular time"
        } else if (open != null) {
            binding.clockAction.text = getString(R.string.action_out)
            binding.clockTime.text = TimeMath.formatElapsed(TimeMath.segmentDurationMs(open.second))
            binding.clockCaption.text = getString(R.string.tap_out)
            binding.clockFace.setBackgroundResource(R.drawable.bg_overlay_face_out)
            binding.punchBtn.contentDescription = getString(R.string.action_out)
            binding.clockAction.textSize = 36f
            binding.winchBtn.text = "Switch to Winch-Out"
            binding.winchStatus.visibility = View.GONE
        } else {
            binding.clockAction.text = getString(R.string.action_in)
            binding.clockTime.text = TimeMath.formatClock()
            binding.clockCaption.text = getString(R.string.tap_in)
            binding.clockFace.setBackgroundResource(R.drawable.bg_overlay_face_in)
            binding.punchBtn.contentDescription = getString(R.string.action_in)
            binding.clockAction.textSize = 36f
            binding.winchBtn.text = "Winch In"
            binding.winchStatus.visibility = View.GONE
        }
        val wk = ctrl.weekSplit(PunchLockApp.instance.repository.load(), 0)
        binding.fortyMeter.text = "This week regular: ${fmt2(TimeMath.msToHours(wk.regularMs))} / ${TimeMath.HOUR_GOAL.toInt()} h" +
            if (wk.winchOtMs > 0) "\n+ Winch ${fmt2(TimeMath.msToHours(wk.winchOtMs))} h" else ""
    }

    private fun renderToday(store: PunchStore) {
        val todayKey = TimeMath.dateKey()
        binding.todayDate.text = longDate(TimeMath.parseDateKey(todayKey))
        val day = store.days[todayKey]
        val split = PunchLockApp.instance.controller.daySplit(day)
        binding.todayTotal.text = if (split.winchOtMs > 0) {
            "${fmt2(TimeMath.msToHours(split.regularMs))} h\n+ Winch ${fmt2(TimeMath.msToHours(split.winchOtMs))} h"
        } else {
            "${fmt2(TimeMath.msToHours(split.regularMs))} h"
        }
        binding.todayTotal.gravity = Gravity.END
        binding.lockTodayBtn.text = getString(if (day?.locked == true) R.string.unlock_today else R.string.lock_today)
        binding.todaySegments.removeAllViews()
        if (day == null || day.segments.isEmpty()) {
            binding.todaySegments.addView(subText(getString(R.string.no_punches_today)))
        } else {
            var regularNo = 0
            day.segments.forEachIndexed { i, seg ->
                val regularCount = day.segments.count { !it.kind.isWinch }
                val label = if (seg.kind.isWinch) "Winch" else {
                    regularNo += 1
                    if (regularCount == 1) "Punch" else "Punch $regularNo"
                }
                val base = if (seg.outAt == null) (if (seg.kind.isWinch) "Winch-out running now" else "On duty now") else if (day.locked) "Locked" else null
                val badge = winchBadge(seg)
                val status = listOfNotNull(badge, base).joinToString("  ·  ").ifEmpty { null }
                binding.todaySegments.addView(
                    row(
                        "$label: ${TimeMath.formatTime(seg.inAt)} → ${TimeMath.formatTime(seg.outAt)}",
                        "${fmt2(TimeMath.msToHours(TimeMath.segmentDurationMs(seg)))} h",
                        status,
                        bold = seg.kind.isWinch,
                    ),
                )
            }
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
        val wk = ctrl.weekSplit(store, weekOffset)
        val regularHours = TimeMath.msToHours(wk.regularMs)
        val otHours = TimeMath.msToHours(wk.winchOtMs)
        // Big number = regular hours only (personal-vehicle winch-out OT is shown separately below).
        binding.weekTotal.text = "${fmt2(regularHours)} h"
        binding.weekTotal.textSize = 26f
        binding.weekWinchLine.visibility = if (wk.winchOtMs > 0) View.VISIBLE else View.GONE
        binding.weekWinchLine.text = "+ Winch ${fmt2(otHours)} h"
        binding.weekProgress.progress = ((regularHours / TimeMath.HOUR_GOAL) * 100).toInt().coerceIn(0, 100)

        binding.weekDays.removeAllViews()
        dates.forEachIndexed { idx, cal ->
            val key = TimeMath.dateKey(cal)
            val day = store.days[key]
            if (idx > 0) binding.weekDays.addView(divider())
            val block = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            val ds = ctrl.daySplit(day)
            val dayValue = if (ds.winchOtMs > 0 && ds.regularMs == 0L) {
                "Winch ${fmt2(TimeMath.msToHours(ds.winchOtMs))} h"
            } else if (ds.winchOtMs > 0) {
                "${fmt2(TimeMath.msToHours(ds.regularMs))} h + Winch ${fmt2(TimeMath.msToHours(ds.winchOtMs))} h"
            } else {
                "${fmt2(TimeMath.msToHours(ds.regularMs))} h"
            }
            block.addView(
                row(
                    TimeMath.formatDayLabel(cal),
                    dayValue,
                    null,
                    bold = true,
                    size = 16f,
                ),
            )
            if (day != null) {
                val regularCount = day.segments.count { !it.kind.isWinch }
                var regularNo = 0
                day.segments.forEachIndexed { i, seg ->
                    val label = if (seg.kind.isWinch) "Winch" else {
                        regularNo += 1
                        "Punch" + if (regularCount == 1) "" else " $regularNo"
                    }
                    block.addView(
                        row(
                            "    $label   ${TimeMath.formatTime(seg.inAt)} → ${TimeMath.formatTime(seg.outAt)}" +
                                if (seg.outAt == null) (if (seg.kind.isWinch) "  (winch-out running)" else "  (on duty)") else "",
                            "${fmt2(TimeMath.msToHours(TimeMath.segmentDurationMs(seg)))} h",
                            winchBadge(seg)?.let { "    $it" },
                            size = 15f,
                            bold = seg.kind.isWinch,
                        ),
                    )
                }
            }
            binding.weekDays.addView(block)
        }

    }

    // ---------- Add / delete expense ----------

    private fun showAddExpenseDialog(
        existing: Expense? = null,
        receipt: com.quill.punchlock.data.ReceiptParser.Parsed? = null,
        receiptFile: java.io.File? = null,
        readFailed: Boolean = false,
    ) {
        val repo = PunchLockApp.instance.repository
        val decimalEarly = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        val pad = dp(20)
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.white))
            setPadding(pad, dp(4), pad, dp(4))
        }
        val decimal = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL

        // Date: defaults to today, tap to change.
        val chosen = Calendar.getInstance()
        val presetDate = existing?.date ?: receipt?.date
        if (presetDate != null) try { chosen.timeInMillis = TimeMath.parseDateKey(presetDate).timeInMillis } catch (_: Exception) {}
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

        // 1.0.9: a scanned receipt is not a mileage expense; never carry the previous odometer into it.
        val receiptReview = receipt != null && existing == null
        val lastEnd = if (receiptReview) null else ExpenseMath.lastEndOdometer(repo.load().expenses)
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
                amountOut.text = if (receiptReview) "Receipt amount (no mileage)" else "Manual amount (no mileage)"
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

        // 1.0.8: receipt details, company paid.
        val gallonsF = labeledField("Gallons (optional)", decimalEarly)
        val ppgF = labeledField("Price per gallon ($, optional)", decimalEarly)
        gallonsF.second.id = R.id.expenseGallons
        ppgF.second.id = R.id.expensePricePerGallon
        val fuelRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fuelRow.addView(gallonsF.first, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        fuelRow.addView(ppgF.first, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8) })
        val detailsF = labeledField("Receipt details (optional)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        detailsF.second.id = R.id.expenseReceiptDetails
        detailsF.second.minLines = 2
        detailsF.second.gravity = Gravity.TOP or Gravity.START
        val companyF = labeledField("Company paid ($, optional)", decimalEarly, "")
        companyF.second.id = R.id.expenseCompanyPaid

        val reviewNote = TextView(this).apply {
            id = R.id.receiptReviewNote
            setTextColor(color(R.color.text_main))
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(4))
            visibility = View.GONE
        }
        if (receipt != null) {
            reviewNote.visibility = View.VISIBLE
            reviewNote.text = if (readFailed || receipt.rawText.isBlank())
                "Could not read this receipt. Fill in the details below."
            else "Filled in from the receipt. Check every field and fix anything that is wrong before saving."
        }

        // Prefill from an existing expense (edit) or from the receipt.
        var startManual = false
        if (existing != null) {
            desc.second.setText(existing.description)
            if (existing.startOdometer != null || existing.endOdometer != null) {
                existing.startOdometer?.let { start.second.setText(ExpenseMath.fmtOdo(it)) }
                existing.endOdometer?.let { end.second.setText(ExpenseMath.fmtOdo(it)) }
                if (existing.rate > 0) rate.second.setText(String.format(Locale.US, "%.2f", existing.rate))
            } else {
                startManual = true
                manual.second.setText(fmt2(existing.amount))
            }
            existing.gallons?.let { gallonsF.second.setText(String.format(Locale.US, "%.3f", it)) }
            existing.pricePerGallon?.let { ppgF.second.setText(String.format(Locale.US, "%.3f", it)) }
            existing.receiptDetails?.let { detailsF.second.setText(it) }
            existing.companyPaid?.let { companyF.second.setText(fmt2(it)) }
        } else if (receipt != null) {
            receipt.merchant?.let { desc.second.setText(it) }
            // 1.0.9: receipt review always uses the receipt amount, never mileage.
            startManual = true
            if (receipt.total != null) {
                manual.second.setText(fmt2(receipt.total))
                // Uploading a receipt means the company paid for it. Still editable.
                companyF.second.setText(fmt2(receipt.total))
            }
            receipt.gallons?.let { gallonsF.second.setText(String.format(Locale.US, "%.3f", it)) }
            receipt.pricePerGallon?.let { ppgF.second.setText(String.format(Locale.US, "%.3f", it)) }
            receipt.details?.let { detailsF.second.setText(it) }
        }

        if (startManual) manualToggle.performClick() else refreshPreview()
        if (receiptReview) {
            // 1.0.9: hide odometer, rate, mileage preview and the mileage/manual switch for a scanned receipt.
            odoRow.visibility = View.GONE
            rate.first.visibility = View.GONE
            milesOut.visibility = View.GONE
            manualToggle.visibility = View.GONE
            manual.first.visibility = View.VISIBLE
            (manual.first.getChildAt(0) as? TextView)?.text = "Amount from receipt ($)"
            manualMode = true
            refreshPreview()
        }

        listOf<View>(
            reviewNote, dateBtn, desc.first, odoRow, rate.first, manual.first, milesOut, amountOut, errorOut, manualToggle,
            fuelRow, detailsF.first, companyF.first,
        ).forEach { form.addView(it) }
        val scroll = android.widget.ScrollView(this).apply {
            setBackgroundColor(color(R.color.white))
            addView(form)
        }

        val title = TextView(this).apply {
            text = if (existing != null) "Edit expense" else if (receipt != null) "Review expense" else "Add expense"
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
                        fun optNum(t: String?): Pair<Boolean, Double?> {
                            if (t.isNullOrBlank()) return true to null
                            val v = ExpenseMath.parseNumber(t) ?: return false to null
                            return true to v
                        }
                        val (gOk, g) = optNum(gallonsF.second.text?.toString())
                        val (pOk, p) = optNum(ppgF.second.text?.toString())
                        val (cOk, c) = optNum(companyF.second.text?.toString())
                        if (!gOk || !pOk || !cOk) {
                            val msg = if (!cOk) "Company paid must be a dollar amount, or blank." else "Gallons and price per gallon must be numbers, or blank."
                            errorOut.text = msg
                            errorOut.visibility = View.VISIBLE
                            return@setOnClickListener
                        }
                        val ctrl = PunchLockApp.instance.controller
                        val id = existing?.id ?: ("exp-" + repo.newId())
                        var imageName = existing?.receiptImage
                        if (receiptFile != null) {
                            imageName = com.quill.punchlock.data.ReceiptStore.keep(this, receiptFile, id) ?: imageName
                        }
                        val detailsText = detailsF.second.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                        val full = Expense(
                            id = id,
                            date = TimeMath.dateKey(chosen),
                            description = d,
                            miles = res.miles,
                            rate = res.rate,
                            amount = res.amount,
                            note = existing?.note,
                            userAdded = true,
                            startOdometer = res.startOdometer,
                            endOdometer = res.endOdometer,
                            companyPaid = c?.let { ExpenseMath.roundCents(it) },
                            gallons = g,
                            pricePerGallon = p,
                            receiptDetails = detailsText,
                            receiptImage = imageName,
                        )
                        if (existing != null) ctrl.updateExpense(full) else ctrl.addExpenseFull(full)
                        if (receiptFile != null && receiptFile.name.startsWith("capture-")) receiptFile.delete()
                        pendingCapture = null
                        pendingCapturePath = null
                        if (!manualMode && !receiptReview) repo.saveLastRate(res.rate)
                        Toast.makeText(this, "Expense saved: ${money(res.amount)}", Toast.LENGTH_SHORT).show()
                        dialog.dismiss()
                        renderAll()
                    }
                }
            }
        }
        dialog.setOnCancelListener {
            if (receiptFile != null && receiptFile.name.startsWith("capture-")) receiptFile.delete()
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

    /** 1.0.10: badge for winch-out rows; null for regular punches. */
    private fun winchBadge(seg: com.quill.punchlock.data.Segment): String? = when (seg.kind) {
        com.quill.punchlock.data.PunchKind.WINCH_PERSONAL_OT -> null
        com.quill.punchlock.data.PunchKind.WINCH_COMPANY -> "Company vehicle"
        else -> null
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
