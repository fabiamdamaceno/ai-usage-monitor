const Applet = imports.ui.applet;
const PopupMenu = imports.ui.popupMenu;
const Settings = imports.ui.settings;
const Main = imports.ui.main;
const St = imports.gi.St;
const Gio = imports.gi.Gio;
const GLib = imports.gi.GLib;
const Clutter = imports.gi.Clutter;
const Mainloop = imports.mainloop;
const Util = imports.misc.util;
const ByteArray = imports.byteArray;
const Cairo = imports.cairo;

// High-contrast palette: keep in sync with design-tokens/tokens.json
const COLORS = {
  ok: [0.259, 0.890, 0.588],          // #42E396
  warn: [1.0, 0.761, 0.278],          // #FFC247
  critical: [1.0, 0.420, 0.420],      // #FF6B6B
  exhausted: [1.0, 0.420, 0.420],     // #FF6B6B
  stale: [0.604, 0.643, 0.698],       // #9AA4B2
  focus: [0.388, 0.702, 1.0],         // #63B3FF
  trackBg: [0.024, 0.035, 0.055],     // #06090E
  trackBorder: [0.345, 0.404, 0.494], // #58677E
  unlitTick: [0.200, 0.255, 0.333],   // #334155
  notch: [0.392, 0.455, 0.545],       // #64748B
  white: [1.0, 1.0, 1.0]
};

function fmtCountdown(secs) {
  if (secs === null || secs === undefined || secs <= 0) return "0m";
  const d = Math.floor(secs / 86400);
  const h = Math.floor((secs % 86400) / 3600);
  const m = Math.floor((secs % 3600) / 60);
  if (d > 0) return `${d}d ${h}h`;
  if (h > 0) return `${h}h${String(m).padStart(2, "0")}m`;
  return `${Math.max(1, m)}m`;
}

function fmtAge(secs) {
  if (secs < 60) return `há ${Math.max(0, Math.floor(secs))}s`;
  const m = Math.floor(secs / 60);
  if (m < 60) return `há ${m}m`;
  const h = Math.floor(m / 60);
  return `há ${h}h${m % 60}m`;
}

function fmtResetClock(epoch) {
  if (!epoch) return "—";
  const dt = GLib.DateTime.new_from_unix_local(epoch);
  if (!dt) return "—";
  return dt.format("%H:%M");
}

function statusKey(status, stale) {
  if (stale) return "stale";
  if (status === "critical" || status === "exhausted") return "crit";
  if (status === "warn") return "warn";
  return "ok";
}

// Words for what would otherwise be told only by color
const STATUS_WORDS = { warn: "atenção", critical: "crítico", exhausted: "esgotado" };
const STATE_WORDS = {
  stale: "Desatualizado",
  offline: "Sem leitura",
  auth_expired: "Falta login",
  unconfigured: "Sem dados"
};
const LEGEND = "traço branco = tempo que falta";

function statusWord(status, stale) {
  return stale ? null : STATUS_WORDS[status] || null;
}

function fmtRenewal(win, stale) {
  if (!win.resetPassed) return `Renova em ${fmtCountdown(win.liveSecsLeft)}`;
  return stale ? "Já renovou" : "Renovando…";
}

// The most serious state among the quotas, so the icon never looks fine while one is running out
function worstStatus(windows) {
  return ["exhausted", "critical", "warn"].find((s) => windows.some((w) => w.paceStatus === s)) || "ok";
}

function iconColor(p) {
  return p.stale ? COLORS.stale : COLORS[worstStatus(p.windows)];
}

function providerShortName(id, displayName) {
  const k = String(id || "").toLowerCase();
  if (k.includes("codex") || k.includes("openai")) return "Codex";
  if (k.includes("gemini") || k.includes("antigravity")) return "Gemini";
  if (k.includes("claude") || k.includes("anthropic")) return "Claude";
  return displayName || id;
}

function providerIconKind(id) {
  const k = String(id || "").toLowerCase();
  if (k.includes("codex") || k.includes("openai")) return "codex";
  if (k.includes("gemini") || k.includes("antigravity")) return "gemini";
  if (k.includes("claude") || k.includes("anthropic")) return "claude";
  return "unknown";
}

function roundRect(cr, x, y, w, h, r) {
  const rad = Math.min(r, w / 2, h / 2);
  cr.newSubPath();
  cr.arc(x + w - rad, y + rad, rad, -Math.PI / 2, 0);
  cr.arc(x + w - rad, y + h - rad, rad, 0, Math.PI / 2);
  cr.arc(x + rad, y + h - rad, rad, Math.PI / 2, Math.PI);
  cr.arc(x + rad, y + rad, rad, Math.PI, (3 * Math.PI) / 2);
  cr.closePath();
}

// Crisp geometric vector icons synced 1:1 with Figma (20x20 coordinate system)
function drawProviderIconCairo(cr, kind, w, h, rgb) {
  const s = Math.min(w, h) / 20.0;
  cr.save();
  cr.translate((w - 20 * s) / 2, (h - 20 * s) / 2);
  cr.scale(s, s);
  cr.setSourceRGB(rgb[0], rgb[1], rgb[2]);

  if (kind === "codex") {
    // Hexagon + terminal prompt ">_"
    cr.setLineWidth(1.8);
    cr.setLineJoin(Cairo.LineJoin.ROUND);
    cr.setLineCap(Cairo.LineCap.ROUND);
    cr.moveTo(10, 2);
    cr.lineTo(17, 6);
    cr.lineTo(17, 14);
    cr.lineTo(10, 18);
    cr.lineTo(3, 14);
    cr.lineTo(3, 6);
    cr.closePath();
    cr.stroke();

    cr.moveTo(7.2, 7.8);
    cr.lineTo(9.8, 10);
    cr.lineTo(7.2, 12.2);
    cr.stroke();

    cr.moveTo(10.8, 12.2);
    cr.lineTo(13.4, 12.2);
    cr.stroke();
  } else if (kind === "gemini") {
    // 4-point concave sparkle star
    cr.moveTo(10, 1.8);
    cr.curveTo(10.5, 6.4, 13.6, 9.5, 18.2, 10);
    cr.curveTo(13.6, 10.5, 10.5, 13.6, 10, 18.2);
    cr.curveTo(9.5, 13.6, 6.4, 10.5, 1.8, 10);
    cr.curveTo(6.4, 9.5, 9.5, 6.4, 10, 1.8);
    cr.closePath();
    cr.fill();
  } else if (kind === "unknown") {
    // Neutral ring for a provider this version does not know yet
    cr.setLineWidth(1.8);
    cr.arc(10, 10, 7, 0, Math.PI * 2);
    cr.stroke();
    cr.arc(10, 10, 1.8, 0, Math.PI * 2);
    cr.fill();
  } else {
    // Refined Claude 12-ray sunburst (6 long + 6 short alternating + core)
    cr.setLineCap(Cairo.LineCap.ROUND);
    const rays = [
      [12.12, 9.55, 17.83, 8.33, 1.6],
      [12.53, 10.83, 16.03, 11.96, 1.2],
      [11.45, 11.61, 15.35, 15.94, 1.6],
      [10.56, 12.61, 11.32, 16.19, 1.2],
      [9.33, 12.06, 7.53, 17.61, 1.6],
      [8.02, 11.78, 5.29, 14.24, 1.2],
      [7.88, 10.45, 2.17, 11.67, 1.6],
      [7.47, 9.17, 3.97, 8.04, 1.2],
      [8.55, 8.39, 4.65, 4.06, 1.6],
      [9.44, 7.39, 8.68, 3.81, 1.2],
      [10.67, 7.94, 12.48, 2.39, 1.6],
      [11.98, 8.22, 14.71, 5.76, 1.2]
    ];
    for (const [x1, y1, x2, y2, lw] of rays) {
      cr.setLineWidth(lw);
      cr.moveTo(x1, y1);
      cr.lineTo(x2, y2);
      cr.stroke();
    }
    cr.arc(10, 10, 1.85, 0, Math.PI * 2);
    cr.fill();
  }
  cr.restore();
}

