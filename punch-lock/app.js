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
    clockAction: document.getElementById("clockAction"),
    punchBtn: document.getElementById("punchBtn"),
    fortyMeter: document.getElementById("fortyMeter"),
    todayTotal: document.getElementById("todayTotal"),
    todaySegments: document.getElementById("todaySegments"),
    lockTodayBtn: document.getElementById("lockTodayBtn"),
    shareTodayBtn: document.getElementById("shareTodayBtn"),
    copyTodayBtn: document.getElementById("copyTodayBtn"),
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
    snackbar: document.getElementById("snackbar"),
  };

  /** @type {number|undefined} */
  let snackbarTimer;

  /** @type {Store} */
  let store = loadStore();
  /** Week offset from current week: 0 = this week, -1 = last week */
  let weekOffset = 0;
  /** Prevent double-tap from flipping IN→OUT in one press */
  let lastPunchAt = 0;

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

  function formatElapsed(ms) {
    const totalSec = Math.max(0, Math.floor(ms / 1000));
    const h = Math.floor(totalSec / 3600);
    const m = Math.floor((totalSec % 3600) / 60);
    const s = totalSec % 60;
    return `${h}:${pad(m)}:${pad(s)}`;
  }

  function formatWallClock(date) {
    let h = date.getHours();
    const m = pad(date.getMinutes());
    const s = pad(date.getSeconds());
    const ampm = h >= 12 ? "PM" : "AM";
    h = h % 12 || 12;
    return `${h}:${m}:${s}`;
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

  function syncClockButton(now = new Date()) {
    const open = openSegment();
    if (open) {
      // Only OUT is available until they tap again.
      els.liveClock.textContent = formatElapsed(segmentDurationMs(open.seg, now.getTime()));
      els.clockAction.textContent = "OUT";
      els.statusLine.textContent = "Tap OUT to stop";
      els.punchBtn.classList.add("is-out");
      els.punchBtn.setAttribute("aria-label", "Out");
    } else {
      // Only IN is available until they tap again.
      els.liveClock.textContent = formatWallClock(now);
      els.clockAction.textContent = "IN";
      els.statusLine.textContent = "Tap IN to start";
      els.punchBtn.classList.remove("is-out");
      els.punchBtn.setAttribute("aria-label", "In");
    }
  }

  function tickClock() {
    const now = new Date();
    syncClockButton(now);
    if (openSegment()) {
      updateFortyMeter(now.getTime());
      // Keep today's open punch hours live without rebuilding the whole page.
      const day = ensureDay(dateKey(now));
      els.todayTotal.textContent = formatHours(msToHours(dayTotalMs(day, now.getTime())));
      if (weekOffset === 0) {
        els.weekTotal.textContent = `${currentWeekHours(now.getTime()).toFixed(2)} hours`;
      }
    }
  }

  function punch() {
    const now = Date.now();
    if (now - lastPunchAt < 700) return;
    lastPunchAt = now;

    const todayKey = dateKey(new Date());
    const day = ensureDay(todayKey);
    if (day.locked) {
      toast("Today is locked. Unlock it first if you need to punch again.");
      return;
    }

    const open = openSegment();
    if (open) {
      // Currently IN → this tap is OUT only.
      if (open.day.locked) {
        toast("That open punch belongs to a locked day.");
        return;
      }
      open.seg.outAt = now;
      saveStore();
      toast(`OUT at ${formatTime(open.seg.outAt)}. Next tap is IN.`);
    } else {
      // Currently OUT → this tap is IN only.
      const punchNumber = day.segments.length + 1;
      day.segments.push({ id: uid(), inAt: now, outAt: null });
      day.shared = false;
      saveStore();
      toast(
        punchNumber === 1
          ? `IN at ${formatTime(now)}. Next tap is OUT.`
          : `IN #${punchNumber} at ${formatTime(now)}. Next tap is OUT.`
      );
    }
    renderAll();
  }

  function formatGap(ms) {
    const hours = msToHours(ms);
    if (hours >= 1) return `${hours.toFixed(2)} h off duty`;
    const mins = Math.max(1, Math.round(ms / 60000));
    return `${mins} min off duty`;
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
      const items = [];
      day.segments.forEach((seg, i) => {
        if (i > 0) {
          const prev = day.segments[i - 1];
          if (prev.outAt != null) {
            const gap = seg.inAt - prev.outAt;
            if (gap > 0) {
              items.push(`<li class="gap-row">
                <div class="seg-times">Between punches</div>
                <div>${formatGap(gap)}</div>
                <div class="seg-meta">Off duty · not counted</div>
              </li>`);
            }
          }
        }
        const open = seg.outAt == null;
        const label =
          day.segments.length === 1
            ? "Punch"
            : i === 0
              ? `Punch ${i + 1}`
              : `Punch ${i + 1} · call-in / split`;
        items.push(`<li>
          <div class="seg-times">${label}: ${formatTime(seg.inAt)} → ${formatTime(seg.outAt)}</div>
          <div>${formatHours(msToHours(segmentDurationMs(seg)))}</div>
          <div class="seg-meta">${open ? "On duty now" : "On-duty time"}${day.locked ? " · Locked" : ""}</div>
        </li>`);
      });
      els.todaySegments.innerHTML = items.join("");
    }

    els.lockTodayBtn.textContent = day.locked ? "Unlock today" : "Lock today";
    els.punchBtn.disabled = day.locked && !openSegment();
    const hasTodayHours = day.segments.length > 0;
    els.shareTodayBtn.disabled = !hasTodayHours;
    els.copyTodayBtn.disabled = !hasTodayHours;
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
          "You hit ~40. Share today or the full week — whichever your manager wants.";
      } else if (hours >= HOUR_NEAR) {
        els.shareHint.textContent = `Close to 40 — ${remaining.toFixed(2)} h left. Share a day or the week whenever it fits.`;
      } else {
        els.shareHint.textContent =
          "Share today or the full week — whichever your manager wants.";
      }
    }

    if (weekOffset === 0) {
      els.weekProgress.style.width = `${Math.max(0, Math.min(100, (hours / HOUR_GOAL) * 100))}%`;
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

  function appendDayLines(lines, day, labelDate) {
    if (!day || !day.segments.length) {
      lines.push(`${formatDayLabel(labelDate)}: 0.00 h`);
      return;
    }
    const hours = msToHours(dayTotalMs(day)).toFixed(2);
    lines.push(`${formatDayLabel(labelDate)}: ${hours} h`);
    day.segments.forEach((seg, i) => {
      const segHours = msToHours(segmentDurationMs(seg)).toFixed(2);
      const tag = i === 0 ? "" : " [split/call-in]";
      lines.push(
        `  ${i + 1}) ${formatTime(seg.inAt)} – ${formatTime(seg.outAt)} (${segHours} h)${tag}`
      );
    });
  }

  function buildDaySummary(key = dateKey(new Date())) {
    const day = ensureDay(key);
    const name = store.workerName.trim();
    const lines = [];
    lines.push("Punch Lock — daily hours");
    if (name) lines.push(`Worker: ${name}`);
    lines.push(`Day: ${formatDayLabel(parseDateKey(key))}`);
    lines.push("");
    appendDayLines(lines, day, parseDateKey(key));
    lines.push("");
    lines.push(`Total: ${msToHours(dayTotalMs(day)).toFixed(2)} hours`);
    lines.push(`Week so far: ${currentWeekHours().toFixed(2)} / ${HOUR_GOAL} h (Sun–Sat)`);
    lines.push("Source: Punch Lock on-duty log (includes van wait time)");
    return lines.join("\n");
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
      appendDayLines(lines, store.days[dateKey(d)], d);
    }

    lines.push("");
    lines.push(`Total: ${msToHours(weekTotalMs(dates)).toFixed(2)} hours`);
    lines.push("Source: Punch Lock on-duty log (includes van wait time)");
    return lines.join("\n");
  }

  async function shareText(title, text, successMessage) {
    try {
      if (navigator.share) {
        await navigator.share({ title, text });
        toast(successMessage);
        return true;
      }
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(text);
        toast("Share isn’t available here, so the text was copied. Paste it into a message.");
        return true;
      }
      prompt("Copy this summary:", text);
      return true;
    } catch (err) {
      if (err && err.name === "AbortError") return false;
      try {
        await navigator.clipboard.writeText(text);
        toast("Share canceled or failed. Text was copied instead.");
        return true;
      } catch {
        toast("Could not share. Use Copy, then paste into a message.");
        return false;
      }
    }
  }

  async function shareToday() {
    const todayKey = dateKey(new Date());
    const day = ensureDay(todayKey);
    if (!day.segments.length) {
      toast("No punches today to share.");
      return;
    }
    const open = openSegment();
    if (open && open.day.date === todayKey) {
      toast("Punch out first so today’s total is complete.");
      return;
    }

    const ok = await shareText(
      "Punch Lock daily hours",
      buildDaySummary(todayKey),
      "Shared today’s hours."
    );
    if (!ok) return;
    day.shared = true;
    saveStore();
    renderAll();
  }

  async function copyToday() {
    const todayKey = dateKey(new Date());
    const day = ensureDay(todayKey);
    if (!day.segments.length) {
      toast("No punches today to copy.");
      return;
    }
    const text = buildDaySummary(todayKey);
    try {
      await navigator.clipboard.writeText(text);
      toast("Today’s hours copied. Paste into a text to your manager.");
    } catch {
      prompt("Copy today’s summary:", text);
    }
  }

  async function shareWeek() {
    const open = openSegment();
    const dates = weekDates();
    const weekContainsOpen = open && dates.some((d) => dateKey(d) === open.day.date);
    if (weekContainsOpen) {
      toast("Punch out first so the week total is complete before sharing.");
      return;
    }

    const ok = await shareText(
      "Punch Lock weekly hours",
      buildWeekSummary(),
      "Shared the full week. It stays until next Wednesday, then auto-clears."
    );
    if (!ok) return;

    for (const d of dates) {
      const day = store.days[dateKey(d)];
      if (day && day.segments.length) day.shared = true;
    }
    saveStore();
    renderWeek();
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

  function renderAll() {
    els.workerName.value = store.workerName;
    renderToday();
    renderWeek();
    updateFortyMeter();
    syncClockButton();
  }

  els.punchBtn.addEventListener("click", punch);
  els.lockTodayBtn.addEventListener("click", toggleLockToday);
  els.shareTodayBtn.addEventListener("click", () => {
    shareToday().catch(() => toast("Could not share today."));
  });
  els.copyTodayBtn.addEventListener("click", () => {
    copyToday().catch(() => toast("Could not copy today."));
  });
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

  if ("serviceWorker" in navigator) {
    navigator.serviceWorker.register("./sw.js").catch(() => {});
  }

  purgeExpiredWeeks();
  renderAll();
  setInterval(tickClock, 1000);
})();
