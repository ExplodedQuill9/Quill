(() => {
  const STORAGE_KEY = "punch-lock-v1";
  const HOUR_GOAL = 40;
  const HOUR_NEAR = 36;

  /** @typedef {{ id: string, inAt: number, outAt: number|null }} Segment */
  /** @typedef {{ date: string, locked: boolean, shared: boolean, segments: Segment[] }} DayRecord */
  /** @typedef {{ workerName: string, days: Record<string, DayRecord>, lastPurgeNote?: string }} Store */

  const els = {
    liveClock: document.getElementById("liveClock"),
    statusLine: document.getElementById("statusLine"),
    punchBtn: document.getElementById("punchBtn"),
    fortyMeter: document.getElementById("fortyMeter"),
    todayTotal: document.getElementById("todayTotal"),
    todaySegments: document.getElementById("todaySegments"),
    lockTodayBtn: document.getElementById("lockTodayBtn"),
    editLastBtn: document.getElementById("editLastBtn"),
    weekRange: document.getElementById("weekRange"),
    weekTotal: document.getElementById("weekTotal"),
    weekProgress: document.getElementById("weekProgress"),
    weekDays: document.getElementById("weekDays"),
    shareWeekBtn: document.getElementById("shareWeekBtn"),
    copyWeekBtn: document.getElementById("copyWeekBtn"),
    shareHint: document.getElementById("shareHint"),
    prevWeekBtn: document.getElementById("prevWeekBtn"),
    nextWeekBtn: document.getElementById("nextWeekBtn"),
    workerName: document.getElementById("workerName"),
    clearWeekBtn: document.getElementById("clearWeekBtn"),
    editDialog: document.getElementById("editDialog"),
    editForm: document.getElementById("editForm"),
    editDate: document.getElementById("editDate"),
    editIn: document.getElementById("editIn"),
    editOut: document.getElementById("editOut"),
    cancelEditBtn: document.getElementById("cancelEditBtn"),
    snackbar: document.getElementById("snackbar"),
  };

  /** @type {number|undefined} */
  let snackbarTimer;

  /** @type {Store} */
  let store = loadStore();
  /** Week offset from current week: 0 = this week, -1 = last week */
  let weekOffset = 0;
  /** @type {string|null} */
  let editingSegmentId = null;

  function loadStore() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) return defaultStore();
      const parsed = JSON.parse(raw);
      return {
        workerName: typeof parsed.workerName === "string" ? parsed.workerName : "",
        days: parsed.days && typeof parsed.days === "object" ? parsed.days : {},
        lastPurgeNote:
          typeof parsed.lastPurgeNote === "string" ? parsed.lastPurgeNote : undefined,
      };
    } catch {
      return defaultStore();
    }
  }

  function defaultStore() {
    return { workerName: "", days: {} };
  }

  /**
   * Keep current Sun–Sat week always.
   * Keep previous week only through Tuesday.
   * From Wednesday on, previous week is deleted automatically.
   */
  function purgeExpiredWeeks() {
    const now = new Date();
    const thisWeekStart = startOfWeek(now);
    const dow = now.getDay(); // Sun=0 ... Wed=3
    const keepFrom = dow >= 3 ? thisWeekStart : addDays(thisWeekStart, -7);
    let removed = 0;

    for (const key of Object.keys(store.days)) {
      const dayDate = parseDateKey(key);
      if (dayDate < keepFrom) {
        delete store.days[key];
        removed += 1;
      }
    }

    if (removed > 0) {
      const noteKey = dateKey(thisWeekStart);
      const shouldToast = store.lastPurgeNote !== noteKey && dow >= 3;
      store.lastPurgeNote = noteKey;
      saveStore();
      if (shouldToast) {
        toast("Previous week was cleared (auto-delete every Wednesday).");
      }
    }
  }

  function saveStore() {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(store));
  }

  function uid() {
    return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
  }

  function pad(n) {
    return String(n).padStart(2, "0");
  }

  function dateKey(d) {
    return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
  }

  function parseDateKey(key) {
    const [y, m, day] = key.split("-").map(Number);
    return new Date(y, m - 1, day, 0, 0, 0, 0);
  }

  function startOfWeek(date) {
    const d = new Date(date.getFullYear(), date.getMonth(), date.getDate());
    // Sunday = 0
    d.setDate(d.getDate() - d.getDay());
    d.setHours(0, 0, 0, 0);
    return d;
  }

  function addDays(date, n) {
    const d = new Date(date);
    d.setDate(d.getDate() + n);
    return d;
  }

  function weekDates(offset = weekOffset) {
    const start = addDays(startOfWeek(new Date()), offset * 7);
    return Array.from({ length: 7 }, (_, i) => addDays(start, i));
  }

  function ensureDay(key) {
    if (!store.days[key]) {
      store.days[key] = { date: key, locked: false, shared: false, segments: [] };
    }
    return store.days[key];
  }

  function openSegment() {
    for (const day of Object.values(store.days)) {
      for (const seg of day.segments) {
        if (seg.outAt == null) return { day, seg };
      }
    }
    return null;
  }

  function msToHours(ms) {
    return ms / 3600000;
  }

  function formatHours(hours) {
    return `${hours.toFixed(2)} h`;
  }

  function formatClock(date) {
    let h = date.getHours();
    const m = pad(date.getMinutes());
    const s = pad(date.getSeconds());
    const ampm = h >= 12 ? "PM" : "AM";
    h = h % 12 || 12;
    return `${h}:${m}:${s} ${ampm}`;
  }

  function formatTime(ts) {
    if (ts == null) return "—";
    const d = new Date(ts);
    let h = d.getHours();
    const m = pad(d.getMinutes());
    const ampm = h >= 12 ? "PM" : "AM";
    h = h % 12 || 12;
    return `${h}:${m} ${ampm}`;
  }

  function formatDayLabel(date) {
    return date.toLocaleDateString(undefined, {
      weekday: "short",
      month: "short",
      day: "numeric",
    });
  }

  function segmentDurationMs(seg, now = Date.now()) {
    const end = seg.outAt == null ? now : seg.outAt;
    return Math.max(0, end - seg.inAt);
  }

  function dayTotalMs(day, now = Date.now()) {
    return day.segments.reduce((sum, seg) => sum + segmentDurationMs(seg, now), 0);
  }

  function weekTotalMs(dates, now = Date.now()) {
    return dates.reduce((sum, d) => {
      const day = store.days[dateKey(d)];
      return sum + (day ? dayTotalMs(day, now) : 0);
    }, 0);
  }

  function toast(message) {
    els.snackbar.hidden = false;
    els.snackbar.textContent = message;
    // Force reflow so the show transition plays when messages repeat.
    void els.snackbar.offsetWidth;
    els.snackbar.classList.add("is-visible");
    clearTimeout(snackbarTimer);
    snackbarTimer = window.setTimeout(() => {
      els.snackbar.classList.remove("is-visible");
      window.setTimeout(() => {
        if (!els.snackbar.classList.contains("is-visible")) {
          els.snackbar.hidden = true;
        }
      }, 200);
    }, 2200);
  }

  function tickClock() {
    const now = new Date();
    els.liveClock.textContent = formatClock(now);
    const open = openSegment();
    if (open) {
      const hours = msToHours(segmentDurationMs(open.seg, now.getTime()));
      els.statusLine.textContent = `On the clock · ${hours.toFixed(2)} h this punch`;
      els.punchBtn.textContent = "Punch Out";
      els.punchBtn.classList.add("is-out");
    } else {
      els.statusLine.textContent = "Ready to punch in";
      els.punchBtn.textContent = "Punch In";
      els.punchBtn.classList.remove("is-out");
    }
    // Keep live totals fresh while a punch is open.
    renderToday();
    renderWeek();
    updateFortyMeter(now.getTime());
  }

  function punch() {
    const todayKey = dateKey(new Date());
    const day = ensureDay(todayKey);
    if (day.locked) {
      toast("Today is locked. Unlock it first if you need to punch again.");
      return;
    }

    const open = openSegment();
    if (open) {
      if (open.day.locked) {
        toast("That open punch belongs to a locked day.");
        return;
      }
      open.seg.outAt = Date.now();
      saveStore();
      toast(`Punched out at ${formatTime(open.seg.outAt)}.`);
    } else {
      day.segments.push({ id: uid(), inAt: Date.now(), outAt: null });
      day.shared = false;
      saveStore();
      toast(`Punched in at ${formatTime(Date.now())}.`);
    }
    renderAll();
  }

  function renderToday() {
    const todayKey = dateKey(new Date());
    const day = ensureDay(todayKey);
    const total = dayTotalMs(day);
    els.todayTotal.textContent = formatHours(msToHours(total));
    els.todayTotal.classList.toggle("locked", day.locked);

    if (!day.segments.length) {
      els.todaySegments.innerHTML = `<li class="empty">No punches yet today.</li>`;
    } else {
      els.todaySegments.innerHTML = day.segments
        .map((seg, i) => {
          const open = seg.outAt == null;
          return `<li>
            <div class="seg-times">Punch ${i + 1}: ${formatTime(seg.inAt)} → ${formatTime(seg.outAt)}</div>
            <div>${formatHours(msToHours(segmentDurationMs(seg)))}</div>
            <div class="seg-meta">${open ? "Open punch" : "Closed"}${day.locked ? " · Locked" : ""}</div>
          </li>`;
        })
        .join("");
    }

    els.lockTodayBtn.textContent = day.locked ? "Unlock today" : "Lock today";
    els.editLastBtn.disabled = day.locked || day.segments.length === 0;
    els.punchBtn.disabled = day.locked && !openSegment();
  }

  function currentWeekHours(now = Date.now()) {
    return msToHours(weekTotalMs(weekDates(0), now));
  }

  function updateFortyMeter(now = Date.now()) {
    const hours = currentWeekHours(now);
    const remaining = Math.max(0, HOUR_GOAL - hours);
    els.fortyMeter.textContent = `This week: ${hours.toFixed(2)} / ${HOUR_GOAL} h`;
    els.fortyMeter.classList.toggle("is-near", hours >= HOUR_NEAR && hours < HOUR_GOAL);
    els.fortyMeter.classList.toggle("is-hit", hours >= HOUR_GOAL);

    if (weekOffset === 0) {
      if (hours >= HOUR_GOAL) {
        els.shareHint.textContent =
          "You hit ~40. Share this week with your manager when you’re ready.";
      } else if (hours >= HOUR_NEAR) {
        els.shareHint.textContent = `Close to 40 — ${remaining.toFixed(2)} h left. Share whenever it fits your days.`;
      } else {
        els.shareHint.textContent =
          "Share when you hit ~40 hours (or are close on certain days). Opens your phone’s text/share sheet.";
      }
    }

    const pct = Math.max(0, Math.min(100, (hours / HOUR_GOAL) * 100));
    if (weekOffset === 0) {
      els.weekProgress.style.width = `${pct}%`;
    } else {
      const shown = msToHours(weekTotalMs(weekDates(), now));
      els.weekProgress.style.width = `${Math.max(0, Math.min(100, (shown / HOUR_GOAL) * 100))}%`;
    }
  }

  function renderWeek() {
    const dates = weekDates();
    const start = dates[0];
    const end = dates[6];
    const hours = msToHours(weekTotalMs(dates));
    els.weekRange.textContent = `${formatDayLabel(start)} – ${formatDayLabel(end)} · Sun–Sat`;
    els.weekTotal.textContent = `${hours.toFixed(2)} hours`;

    els.weekDays.innerHTML = dates
      .map((d) => {
        const key = dateKey(d);
        const day = store.days[key];
        const dayHours = day ? msToHours(dayTotalMs(day)) : 0;
        const punches = day?.segments.length || 0;
        const flags = [
          day?.locked ? "Locked" : null,
          day?.shared ? "Shared" : null,
          punches ? `${punches} punch${punches === 1 ? "" : "es"}` : "No punches",
        ]
          .filter(Boolean)
          .join(" · ");
        return `<li>
          <div class="day-label">${formatDayLabel(d)}</div>
          <div>${dayHours.toFixed(2)} h</div>
          <div class="day-meta">${flags}</div>
        </li>`;
      })
      .join("");

    const hasHours = hours > 0;
    els.shareWeekBtn.disabled = !hasHours;
    els.copyWeekBtn.disabled = !hasHours;
    els.shareWeekBtn.classList.toggle("is-ready", weekOffset === 0 && hours >= HOUR_NEAR);
    updateFortyMeter();
  }

  function buildWeekSummary() {
    const dates = weekDates();
    const start = dates[0];
    const end = dates[6];
    const name = store.workerName.trim();
    const lines = [];
    lines.push("Punch Lock — weekly hours");
    if (name) lines.push(`Worker: ${name}`);
    lines.push(`Week: ${formatDayLabel(start)} – ${formatDayLabel(end)} (Sun–Sat)`);
    lines.push("");

    for (const d of dates) {
      const key = dateKey(d);
      const day = store.days[key];
      if (!day || !day.segments.length) {
        lines.push(`${formatDayLabel(d)}: 0.00 h`);
        continue;
      }
      const hours = msToHours(dayTotalMs(day)).toFixed(2);
      lines.push(`${formatDayLabel(d)}: ${hours} h`);
      day.segments.forEach((seg, i) => {
        const segHours = msToHours(segmentDurationMs(seg)).toFixed(2);
        lines.push(
          `  ${i + 1}) ${formatTime(seg.inAt)} – ${formatTime(seg.outAt)} (${segHours} h)`
        );
      });
    }

    lines.push("");
    lines.push(`Total: ${msToHours(weekTotalMs(dates)).toFixed(2)} hours`);
    lines.push("Source: personal Punch Lock log (not company clock)");
    return lines.join("\n");
  }

  async function shareWeek() {
    const open = openSegment();
    const dates = weekDates();
    const weekContainsOpen = open && dates.some((d) => dateKey(d) === open.day.date);
    if (weekContainsOpen) {
      toast("Punch out first so the week total is complete before sharing.");
      return;
    }

    const text = buildWeekSummary();
    const title = "Punch Lock weekly hours";

    try {
      if (navigator.share) {
        await navigator.share({ title, text });
      } else if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(text);
        toast("Share isn’t available here, so the week text was copied. Paste it into a text to your manager.");
      } else {
        prompt("Copy this week summary:", text);
      }
    } catch (err) {
      if (err && err.name === "AbortError") return;
      try {
        await navigator.clipboard.writeText(text);
        toast("Share canceled or failed. Week text was copied instead.");
      } catch {
        toast("Could not share. Use Copy text, then paste into a message.");
        return;
      }
    }

    for (const d of dates) {
      const day = store.days[dateKey(d)];
      if (day && day.segments.length) day.shared = true;
    }
    saveStore();
    renderWeek();
    toast("Shared. This week stays until next Wednesday, then it auto-clears.");
  }

  async function copyWeek() {
    const text = buildWeekSummary();
    try {
      await navigator.clipboard.writeText(text);
      toast("Week text copied. Paste it into a text or chat with your manager.");
    } catch {
      prompt("Copy this week summary:", text);
    }
  }

  function clearCurrentWeek(confirmFirst = false) {
    if (confirmFirst) {
      const ok = confirm(
        "Clear this Sunday–Saturday week from your phone? This cannot be undone."
      );
      if (!ok) return;
    }
    for (const d of weekDates()) {
      delete store.days[dateKey(d)];
    }
    saveStore();
    renderAll();
    toast("That week is cleared from this phone.");
  }

  function toggleLockToday() {
    const day = ensureDay(dateKey(new Date()));
    if (!day.locked && openSegment()?.day.date === day.date) {
      toast("Punch out before locking today.");
      return;
    }
    day.locked = !day.locked;
    saveStore();
    renderAll();
    toast(day.locked ? "Today is locked." : "Today is unlocked.");
  }

  function openEditLast() {
    const day = ensureDay(dateKey(new Date()));
    if (day.locked || !day.segments.length) return;
    const seg = day.segments[day.segments.length - 1];
    editingSegmentId = seg.id;
    const inDate = new Date(seg.inAt);
    els.editDate.value = dateKey(inDate);
    els.editIn.value = `${pad(inDate.getHours())}:${pad(inDate.getMinutes())}`;
    if (seg.outAt != null) {
      const outDate = new Date(seg.outAt);
      els.editOut.value = `${pad(outDate.getHours())}:${pad(outDate.getMinutes())}`;
    } else {
      els.editOut.value = "";
    }
    els.editDialog.showModal();
  }

  function combineDateAndTime(dateStr, timeStr) {
    const [y, m, d] = dateStr.split("-").map(Number);
    const [hh, mm] = timeStr.split(":").map(Number);
    return new Date(y, m - 1, d, hh, mm, 0, 0).getTime();
  }

  function saveEdit(event) {
    event.preventDefault();
    if (!editingSegmentId) return;

    const todayKey = dateKey(new Date());
    const day = ensureDay(todayKey);
    if (day.locked) {
      els.editDialog.close();
      return;
    }

    const seg = day.segments.find((s) => s.id === editingSegmentId);
    if (!seg) {
      els.editDialog.close();
      return;
    }

    const inAt = combineDateAndTime(els.editDate.value, els.editIn.value);
    const outRaw = els.editOut.value;
    const outAt = outRaw ? combineDateAndTime(els.editDate.value, outRaw) : null;

    if (outAt != null && outAt < inAt) {
      toast("Out time can’t be before in time.");
      return;
    }

    // If the date changed, move the segment.
    const newKey = els.editDate.value;
    if (newKey !== todayKey) {
      day.segments = day.segments.filter((s) => s.id !== seg.id);
      if (!day.segments.length) delete store.days[todayKey];
      const target = ensureDay(newKey);
      if (target.locked) {
        toast("That day is locked.");
        return;
      }
      target.segments.push({ id: seg.id, inAt, outAt });
      target.shared = false;
    } else {
      seg.inAt = inAt;
      seg.outAt = outAt;
      day.shared = false;
    }

    saveStore();
    editingSegmentId = null;
    els.editDialog.close();
    renderAll();
    toast("Punch time updated.");
  }

  function renderAll() {
    els.workerName.value = store.workerName;
    renderToday();
    renderWeek();
    updateFortyMeter();
    tickClock();
  }

  els.punchBtn.addEventListener("click", punch);
  els.lockTodayBtn.addEventListener("click", toggleLockToday);
  els.editLastBtn.addEventListener("click", openEditLast);
  els.shareWeekBtn.addEventListener("click", () => {
    shareWeek().catch(() => toast("Could not share that week."));
  });
  els.copyWeekBtn.addEventListener("click", () => {
    copyWeek().catch(() => toast("Could not copy."));
  });
  els.prevWeekBtn.addEventListener("click", () => {
    weekOffset -= 1;
    renderWeek();
  });
  els.nextWeekBtn.addEventListener("click", () => {
    weekOffset += 1;
    renderWeek();
  });
  els.workerName.addEventListener("change", () => {
    store.workerName = els.workerName.value.trim();
    saveStore();
  });
  els.clearWeekBtn.addEventListener("click", () => clearCurrentWeek(true));
  els.cancelEditBtn.addEventListener("click", () => {
    editingSegmentId = null;
    els.editDialog.close();
  });
  els.editForm.addEventListener("submit", saveEdit);

  if ("serviceWorker" in navigator) {
    navigator.serviceWorker.register("./sw.js").catch(() => {
      // Offline install is best-effort.
    });
  }

  purgeExpiredWeeks();
  renderAll();
  setInterval(tickClock, 1000);
})();