function makeIconActor(kind, size, rgb) {
  const area = new St.DrawingArea({ width: size, height: size, y_align: Clutter.ActorAlign.CENTER });
  area.connect("repaint", (a) => {
    const cr = a.get_context();
    const [w, h] = a.get_surface_size();
    drawProviderIconCairo(cr, kind, w, h, rgb);
    cr.$dispose();
  });
  return area;
}

class AiUsageMonitorApplet extends Applet.Applet {
  constructor(metadata, orientation, panelHeight, instanceId) {
    super(orientation, panelHeight, instanceId);
    this.metadata = metadata;
    this.setAllowedLayout(Applet.AllowedLayout.BOTH);

    this.settings = new Settings.AppletSettings(this, metadata.uuid, instanceId);
    this.settings.bind("density", "density", () => this._renderAll());
    this.settings.bind("panel-providers", "panelProviders", () => this._renderAll());
    this.settings.bind("show-credits", "showCredits", () => this._renderAll());
    this.settings.bind("notify-critical", "notifyCritical", null);
    this.settings.bind("api-url", "apiUrl", null);

    this.activeTab = "agora";
    this.trendProviderKind = "codex";
    this.trendWindowId = "5h";
    this.payload = null;
    this.lastAlertKeys = {};
    this.prevWindows = {};

    // Dynamic Multi-Provider Panel Pill
    this.panelBox = new St.BoxLayout({ style_class: "aiu-panel-box", y_align: Clutter.ActorAlign.CENTER });
    this.actor.add_child(this.panelBox);

    // Popover
    this.menuManager = new PopupMenu.PopupMenuManager(this);
    this.menu = new Applet.AppletPopupMenu(this, orientation);
    this.menuManager.addMenu(this.menu);

    this._buildPopoverShell();
    this._setupContextMenu();
    this._setupFileMonitor();

    this._tickId = Mainloop.timeout_add_seconds(30, () => {
      this._renderAll();
      return true;
    });

    this._loadStateAsync();
  }

  _getStateFilePath() {
    const xdg = GLib.getenv("XDG_RUNTIME_DIR");
    if (xdg) return `${xdg}/ai-usage-monitor/state.json`;
    return `${GLib.get_home_dir()}/.cache/ai-usage-monitor/state.json`;
  }

  _setupFileMonitor() {
    this._stateFile = Gio.File.new_for_path(this._getStateFilePath());
    const parent = this._stateFile.get_parent();
    if (parent && !parent.query_exists(null)) {
      try { parent.make_directory_with_parents(null); } catch (_e) {}
    }
    try {
      this._monitor = this._stateFile.monitor_file(Gio.FileMonitorFlags.NONE, null);
      this._monitorSig = this._monitor.connect("changed", (_mon, _f, _o, evType) => {
        if (
          evType === Gio.FileMonitorEvent.CHANGED ||
          evType === Gio.FileMonitorEvent.CREATED ||
          evType === Gio.FileMonitorEvent.CHANGES_DONE_HINT ||
          evType === Gio.FileMonitorEvent.MOVED_IN
        ) {
          this._loadStateAsync();
        }
      });
    } catch (e) {
      global.logError(`[ai-usage-monitor] FileMonitor error: ${e}`);
    }
  }

  _loadStateAsync() {
    if (!this._stateFile || !this._stateFile.query_exists(null)) {
      this.payload = null;
      this._renderAll();
      return;
    }
    this._stateFile.load_contents_async(null, (file, res) => {
      try {
        const [ok, bytes] = file.load_contents_finish(res);
        if (!ok) return;
        const text = ByteArray.toString(bytes);
        this.payload = JSON.parse(text);
        this._checkDesktopAlert();
        this._renderAll();
      } catch (e) {
        global.logWarning(`[ai-usage-monitor] Failed reading state.json: ${e}`);
      }
    });
  }

  _setupContextMenu() {
    const syncItem = new PopupMenu.PopupMenuItem("Atualizar agora (Sync)");
    syncItem.connect("activate", () => this._triggerDaemonRefresh());
    this._applet_context_menu.addMenuItem(syncItem);

    const pinItem = new PopupMenu.PopupMenuItem("Abrir em janela separada");
    pinItem.connect("activate", () => this._openDetachedWindow());
    this._applet_context_menu.addMenuItem(pinItem);
  }

  _triggerDaemonRefresh() {
    // The token goes through stdin: command lines are visible to every user of this PC
    const script = 'printf \'header = "Authorization: Bearer %s"\' "$(tr -d "[:space:]" < "$1")" | curl -fsS -m 25 -X POST -K - "$2"';
    const tokenPath = `${GLib.get_home_dir()}/.config/ai-usage-monitor/api.token`;
    const url = `${this.apiUrl || "http://127.0.0.1:8787"}/v1/refresh`;
    this._setSyncing(true);
    try {
      const proc = Gio.Subprocess.new(
        ["bash", "-c", script, "ai-usage-sync", tokenPath, url],
        Gio.SubprocessFlags.STDOUT_SILENCE | Gio.SubprocessFlags.STDERR_SILENCE
      );
      proc.wait_check_async(null, (p, res) => {
        let ok = false;
        try { ok = p.wait_check_finish(res); } catch (_e) {}
        this._setSyncing(false);
        if (!ok) this.footLeft.text = "⊘ Sync falhou · o serviço está rodando?";
      });
    } catch (e) {
      this._setSyncing(false);
      global.logError(`[ai-usage-monitor] sync failed: ${e}`);
    }
  }

