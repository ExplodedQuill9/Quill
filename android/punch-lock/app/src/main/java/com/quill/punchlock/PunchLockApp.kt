package com.quill.punchlock

import android.app.Application
import com.quill.punchlock.data.PunchController
import com.quill.punchlock.data.PunchFix101
import com.quill.punchlock.data.PunchFix104
import com.quill.punchlock.data.PunchFix106
import com.quill.punchlock.data.PunchFix106b
import com.quill.punchlock.data.PunchFix107
import com.quill.punchlock.data.PunchFix109
import com.quill.punchlock.data.PunchFix110
import com.quill.punchlock.data.PunchFix111
import com.quill.punchlock.data.PunchRepository

class PunchLockApp : Application() {
    lateinit var repository: PunchRepository
        private set
    lateinit var controller: PunchController
        private set
    lateinit var fix: PunchFix101
        private set
    lateinit var fix104: PunchFix104
        private set
    lateinit var fix106: PunchFix106
        private set
    lateinit var fix106b: PunchFix106b
        private set
    lateinit var fix107: PunchFix107
        private set
    lateinit var fix109: PunchFix109
        private set
    lateinit var fix110: PunchFix110
        private set
    lateinit var fix111: PunchFix111
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        com.quill.punchlock.diag.CrashLogger.install(this)
        repository = PunchRepository(this)
        repository.ensureMirror()
        fix = PunchFix101(this, repository)
        fix104 = PunchFix104(this, repository)
        fix106 = PunchFix106(this, repository)
        fix106b = PunchFix106b(this, repository)
        fix107 = PunchFix107(this, repository)
        fix109 = PunchFix109(this, repository)
        fix110 = PunchFix110(this, repository)
        fix111 = PunchFix111(this, repository)
        controller = PunchController(
            load = { repository.load() },
            save = { repository.save(it) },
            newId = { repository.newId() },
        )
        // 1.0.4: the legacy first-punch-is-a-test undo is retired first so it can never
        // restore an old snapshot over the closed Dec 16 shift or undo a later real punch.
        fix104.retireLegacyTestPunch()
        fix.runStartup()
        fix104.runStartup()
        // 1.0.6: shorten the seeded Dec 16 expense description (once; touches nothing else).
        fix106.runStartup()
        // 1.0.6: Dec 17 punch-in 1:53 PM -> 1:45 PM ET, once; shift stays open.
        fix106b.runStartup()
        // 1.0.7: backfill Sun Dec 13 and Mon Dec 14 shifts (once; only days with no punches).
        fix107.runStartup()
        // 1.0.9: scanned fuel receipt saved as a mileage amount -> receipt total, company paid = total (once).
        fix109.runStartup()
        // 1.0.10: separate the Dec 16 and Dec 17 personal-vehicle winch-outs as guaranteed OT (once).
        fix110.runStartup()
        // 1.0.11: Sat Dec 19 regular punch clock-out 11:45 PM -> 11:00 PM ET (once).
        fix111.runStartup()
        repository.ensureMirror()
    }

    companion object {
        lateinit var instance: PunchLockApp
            private set
    }
}