  _setSyncing(active) {
    this.syncBtn.label = active ? "Lendo…" : "Sync";
    this.syncBtn.reactive = !active;
  }

  _openDetachedWindow() {
    this.menu.close(true);
    const installed = `${GLib.get_home_dir()}/.local/bin/ai-usage-window`;
    if (GLib.file_test(installed, GLib.FileTest.EXISTS)) {
      Util.spawn_async([installed]);
    } else {
      Main.notify("AI Usage Monitor", "Janela não instalada. Rode scripts/install.sh no projeto.");
    }
  }

  _buildPopoverShell() {
    const section = new PopupMenu.PopupMenuSection();
    this.popRoot = new St.BoxLayout({ vertical: true, style_class: "aiu-popover" });

    // Minimal Header
    const hdr = new St.BoxLayout({ vertical: false });
    this.hdrTitle = new St.Label({ text: "AI Usage Monitor", style_class: "aiu-header-title", x_expand: true, y_align: Clutter.ActorAlign.CENTER });
    const hRight = new St.BoxLayout({ vertical: false, style: "spacing: 6px;", y_align: Clutter.ActorAlign.CENTER });
    this.syncBtn = new St.Button({ label: "Sync", style_class: "aiu-btn", reactive: true, can_focus: true });
    this.syncBtn.connect("clicked", () => this._triggerDaemonRefresh());
    const pinBtn = new St.Button({ label: "Fixar ↗", style_class: "aiu-btn-accent", reactive: true, can_focus: true });
    pinBtn.connect("clicked", () => this._openDetachedWindow());
    hRight.add_child(this.syncBtn);
    hRight.add_child(pinBtn);

    hdr.add_child(this.hdrTitle);
    hdr.add_child(hRight);
    this.popRoot.add_child(hdr);

    // 4 Interactive Tabs
    const tabsBox = new St.BoxLayout({ vertical: false, style_class: "aiu-tabs" });
    this.tabButtons = {};
    for (const [id, label] of [
      ["agora", "Agora"],
      ["tendencia", "Tendência"],
      ["provedores", "Provedores"],
      ["sistema", "Sistema"]
    ]) {
      const btn = new St.Button({
        label,
        style_class: id === this.activeTab ? "aiu-tab-active" : "aiu-tab",
        x_expand: true,
        reactive: true,
        can_focus: true
      });
      btn.connect("clicked", () => {
        this.activeTab = id;
        this._updateTabStyles();
        this._renderPopoverBody();
      });
      this.tabButtons[id] = btn;
      tabsBox.add_child(btn);
    }
    this.popRoot.add_child(tabsBox);

    this.bodyBox = new St.BoxLayout({ vertical: true, style: "spacing: 10px;" });
    this.popRoot.add_child(this.bodyBox);

    const foot = new St.BoxLayout({ vertical: false, style_class: "aiu-footer" });
    this.footLeft = new St.Label({ text: "Aguardando o serviço…", style_class: "aiu-muted", x_expand: true });
    this.footRight = new St.Label({ text: LEGEND, style_class: "aiu-muted" });
    foot.add_child(this.footLeft);
    foot.add_child(this.footRight);
    this.popRoot.add_child(foot);

    section.actor.add_child(this.popRoot);
    this.menu.addMenuItem(section);
  }

  _updateTabStyles() {
    for (const [id, btn] of Object.entries(this.tabButtons)) {
      btn.style_class = id === this.activeTab ? "aiu-tab-active" : "aiu-tab";
    }
  }

  _computeEffectiveView() {
    const now = Math.floor(Date.now() / 1000);
    if (!this.payload || !this.payload.snapshot) {
      return { stale: true, state: "unconfigured", ageSecs: 0, providers: [] };
    }
    const snap = this.payload.snapshot;
    const ageSecs = Math.max(0, now - (snap.fetchedAt || 0));
    let state = snap.syncState || "offline";
    if ((state === "fresh" || state === "aging") && ageSecs > 600) state = "stale";
    else if (state === "fresh" && ageSecs >= 120) state = "aging";
    const stale = state === "stale" || state === "offline" || state === "auth_expired" || state === "unconfigured";

    const providers = (snap.providers || []).map((p) => {
      const rawWins = p.buckets && p.buckets[0] ? p.buckets[0].windows : [];
      const liveWins = rawWins.map((w) => {
        const secsLeft = Math.max(0, (w.resetsAt || 0) - now);
        const resetPassed = w.resetsAt && now >= w.resetsAt;
        return Object.assign({}, w, { liveSecsLeft: secsLeft, resetPassed });
      });
      // Looked up by name only: a lone weekly quota must never be shown as the 5h one
      const w5 = liveWins.find((w) => w.id === "5h") || null;
      const w7 = liveWins.find((w) => w.id === "7d") || null;
      const binding = liveWins.find((w) => w.isBinding) || liveWins[0] || null;
      return {
        raw: p,
        id: p.id,
        shortName: providerShortName(p.id, p.displayName),
        iconKind: providerIconKind(p.id),
        stale: stale || p.stale === true,
        // Only this provider failed: the general age does not apply to it
        ownAgeSecs: !stale && p.stale === true && p.fetchedAt ? Math.max(0, now - p.fetchedAt) : null,
        windows: liveWins,
        w5,
        w7,
        weekSpent: !!w7 && w7.paceStatus === "exhausted",
        binding
      };
    });

    return { stale, state, ageSecs, errorMessage: snap.errorMessage, providers };
  }

  // True once per cycle. Providers report the same reset a few seconds apart on each read.
  _claimAlert(key, resetsAt) {
    const at = resetsAt || 0;
    const last = this.lastAlertKeys[key];
    this.lastAlertKeys[key] = at;
    return last === undefined || Math.abs(at - last) > 120;
  }

  _checkDesktopAlert() {
    if (!this.notifyCritical) return;
    const v = this._computeEffectiveView();
    if (v.stale) return;
    for (const p of v.providers) {
      if (p.stale) continue;
      for (const w of p.windows) {
        const winKey = `${p.id}:${w.id}`;
        const prev = this.prevWindows[winKey];

        // 1) Reset completed (new cycle or >= +25% recovery)
        if (prev) {
          const movedCycle = (w.resetsAt || 0) > (prev.resetsAt || 0) + 180 &&
            (prev.remainingPercent < 95 || w.remainingPercent > prev.remainingPercent + 10);
          const jumpedUp = prev.remainingPercent <= 80 && (w.remainingPercent - prev.remainingPercent) >= 25;
          // Same rule as RenewalRule.kt: a renewed 5h cannot be used while the week is spent
          if ((movedCycle || jumpedUp) && (w.id === "7d" || !p.weekSpent)) {
            if (this._claimAlert(`${winKey}:reset`, w.resetsAt)) {
              const lbl = w.id === "7d" ? "7 dias" : w.id;
              Main.notify("AI Usage Monitor", `${p.shortName} · ${lbl} renovada (${Math.round(w.remainingPercent)}%)`);
            }
          }
        }
        this.prevWindows[winKey] = { resetsAt: w.resetsAt, remainingPercent: w.remainingPercent };

        // 2) Critical (<=15% with time left) or Exhausted (0%) — 1x per cycle
        // A 5h quota running out says nothing new while the week is already spent
        const worthTelling = w.id === "7d" || !p.weekSpent;
        if (worthTelling && (w.paceStatus === "critical" || w.paceStatus === "exhausted")) {
          if (this._claimAlert(`${winKey}:${w.paceStatus}`, w.resetsAt)) {
            const msg = w.paceStatus === "exhausted"
              ? `${p.shortName} (${w.id}) esgotada · renova em ${fmtCountdown(w.liveSecsLeft)}`
              : `${p.shortName} (${w.id}) em ${Math.round(w.remainingPercent)}% · renova em ${fmtCountdown(w.liveSecsLeft)}`;
            Main.notify("AI Usage Monitor", msg);
          }
        }
      }
    }
  }

  _renderAll() {
    const v = this._computeEffectiveView();
    this._renderPanel(v);
    this._renderTooltip(v);
    if (this.menu.isOpen) {
      this._renderPopoverBody(v);
    }
  }

  _renderPanel(v) {
    this.panelBox.destroy_all_children();
    const dens = this.density || "M3-Dual";
    const filter = this.panelProviders || "all";

    if (v.providers.length === 0) {
      this.panelBox.add_child(makeIconActor("unknown", 15, COLORS.stale));
      this.panelBox.add_child(new St.Label({
        text: v.state === "auth_expired" ? "Falta login" : "Sem dados",
        style_class: "aiu-panel-text-stale",
        y_align: Clutter.ActorAlign.CENTER
      }));
      return;
    }

    let visible = v.providers;
    if (filter !== "all") {
      const matched = v.providers.filter((p) => p.iconKind === filter || p.id === filter);
      if (matched.length > 0) visible = matched;
    }

    if (v.stale) {
      this.panelBox.add_child(new St.Label({
        text: v.state === "auth_expired" ? "⊘ login" : "⊘",
        style_class: "aiu-panel-text-stale",
        y_align: Clutter.ActorAlign.CENTER
      }));
    }

    visible.forEach((p, idx) => {
      if (idx > 0) {
        this.panelBox.add_child(new St.Bin({ style_class: "aiu-panel-sep", y_align: Clutter.ActorAlign.CENTER }));
      }
      const grp = new St.BoxLayout({ style_class: "aiu-panel-group", y_align: Clutter.ActorAlign.CENTER });
      const rgb = iconColor(p);
      const txtCls = p.stale ? "aiu-panel-text-stale" : (idx === 0 ? "aiu-panel-text" : "aiu-panel-text-sec");
      grp.add_child(makeIconActor(p.iconKind, 15, rgb));

      const p5 = p.w5 ? Math.round(p.w5.remainingPercent) : null;
      const p7 = p.w7 ? Math.round(p.w7.remainingPercent) : null;
      const bPct = p.binding ? Math.round(p.binding.remainingPercent) : 0;
      const bTxt = p.binding ? `${bPct}%` : "—";

      if (!p.stale && p.binding && p.binding.paceStatus === "exhausted") {
        grp.add_child(new St.Label({
          text: `0% (${fmtCountdown(p.binding.liveSecsLeft)})`,
          style_class: "aiu-panel-text",
          y_align: Clutter.ActorAlign.CENTER
        }));
      } else if (dens === "M1-Compact") {
        grp.add_child(new St.Label({
          text: bTxt,
          style_class: txtCls,
          y_align: Clutter.ActorAlign.CENTER
        }));
      } else if (dens === "M2-Standard") {
        grp.add_child(new St.Label({
          text: bTxt,
          style_class: txtCls,
          y_align: Clutter.ActorAlign.CENTER
        }));
        const micro = new St.DrawingArea({ width: 26, height: 7, y_align: Clutter.ActorAlign.CENTER });
        const barRgb = p.stale ? COLORS.stale : (COLORS[p.binding ? p.binding.paceStatus : "ok"] || COLORS.ok);
        micro.connect("repaint", (area) => this._drawMicroBar(area, bPct / 100.0, barRgb));
        grp.add_child(micro);
      } else {
        // M3-Dual: "[icon] 56% · 66%" (or "5h 56% · 7d 66%" when single provider)
        let txt = p.windows.length === 1 && p.binding ? `${p.binding.id} ${bTxt}` : bTxt;
        if (p5 !== null && p7 !== null) {
          txt = visible.length > 1 ? `${p5}% · ${p7}%` : `5h ${p5}% · 7d ${p7}%`;
        }
        grp.add_child(new St.Label({
          text: txt,
          style_class: txtCls,
          y_align: Clutter.ActorAlign.CENTER
        }));
      }
      this.panelBox.add_child(grp);
    });
  }

  _drawMicroBar(area, frac, rgb) {
    const cr = area.get_context();
    const [w, h] = area.get_surface_size();
    cr.setSourceRGB(...COLORS.unlitTick);
    roundRect(cr, 0, 0, w, h, 2);
    cr.fill();
    const fw = Math.round(w * Math.max(0, Math.min(1, frac)));
    if (fw > 0) {
      cr.setSourceRGB(...rgb);
      roundRect(cr, 0, 0, fw, h, 2);
      cr.fill();
    }
    cr.$dispose();
  }

  _renderTooltip(v) {
    if (v.providers.length === 0) {
      this.set_applet_tooltip(`<b>AI Usage Monitor</b>\n${GLib.markup_escape_text(v.errorMessage || "O serviço ainda não enviou dados", -1)}`, true);
      return;
    }
    const lines = [];
    for (const p of v.providers) {
      lines.push(`<b>${GLib.markup_escape_text(p.shortName, -1)}</b>${p.ownAgeSecs !== null ? ` ⊘ lido ${fmtAge(p.ownAgeSecs)}` : ""}`);
      for (const w of p.windows) {
        const clock = w.id === "5h" ? ` (${fmtResetClock(w.resetsAt)})` : "";
        const word = statusWord(w.paceStatus, p.stale);
        lines.push(`<tt>  ${w.id}: ${Math.round(w.remainingPercent)}%${word ? ` ${word}` : ""} · ${fmtRenewal(w, p.stale).toLowerCase()}${clock}</tt>`);
      }
    }
    if (v.errorMessage) lines.push(`⊘ ${GLib.markup_escape_text(v.errorMessage, -1)}`);
    lines.push(`<tt>${v.stale ? `⊘ ${STATE_WORDS[v.state]} · ` : ""}${fmtAge(v.ageSecs)}</tt>`);
    this.set_applet_tooltip(lines.join("\n"), true);
  }

  // High-Contrast 40-Tick Bar (2.5% per tick · 2 ticks = 5%)
  _drawTickBar40(area, win, stale) {
    const cr = area.get_context();
    const [w, h] = area.get_surface_size();
    const ticks = 40;
    const qPct = win ? Math.max(0, Math.min(1, win.remainingPercent / 100)) : 0;
    const tPct = win ? Math.max(0, Math.min(1, win.timeRemainingPercent / 100)) : null;
    const lit = Math.round(ticks * qPct);
    const col = stale ? COLORS.stale : (COLORS[win ? win.paceStatus : "ok"] || COLORS.ok);

    roundRect(cr, 0.5, 0.5, w - 1, h - 1, 6);
    cr.setSourceRGB(...COLORS.trackBg);
    cr.fillPreserve();
    cr.setSourceRGB(...COLORS.trackBorder);
    cr.setLineWidth(1.2);
    cr.stroke();

    const padX = 7;
    const usableW = Math.max(40, w - padX * 2);
    const step = usableW / ticks;
    const tickW = Math.max(3, Math.floor(step - 2.6));
    const tickY = 5.5;
    const tickH = h - 11;

    for (let i = 0; i < ticks; i++) {
      const tx = padX + i * step + (step - tickW) / 2;
      if (i > 0 && i % 10 === 0) {
        cr.setSourceRGB(...COLORS.notch);
        cr.rectangle(padX + i * step - 0.75, 1, 1.5, 2.5);
        cr.fill();
      }
      cr.setSourceRGB(...(i < lit ? col : COLORS.unlitTick));
      roundRect(cr, tx, tickY, tickW, tickH, 1.5);
      cr.fill();
    }

    if (!stale && tPct !== null) {
      const nx = padX + usableW * Math.max(0.02, Math.min(0.98, tPct));
      cr.setSourceRGBA(0.024, 0.035, 0.055, 0.88);
      cr.rectangle(nx - 2.5, 1.5, 5.0, h - 3);
      cr.fill();

      cr.setSourceRGB(...COLORS.white);
      roundRect(cr, nx - 1.25, 1.5, 2.5, h - 3, 1);
      cr.fill();
    }
    cr.$dispose();
  }

  // SRE Error-Budget / Quota Burn-down Line Chart (Fixed Y 0–100% + Steady-Burn Ideal Diagonal + [EST] Projection)
  _drawBurnDownChart(area, prov, win, series, stale) {
    const cr = area.get_context();
    const [w, h] = area.get_surface_size();
    const now = Math.floor(Date.now() / 1000);

    // Card plot background
    roundRect(cr, 0.5, 0.5, w - 1, h - 1, 8);
    cr.setSourceRGB(...COLORS.trackBg);
    cr.fillPreserve();
    cr.setSourceRGB(0.204, 0.239, 0.294); // #343D4B
    cr.setLineWidth(1.0);
    cr.stroke();

    const padL = 38;
    const padR = 14;
    const padT = 16;
    const padB = 26;
    const plotW = Math.max(40, w - padL - padR);
    const plotH = Math.max(40, h - padT - padB);
    const x0 = padL;
    const y0 = padT;
    const x1 = padL + plotW;
    const y1 = padT + plotH;

    const toY = (pct) => y0 + plotH * (1.0 - Math.max(0, Math.min(100, pct)) / 100.0);

    // Horizontal gridlines: 100%, 75% (subtle), 50%, 25% (subtle), 0%
    cr.selectFontFace("JetBrains Mono", Cairo.FontSlant.NORMAL, Cairo.FontWeight.NORMAL);
    cr.setFontSize(10);
    for (const [pct, showLabel, dashed, alpha] of [
      [100, true, false, 1.0],
      [75, false, true, 0.55],
      [50, true, true, 0.9],
      [25, false, true, 0.55],
      [0, true, false, 1.0]
    ]) {
      const gy = Math.round(toY(pct)) + 0.5;
      cr.save();
      if (dashed) cr.setDash(showLabel ? [3, 3] : [2, 4], 0);
      cr.setLineWidth(1.0);
      cr.setSourceRGBA(
        pct === 0 ? 0.28 : 0.17,
        pct === 0 ? 0.34 : 0.22,
        pct === 0 ? 0.43 : 0.30,
        alpha
      );
      cr.moveTo(x0, gy);
      cr.lineTo(x1, gy);
      cr.stroke();
      cr.restore();

      if (showLabel) {
        const lbl = `${pct}%`;
        const estW = lbl.length * 6.2;
        cr.setSourceRGB(0.561, 0.612, 0.682);
        cr.moveTo(Math.max(4, x0 - estW - 5), gy + 3.5);
        cr.showText(lbl);
      }
    }

    if (!win) {
      cr.setSourceRGB(0.561, 0.612, 0.682);
      cr.moveTo(x0 + 12, y0 + plotH / 2);
      cr.showText("Sem dados para esta janela");
      cr.$dispose();
      return;
    }

    const durSecs = Math.max(60, (win.durationMins || 300) * 60);
    const cycleEnd = win.resetsAt || (now + durSecs);
    const cycleStart = cycleEnd - durSecs;
    const toX = (ts) => x0 + plotW * Math.max(0, Math.min(1, (ts - cycleStart) / durSecs));

    // Steady-Burn Ideal Diagonal: (Start, 100%) -> (Reset, 0%)
    cr.save();
    cr.setDash([5, 4], 0);
    cr.setLineWidth(1.4);
    cr.setSourceRGB(0.45, 0.52, 0.62); // #73859E
    cr.moveTo(x0, toY(100));
    cr.lineTo(x1, toY(0));
    cr.stroke();
    cr.restore();

    // Label "Ritmo ideal" near right half of diagonal
    cr.setFontSize(9);
    cr.setSourceRGB(0.58, 0.64, 0.72);
    cr.moveTo(x0 + plotW * 0.66, toY(42));
    cr.showText("Ritmo ideal");

    // Vertical guide at "Now"
    const nowX = toX(now);
    const nowY = toY(win.remainingPercent);
    cr.save();
    cr.setDash([2, 3], 0);
    cr.setLineWidth(1.0);
    cr.setSourceRGB(0.20, 0.255, 0.333);
    cr.moveTo(nowX, y0);
    cr.lineTo(nowX, y1);
    cr.stroke();
    cr.restore();

    // Build real observed points (never fabricate before first recorded sample)
    const pts = (series || [])
      .filter((p) => p.fetchedAt >= cycleStart && p.fetchedAt <= cycleEnd)
      .map((p) => ({ ts: p.fetchedAt, rem: p.remainingPercent }));
    if (pts.length === 0 || (now - pts[pts.length - 1].ts) > 20) {
      pts.push({ ts: Math.min(now, cycleEnd), rem: win.remainingPercent });
    }

    const col = stale ? COLORS.stale : (COLORS[win.paceStatus] || COLORS.ok);

    // Shaded area + solid observed line when >= 2 points
    if (pts.length >= 2) {
      cr.save();
      cr.moveTo(toX(pts[0].ts), y1);
      for (const p of pts) cr.lineTo(toX(p.ts), toY(p.rem));
      cr.lineTo(toX(pts[pts.length - 1].ts), y1);
      cr.closePath();
      cr.setSourceRGBA(col[0], col[1], col[2], 0.16);
      cr.fill();
      cr.restore();

      cr.save();
      cr.setSourceRGB(col[0], col[1], col[2]);
      cr.setLineWidth(2.4);
      cr.setLineCap(Cairo.LineCap.ROUND);
      cr.setLineJoin(Cairo.LineJoin.ROUND);
      cr.moveTo(toX(pts[0].ts), toY(pts[0].rem));
      for (let i = 1; i < pts.length; i++) {
        cr.lineTo(toX(pts[i].ts), toY(pts[i].rem));
      }
      cr.stroke();
      cr.restore();
    }

    // Projection line [EST] if we have an observed positive burn rate
    const est = prov && prov.raw ? prov.raw.estimate : null;
    let burnPctPerHr = null;
    if (win.id === "5h" && est && est.burnRatePctPerHour && est.burnRatePctPerHour > 0.1) {
      burnPctPerHr = est.burnRatePctPerHour;
    } else if (pts.length >= 2) {
      const first = pts[0];
      const last = pts[pts.length - 1];
      const dtHrs = (last.ts - first.ts) / 3600.0;
      const drop = first.rem - last.rem;
      if (dtHrs >= 0.15 && drop > 0.5) {
        burnPctPerHr = drop / dtHrs;
      }
    }

    if (!stale && burnPctPerHr && burnPctPerHr > 0.1 && win.remainingPercent > 0 && now < cycleEnd) {
      const secsToZero = (win.remainingPercent / burnPctPerHr) * 3600.0;
      const exhaustTs = now + secsToZero;
      cr.save();
      cr.setDash([4, 4], 0);
      cr.setLineWidth(2.0);
      if (exhaustTs < cycleEnd) {
        const exX = toX(exhaustTs);
        cr.setSourceRGB(...COLORS.critical);
        cr.moveTo(nowX, nowY);
        cr.lineTo(exX, toY(0));
        cr.stroke();
        cr.restore();

        // Exhaustion dot on X-axis
        cr.setSourceRGB(...COLORS.critical);
        cr.arc(exX, toY(0), 4.0, 0, Math.PI * 2);
        cr.fill();
      } else {
        const remAtReset = Math.max(0, win.remainingPercent - burnPctPerHr * ((cycleEnd - now) / 3600.0));
        cr.setSourceRGB(...COLORS.focus);
        cr.moveTo(nowX, nowY);
        cr.lineTo(x1, toY(remAtReset));
        cr.stroke();
        cr.restore();
      }
    }

    // Crisp current observed point marker at (nowX, nowY) + inline value badge
    cr.setSourceRGB(...COLORS.trackBg);
    cr.arc(nowX, nowY, 6.2, 0, Math.PI * 2);
    cr.fill();
    cr.setSourceRGB(col[0], col[1], col[2]);
    cr.arc(nowX, nowY, 4.4, 0, Math.PI * 2);
    cr.fill();

    const nowTag = `${Math.round(win.remainingPercent)}%`;
    const tagW = nowTag.length * 6.5;
    const tagX = Math.max(x0 + 4, Math.min(x1 - tagW - 4, nowX - tagW / 2));
    const tagY = nowY > y0 + 20 ? nowY - 10 : nowY + 17;
    cr.selectFontFace("JetBrains Mono", Cairo.FontSlant.NORMAL, Cairo.FontWeight.BOLD);
    cr.setFontSize(10);
    cr.setSourceRGB(col[0], col[1], col[2]);
    cr.moveTo(tagX, tagY);
    cr.showText(nowTag);

    // X-axis tick marks + clean time scale (0h..5h or 0d..7d) without vertical clutter
    const isWeekly = win.id === "7d" || (win.durationMins || 300) >= 1440;
    const steps = isWeekly ? 7 : 5;
    const unit = isWeekly ? "d" : "h";
    cr.selectFontFace("JetBrains Mono", Cairo.FontSlant.NORMAL, Cairo.FontWeight.NORMAL);
    cr.setFontSize(9.5);
    for (let i = 0; i <= steps; i++) {
      const tx = Math.round(x0 + (plotW * i) / steps) + 0.5;
      cr.setLineWidth(1.1);
      cr.setSourceRGB(0.392, 0.455, 0.545); // #64748B tick mark
      cr.moveTo(tx, y1);
      cr.lineTo(tx, y1 + 4.5);
      cr.stroke();

      const lbl = `${i}${unit}`;
      const lw = lbl.length * 5.8;
      const lx = i === 0 ? x0 : (i === steps ? x1 - lw : tx - lw / 2);
      cr.setSourceRGB(0.561, 0.612, 0.682);
      cr.moveTo(lx, h - 6);
      cr.showText(lbl);
    }

    cr.$dispose();
  }

  _makeProviderCard(p, stale) {
    const card = new St.BoxLayout({ vertical: true, style_class: "aiu-provider-block" });

    // Compact provider header with geometric SVG icon
    const ph = new St.BoxLayout({ vertical: false, style: "spacing: 8px;" });
    ph.add_child(makeIconActor(p.iconKind, 18, iconColor(p)));
    ph.add_child(new St.Label({ text: p.shortName, style_class: "aiu-provider-name", x_expand: true, y_align: Clutter.ActorAlign.CENTER }));
    if (p.ownAgeSecs !== null) {
      ph.add_child(new St.Label({ text: `⊘ lido ${fmtAge(p.ownAgeSecs)}`, style_class: "aiu-muted", y_align: Clutter.ActorAlign.CENTER }));
    }
    card.add_child(ph);

    for (const win of p.windows) {
      const wb = new St.BoxLayout({ vertical: true, style_class: "aiu-win-block" });
      const top = new St.BoxLayout({ vertical: false });
      const left = new St.BoxLayout({ vertical: false, style: "spacing: 8px;", x_expand: true });
      left.add_child(new St.Label({ text: win.id, style_class: "aiu-gauge-title", y_align: Clutter.ActorAlign.CENTER }));

      const wst = statusKey(win.paceStatus, stale);
      const pctText = `${Math.round(win.remainingPercent)}%`;
      left.add_child(new St.Label({ text: pctText, style_class: `aiu-kpi-big aiu-kpi-${wst}` }));
      const word = statusWord(win.paceStatus, stale);
      if (word) {
        left.add_child(new St.Label({ text: word, style_class: `aiu-status-word aiu-kpi-${wst}`, y_align: Clutter.ActorAlign.CENTER }));
      }

      const rstTxt = fmtRenewal(win, stale);
      top.add_child(left);
      top.add_child(new St.Label({ text: rstTxt, style_class: "aiu-gauge-reset", y_align: Clutter.ActorAlign.CENTER }));
      wb.add_child(top);

      const bar = new St.DrawingArea({ height: 26, x_expand: true });
      bar.connect("repaint", (area) => this._drawTickBar40(area, win, stale));
      wb.add_child(bar);

      card.add_child(wb);
    }
    return card;
  }

  _renderPopoverBody(viewOpt) {
    const v = viewOpt || this._computeEffectiveView();
    this.bodyBox.destroy_all_children();

    this.footLeft.text = v.stale
      ? `⊘ ${STATE_WORDS[v.state]}${v.ageSecs ? ` · ${fmtAge(v.ageSecs)}` : ""}`
      : `Atualizado ${fmtAge(v.ageSecs)}`;
    this.footRight.text = this.activeTab === "agora" ? LEGEND : (this.density || "M3-Dual");

    if (this.activeTab === "agora") this._renderTabAgora(v);
    else if (this.activeTab === "tendencia") this._renderTabTendencia(v);
    else if (this.activeTab === "provedores") this._renderTabProvedores(v);
    else this._renderTabSistema(v);
  }

  _addBanner(text, styleClass) {
    const banner = new St.Label({ text, style_class: styleClass });
    banner.clutter_text.line_wrap = true;
    this.bodyBox.add_child(banner);
  }

  // Main view: one card per connected provider
  _renderTabAgora(v) {
    if (v.providers.length === 0) {
      this._addBanner(`○ ${v.errorMessage || "O serviço ainda não enviou dados. Veja: ai-usage-daemon doctor"}`, "aiu-banner-stale");
      return;
    }

    if (v.stale) {
      const what = v.state === "auth_expired" ? "Falta login" : "Sem dados novos";
      // "stale" means the service itself went quiet; its own failures come with a reason
      const hint = v.state === "stale" ? "O serviço parou de atualizar. No terminal: ai-usage-daemon doctor" : null;
      const why = [v.errorMessage, hint].filter(Boolean).map((t) => `\n${t}`).join("");
      this._addBanner(`⊘ ${what}. Último de ${fmtAge(v.ageSecs)}${why}`, "aiu-banner-stale");
    } else {
      const spent = v.providers.filter((p) => !p.stale && p.binding && p.binding.paceStatus === "exhausted");
      if (spent.length > 0) {
        this._addBanner(
          spent.map((p) => `■ ${p.shortName} (${p.binding.id}) esgotado · renova em ${fmtCountdown(p.binding.liveSecsLeft)}`).join("\n"),
          "aiu-banner-crit"
        );
      }
      // One provider may fail while the others are fine; say which and why
      if (v.errorMessage) this._addBanner(`⊘ ${v.errorMessage}`, "aiu-banner-stale");
    }

    for (const p of v.providers) {
      this.bodyBox.add_child(this._makeProviderCard(p, p.stale));
    }
  }

  _renderTabTendencia(v) {
    if (v.providers.length === 0) {
      this.bodyBox.add_child(new St.Label({ text: "○ Aguardando dados do serviço…", style_class: "aiu-banner-stale" }));
      return;
    }

    let selProv = v.providers.find((p) => p.iconKind === this.trendProviderKind) || v.providers[0];
    this.trendProviderKind = selProv.iconKind;
    let selWin = selProv.windows.find((w) => w.id === this.trendWindowId) || selProv.windows[0] || null;
    if (selWin) this.trendWindowId = selWin.id;

    // Compact selector bar: [Codex | Gemini | Claude]   [5h | 7d]
    const ctl = new St.BoxLayout({ vertical: false, style: "spacing: 6px;" });
    for (const p of v.providers) {
      const btn = new St.Button({
        label: p.shortName,
        style_class: p.iconKind === selProv.iconKind ? "aiu-btn-accent" : "aiu-btn",
        reactive: true, can_focus: true
      });
      btn.connect("clicked", () => {
        this.trendProviderKind = p.iconKind;
        this._renderPopoverBody();
      });
      ctl.add_child(btn);
    }
    ctl.add_child(new St.Bin({ x_expand: true }));
    for (const wid of selProv.windows.map((w) => w.id)) {
      const btn = new St.Button({
        label: wid,
        style_class: this.trendWindowId === wid ? "aiu-btn-accent" : "aiu-btn",
        reactive: true, can_focus: true
      });
      btn.connect("clicked", () => {
        this.trendWindowId = wid;
        this._renderPopoverBody();
      });
      ctl.add_child(btn);
    }
    this.bodyBox.add_child(ctl);

    // Burn-down Chart Card (Fixed Y 0..100%, X Start..Reset, Steady-Burn Ideal Diagonal)
    const chCard = new St.BoxLayout({ vertical: true, style_class: "aiu-card", style: "spacing: 8px;" });
    const cTop = new St.BoxLayout({ vertical: false });
    cTop.add_child(new St.Label({
      text: `${selProv.shortName} · Restante (${this.trendWindowId})`,
      style_class: "aiu-provider-name",
      x_expand: true
    }));

    const est = selProv.raw ? selProv.raw.estimate : null;
    const statusTxt = selWin
      ? (selWin.paceDeltaPercent >= 0
        ? `+${Math.round(selWin.paceDeltaPercent)}% vs ideal`
        : `${Math.round(selWin.paceDeltaPercent)}% vs ideal`)
      : "—";
    const stCls = selWin ? statusKey(selWin.paceStatus, selProv.stale) : "stale";
    cTop.add_child(new St.Label({ text: statusTxt, style_class: `aiu-mono-sm aiu-kpi-${stCls}` }));
    chCard.add_child(cTop);

    const seriesMap = (this.payload && this.payload.cycleSeries) || {};
    const series = selWin ? (seriesMap[`${selProv.id}:${selWin.id}`] || []) : [];

    const chArea = new St.DrawingArea({ height: 170, x_expand: true });
    chArea.connect("repaint", (area) => this._drawBurnDownChart(area, selProv, selWin, series, selProv.stale));
    chCard.add_child(chArea);

    // Crisp 3-item legend
    const leg = new St.BoxLayout({ vertical: false, style: "spacing: 12px;" });
    leg.add_child(new St.Label({ text: "— Observado", style_class: `aiu-muted aiu-kpi-${stCls}` }));
    leg.add_child(new St.Label({ text: "--- Ritmo ideal", style_class: "aiu-muted" }));
    leg.add_child(new St.Label({ text: "··· Projeção [EST]", style_class: "aiu-muted" }));
    chCard.add_child(leg);
    this.bodyBox.add_child(chCard);

    // Compact summary footer (burn rate / ETA / sustainable / credits)
    const meta = new St.BoxLayout({ vertical: true, style_class: "aiu-card", style: "spacing: 4px;" });
    const rateStr = est && est.burnRatePctPerHour !== null
      ? `Ritmo recente: ~${est.burnRatePctPerHour}%/h [EST]`
      : `Amostras no ciclo: ${series.length} (projeção após ≥2 leituras)`;
    const etaStr = est && est.projectedExhaustionSecs
      ? ` · Esgota em ~${fmtCountdown(est.projectedExhaustionSecs)}`
      : "";
    meta.add_child(new St.Label({ text: `${rateStr}${etaStr}`, style_class: "aiu-mono-sm" }));

    const sustStr = est && est.sustainableDailyPct ? `Sustentável 7d: ~${est.sustainableDailyPct}%/dia` : "Sustentável 7d: —";
    const credStr = this.showCredits && selProv.raw && selProv.raw.credits && selProv.raw.credits.hasCredits && selProv.raw.credits.balanceNumeric !== null
      ? ` · Créditos: ${selProv.raw.credits.balanceNumeric.toFixed(2)}`
      : "";
    meta.add_child(new St.Label({ text: `${sustStr}${credStr}`, style_class: "aiu-muted" }));
    this.bodyBox.add_child(meta);
  }

  _renderTabProvedores(v) {
    const byKind = {};
    for (const p of v.providers) byKind[p.iconKind] = p;

    const specs = [
      { kind: "codex", title: "ChatGPT & Codex", source: "codex app-server", fallbackColor: COLORS.stale },
      { kind: "gemini", title: "Google Antigravity / Gemini", source: "agy usage --json", fallbackColor: COLORS.stale },
      { kind: "claude", title: "Claude (Anthropic)", source: "claude -p /usage", fallbackColor: COLORS.stale }
    ];

    for (const s of specs) {
      const active = byKind[s.kind];
      const row = new St.BoxLayout({
        vertical: false,
        style_class: active ? "aiu-card-binding" : "aiu-card",
        style: "spacing: 12px;"
      });
      const rgb = active
        ? iconColor(active)
        : s.fallbackColor;
      row.add_child(makeIconActor(s.kind, 22, rgb));

      const col = new St.BoxLayout({ vertical: true, style: "spacing: 3px;", x_expand: true });
      col.add_child(new St.Label({
        text: active ? `${s.title} · Ativo` : `${s.title} · Sem dados`,
        style_class: active ? "aiu-provider-name" : "aiu-mono-sm"
      }));
      const sub = active && active.windows.length > 0
        ? active.windows.map((w) => `${w.id} ${Math.round(w.remainingPercent)}% (${fmtCountdown(w.liveSecsLeft)})`).join(" · ")
        : s.source;
      col.add_child(new St.Label({ text: sub, style_class: "aiu-muted" }));
      row.add_child(col);
      this.bodyBox.add_child(row);
    }
  }

  _renderTabSistema(v) {
    const densCard = new St.BoxLayout({ vertical: true, style_class: "aiu-card" });
    densCard.add_child(new St.Label({ text: "Densidade na barra", style_class: "aiu-header-title" }));
    const row = new St.BoxLayout({ vertical: false, style: "spacing: 6px;" });
    for (const [code, label] of [["M1-Compact", "M1"], ["M2-Standard", "M2"], ["M3-Dual", "M3 Dual"]]) {
      const btn = new St.Button({
        label,
        style_class: this.density === code ? "aiu-btn-accent" : "aiu-btn",
        x_expand: true, reactive: true, can_focus: true
      });
      btn.connect("clicked", () => {
        this.settings.setValue("density", code);
        this._renderAll();
      });
      row.add_child(btn);
    }
    densCard.add_child(row);
    this.bodyBox.add_child(densCard);

    const provCard = new St.BoxLayout({ vertical: true, style_class: "aiu-card" });
    provCard.add_child(new St.Label({ text: "Provedores na Barra", style_class: "aiu-header-title" }));
    const pRow = new St.BoxLayout({ vertical: false, style: "spacing: 6px;" });
    for (const [code, label] of [["all", "Todos"], ["codex", "Codex"], ["gemini", "Gemini"], ["claude", "Claude"]]) {
      const btn = new St.Button({
        label,
        style_class: (this.panelProviders || "all") === code ? "aiu-btn-accent" : "aiu-btn",
        x_expand: true, reactive: true, can_focus: true
      });
      btn.connect("clicked", () => {
        this.settings.setValue("panel-providers", code);
        this._renderAll();
      });
      pRow.add_child(btn);
    }
    provCard.add_child(pRow);
    this.bodyBox.add_child(provCard);

    const sysCard = new St.BoxLayout({ vertical: true, style_class: "aiu-card" });
    sysCard.add_child(new St.Label({ text: "Serviço de coleta", style_class: "aiu-header-title" }));
    sysCard.add_child(new St.Label({ text: `Conectados: ${v.providers.map((p) => p.shortName).join(", ") || "nenhum"}`, style_class: "aiu-mono-sm" }));
    sysCard.add_child(new St.Label({ text: `Estado: ${v.state} (${fmtAge(v.ageSecs)})`, style_class: "aiu-muted" }));
    this.bodyBox.add_child(sysCard);
  }

  on_applet_clicked() {
    this.menu.toggle();
    if (this.menu.isOpen) {
      this._renderPopoverBody();
    }
  }

  on_applet_middle_clicked() {
    this._triggerDaemonRefresh();
  }

  on_applet_removed_from_panel() {
    if (this._tickId) {
      Mainloop.source_remove(this._tickId);
      this._tickId = null;
    }
    if (this._monitor) {
      if (this._monitorSig) this._monitor.disconnect(this._monitorSig);
      this._monitor.cancel();
      this._monitor = null;
    }
    if (this.settings) {
      this.settings.finalize();
    }
  }
}

function main(metadata, orientation, panelHeight, instanceId) {
  return new AiUsageMonitorApplet(metadata, orientation, panelHeight, instanceId);
}
