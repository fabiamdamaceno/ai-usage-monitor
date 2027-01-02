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

// All user-facing texts for the applet. English is the default; existing pre-i18n installs keep Portuguese.
const STRINGS = {
  en: {
    statusWords: { warn: "caution", critical: "critical", exhausted: "exhausted" },
    stateWords: {
      stale: "Old data",
      offline: "No reading",
      auth_expired: "Sign in needed",
      unconfigured: "No data"
    },
    legend: "% = left · marker = time left",
    menuSync: "Sync now",
    menuOpenWindow: "Open in separate window",
    syncFailed: "⊘ Sync failed · is the service running?",
    syncing: "Syncing…",
    sync: "Sync",
    pinWindow: "Pop out ↗",
    windowNotInstalled: "Window not installed. Run scripts/install.sh in the project folder.",
    tabs: { agora: "Now", tendencia: "Trend", sistema: "System" },
    waitingService: "Waiting for service…",
    waitingData: "○ Waiting for service data…",
    noDataTooltip: "Service has not sent data yet",
    noDataDoctor: "Service has not sent data yet. Run: ~/.local/bin/ai-usage-daemon doctor",
    noNewData: "No new data",
    loginNeeded: "Sign in needed",
    panelLogin: "⊘ sign in",
    noData: "No data",
    serviceStoppedHint: "The service stopped updating. In a terminal: ~/.local/bin/ai-usage-daemon doctor",
    resetsIn: (cd) => `Resets in ${cd}`,
    alreadyReset: "Already reset",
    resetting: "Resetting…",
    updated: (age) => `Updated ${age}`,
    readAgo: (age) => `⊘ read ${age}`,
    staleBanner: (what, age) => `⊘ ${what}. Last reading ${age}`,
    spentBanner: (name, wid, cd) => `■ ${name} (${wid}) exhausted · resets in ${cd}`,
    notifyReset: (name, lbl, pct) => `${name} · ${lbl} reset (${pct}%)`,
    window7d: "7-day",
    notifyExhausted: (name, wid, cd) => `${name} (${wid}) exhausted · resets in ${cd}`,
    notifyCritical: (name, wid, pct, cd) => `${name} (${wid}) at ${pct}% · resets in ${cd}`,
    noWindowData: "No data for this window",
    idealPace: "Ideal pace",
    chartTitle: (name, wid) => `${name} · Left (${wid})`,
    vsIdeal: (sign, delta) => `${sign}${delta}% vs ideal`,
    legObserved: "— Observed",
    legIdeal: "--- Ideal pace",
    legProjection: "··· Projection [EST]",
    recentPace: (rate) => `Recent pace: ~${rate}%/h [EST]`,
    samplesInCycle: (n) => `Samples in cycle: ${n} (projection after ≥2 readings)`,
    runsOutIn: (cd) => ` · Runs out in ~${cd}`,
    sustainable7d: (val) => `Sustainable (7d): ~${val}%/day`,
    sustainable7dNone: "Sustainable (7d): —",
    credits: (val) => ` · Credits: ${val}`,
    sysDensity: "Panel density",
    sysProviders: "Providers in panel",
    sysAll: "All",
    sysLanguage: "Language",
    sysService: "Background service",
    sysConnected: (list) => `Connected: ${list}`,
    sysNone: "none",
    sysRunning: "Running",
    sysLastRead: (st, age) => `${st} · last reading ${age}`
  },
  pt: {
    statusWords: { warn: "atenção", critical: "crítico", exhausted: "esgotado" },
    stateWords: {
      stale: "Desatualizado",
      offline: "Sem leitura",
      auth_expired: "Falta login",
      unconfigured: "Sem dados"
    },
    legend: "% = o que resta · traço = tempo que falta",
    menuSync: "Atualizar agora (Sync)",
    menuOpenWindow: "Abrir em janela separada",
    syncFailed: "⊘ Sync falhou · o serviço está rodando?",
    syncing: "Lendo…",
    sync: "Sync",
    pinWindow: "Fixar ↗",
    windowNotInstalled: "Janela não instalada. Rode scripts/install.sh no projeto.",
    tabs: { agora: "Agora", tendencia: "Tendência", sistema: "Sistema" },
    waitingService: "Aguardando o serviço…",
    waitingData: "○ Aguardando dados do serviço…",
    noDataTooltip: "O serviço ainda não enviou dados",
    noDataDoctor: "O serviço ainda não enviou dados. Veja: ~/.local/bin/ai-usage-daemon doctor",
    noNewData: "Sem dados novos",
    loginNeeded: "Falta login",
    panelLogin: "⊘ login",
    noData: "Sem dados",
    serviceStoppedHint: "O serviço parou de atualizar. No terminal: ~/.local/bin/ai-usage-daemon doctor",
    resetsIn: (cd) => `Renova em ${cd}`,
    alreadyReset: "Já renovou",
    resetting: "Renovando…",
    updated: (age) => `Atualizado ${age}`,
    readAgo: (age) => `⊘ lido ${age}`,
    staleBanner: (what, age) => `⊘ ${what}. Último de ${age}`,
    spentBanner: (name, wid, cd) => `■ ${name} (${wid}) esgotado · renova em ${cd}`,
    notifyReset: (name, lbl, pct) => `${name} · ${lbl} renovada (${pct}%)`,
    window7d: "7 dias",
    notifyExhausted: (name, wid, cd) => `${name} (${wid}) esgotada · renova em ${cd}`,
    notifyCritical: (name, wid, pct, cd) => `${name} (${wid}) em ${pct}% · renova em ${cd}`,
    noWindowData: "Sem dados para esta janela",
    idealPace: "Ritmo ideal",
    chartTitle: (name, wid) => `${name} · Restante (${wid})`,
    vsIdeal: (sign, delta) => `${sign}${delta}% vs ideal`,
    legObserved: "— Observado",
    legIdeal: "--- Ritmo ideal",
    legProjection: "··· Projeção [EST]",
    recentPace: (rate) => `Ritmo recente: ~${rate}%/h [EST]`,
    samplesInCycle: (n) => `Amostras no ciclo: ${n} (projeção após ≥2 leituras)`,
    runsOutIn: (cd) => ` · Esgota em ~${cd}`,
    sustainable7d: (val) => `Sustentável 7d: ~${val}%/dia`,
    sustainable7dNone: "Sustentável 7d: —",
    credits: (val) => ` · Créditos: ${val}`,
    sysDensity: "Densidade na barra",
    sysProviders: "Provedores na Barra",
    sysAll: "Todos",
    sysLanguage: "Idioma",
    sysService: "Serviço de coleta",
    sysConnected: (list) => `Conectados: ${list}`,
    sysNone: "nenhum",
    sysRunning: "Funcionando",
    sysLastRead: (st, age) => `${st} · última leitura ${age}`
  }
};

// A provider read this long before the others has failed since then, even if it is not old yet
const LAGGING_SECS = 120;

function normalizeLang(raw) {
  if (!raw) return null;
  const v = String(raw).trim().toLowerCase();
  if (v === "pt" || v === "pt-br" || v === "pt_br" || v === "pt-pt" || v === "pt_pt" || v === "portuguese") {
    return "pt";
  }
  if (v === "en" || v === "en-us" || v === "en_us" || v === "en-gb" || v === "en_gb" || v === "english") {
    return "en";
  }
  return null;
}

function parseEnvLang(text) {
  if (!text) return null;
  let found = null;
  for (const rawLine of String(text).split("\n")) {
    const line = rawLine.trim();
    if (!line || line.startsWith("#") || line.startsWith(";")) continue;
    const eq = line.indexOf("=");
    if (eq < 0) continue;
    const key = line.slice(0, eq).trim();
    if (key !== "AI_USAGE_LANG") continue;
    let val = line.slice(eq + 1).trim();
    if ((val.startsWith('"') && val.endsWith('"')) || (val.startsWith("'") && val.endsWith("'"))) {
      val = val.slice(1, -1);
    }
    const parsed = normalizeLang(val);
    if (parsed) found = parsed;
  }
  return found;
}

function upsertEnvLang(existingText, lang) {
  const lines = existingText ? String(existingText).replace(/\r\n/g, "\n").split("\n") : [];
  while (lines.length > 0 && lines[lines.length - 1] === "") lines.pop();
  let replaced = false;
  const out = lines.map((line) => {
    const trimmed = line.trim();
    if (!trimmed.startsWith("#") && !trimmed.startsWith(";")) {
      const eq = trimmed.indexOf("=");
      if (eq > 0 && trimmed.slice(0, eq).trim() === "AI_USAGE_LANG") {
        replaced = true;
        return `AI_USAGE_LANG=${lang}`;
      }
    }
    return line;
  });
  if (!replaced) out.push(`AI_USAGE_LANG=${lang}`);
  return `${out.join("\n")}\n`;
}

function resolvePcLang({ settingLang, envLang, localEnvText, daemonEnvText, hasLegacyFiles }) {
  return (
    normalizeLang(settingLang) ||
    parseEnvLang(localEnvText) ||
    parseEnvLang(daemonEnvText) ||
    normalizeLang(envLang) ||
    (hasLegacyFiles ? "pt" : "en")
  );
}

function readTextFileSafe(path) {
  try {
    if (typeof GLib.file_test !== "function" || !GLib.file_test(path, GLib.FileTest.EXISTS)) return null;
    const [ok, bytes] = GLib.file_get_contents(path);
    return ok ? ByteArray.toString(bytes) : null;
  } catch (_e) {
    return null;
  }
}

function fileExistsSafe(path) {
  try {
    return typeof GLib.file_test === "function" && GLib.file_test(path, GLib.FileTest.EXISTS);
  } catch (_e) {
    return false;
  }
}

function fmtCountdown(secs) {
  if (secs === null || secs === undefined || secs <= 0) return "0m";
  const d = Math.floor(secs / 86400);
  const h = Math.floor((secs % 86400) / 3600);
  const m = Math.floor((secs % 3600) / 60);
  if (d > 0) return `${d}d ${h}h`;
  if (h > 0) return `${h}h${String(m).padStart(2, "0")}m`;
  return `${Math.max(1, m)}m`;
}

function fmtAge(secs, lang = "en") {
  const s = Math.max(0, Math.floor(secs));
  if (lang === "pt") {
    if (s < 60) return `há ${s}s`;
    const m = Math.floor(s / 60);
    if (m < 60) return `há ${m}m`;
    const h = Math.floor(m / 60);
    const rem = String(m % 60).padStart(2, "0");
    return `há ${h}h${rem}m`;
  }
  if (s < 60) return `${s}s ago`;
  const m = Math.floor(s / 60);
  if (m < 60) return `${m}m ago`;
  const h = Math.floor(m / 60);
  const rem = String(m % 60).padStart(2, "0");
  return `${h}h${rem}m ago`;
}

function fmtDecimal(val, lang = "en") {
  const text = String(val);
  return lang === "pt" ? text.replace(".", ",") : text;
}

function fmtFixed(val, digits, lang = "en") {
  const text = Number(val).toFixed(digits);
  return lang === "pt" ? text.replace(".", ",") : text;
}

function fmtResetClock(epoch, lang = "en") {
  if (!epoch) return "—";
  const dt = GLib.DateTime.new_from_unix_local(epoch);
  if (!dt) return "—";
  const h = dt.get_hour();
  const m = String(dt.get_minute()).padStart(2, "0");
  if (lang === "pt") return `${String(h).padStart(2, "0")}:${m}`;
  const h12 = h % 12 || 12;
  const ampm = h >= 12 ? "PM" : "AM";
  return `${h12}:${m} ${ampm}`;
}

function statusKey(status, stale) {
  if (stale) return "stale";
  if (status === "critical" || status === "exhausted") return "crit";
  if (status === "warn") return "warn";
  return "ok";
}

function statusWord(status, stale, lang = "en") {
  return stale ? null : (STRINGS[lang] || STRINGS.en).statusWords[status] || null;
}

function fmtRenewal(win, stale, lang = "en") {
  const t = STRINGS[lang] || STRINGS.en;
  if (!win.resetPassed) return t.resetsIn(fmtCountdown(win.liveSecsLeft));
  return stale ? t.alreadyReset : t.resetting;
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

    this._ignoreLangSetting = false;
    this._syncing = false;
    this.settings = new Settings.AppletSettings(this, metadata.uuid, instanceId);
    this.settings.bind("language", "language", () => this._onLanguageSettingChanged());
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
    this._setupConfigMonitor();

    this._tickId = Mainloop.timeout_add_seconds(30, () => {
      this._renderAll();
      return true;
    });

    this._loadStateAsync();
  }

  _configDir() {
    if (typeof GLib.get_home_dir !== "function") return null;
    return `${GLib.get_home_dir()}/.config/ai-usage-monitor`;
  }

  _lang() {
    const dir = this._configDir();
    const localText = dir ? readTextFileSafe(`${dir}/daemon.local.env`) : null;
    const daemonText = dir ? readTextFileSafe(`${dir}/daemon.env`) : null;
    const hasLegacyFiles = dir
      ? (fileExistsSafe(`${dir}/daemon.env`) || fileExistsSafe(`${dir}/api.token`))
      : false;
    const envLang = typeof GLib.getenv === "function" ? GLib.getenv("AI_USAGE_LANG") : null;
    return resolvePcLang({
      settingLang: this.language === "auto" ? null : this.language,
      envLang,
      localEnvText: localText,
      daemonEnvText: daemonText,
      hasLegacyFiles
    });
  }

  _t() {
    return STRINGS[this._lang()] || STRINGS.en;
  }

  _writePcLanguage(lang) {
    const dir = this._configDir();
    if (!dir) return;
    try {
      const localPath = `${dir}/daemon.local.env`;
      const existing = readTextFileSafe(localPath) || "";
      if (parseEnvLang(existing) === lang) return;
      if (typeof GLib.mkdir_with_parents === "function") GLib.mkdir_with_parents(dir, 0o700);
      if (typeof GLib.file_set_contents === "function") {
        GLib.file_set_contents(localPath, upsertEnvLang(existing, lang));
      }
    } catch (e) {
      global.logWarning(`[ai-usage-monitor] Failed writing daemon.local.env: ${e}`);
    }
  }

  _onLanguageSettingChanged() {
    if (this._ignoreLangSetting) return;
    const chosen = normalizeLang(this.language);
    if (chosen) this._writePcLanguage(chosen);
    this._applyLanguage();
  }

  _setLanguage(lang) {
    const chosen = normalizeLang(lang);
    if (!chosen) return;
    this._writePcLanguage(chosen);
    this._ignoreLangSetting = true;
    try {
      if (this.settings) this.settings.setValue("language", chosen);
      else this.language = chosen;
    } finally {
      this._ignoreLangSetting = false;
    }
    this._applyLanguage();
  }

  _applyLanguage() {
    const t = this._t();
    if (this.pinBtn) this.pinBtn.label = t.pinWindow;
    if (this.syncBtn) this.syncBtn.label = this._syncing ? t.syncing : t.sync;
    if (this.tabButtons) {
      for (const [id, btn] of Object.entries(this.tabButtons)) {
        btn.label = t.tabs[id];
      }
    }
    if (this.syncMenuItem && this.syncMenuItem.label) this.syncMenuItem.label.text = t.menuSync;
    if (this.pinMenuItem && this.pinMenuItem.label) this.pinMenuItem.label.text = t.menuOpenWindow;
    this._renderAll();
  }

  _setupConfigMonitor() {
    const dir = this._configDir();
    if (!dir) return;
    try {
      this._cfgDirFile = Gio.File.new_for_path(dir);
      if (this._cfgDirFile.query_exists(null)) {
        this._cfgMonitor = this._cfgDirFile.monitor_directory(Gio.FileMonitorFlags.NONE, null);
        this._cfgMonitorSig = this._cfgMonitor.connect("changed", (_mon, file, _o, evType) => {
          const name = file && file.get_basename ? file.get_basename() : "";
          if (name !== "daemon.local.env" && name !== "daemon.env") return;
          if (
            evType === Gio.FileMonitorEvent.CHANGED ||
            evType === Gio.FileMonitorEvent.CREATED ||
            evType === Gio.FileMonitorEvent.CHANGES_DONE_HINT ||
            evType === Gio.FileMonitorEvent.MOVED_IN
          ) {
            const fileLang = parseEnvLang(readTextFileSafe(`${dir}/daemon.local.env`)) ||
              parseEnvLang(readTextFileSafe(`${dir}/daemon.env`));
            if (fileLang && this.language !== "auto" && this.language !== fileLang) {
              this._ignoreLangSetting = true;
              try {
                this.settings.setValue("language", fileLang);
              } finally {
                this._ignoreLangSetting = false;
              }
            }
            this._applyLanguage();
          }
        });
      }
    } catch (e) {
      global.logWarning(`[ai-usage-monitor] Config monitor error: ${e}`);
    }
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
    const t = this._t();
    this.syncMenuItem = new PopupMenu.PopupMenuItem(t.menuSync);
    this.syncMenuItem.connect("activate", () => this._triggerDaemonRefresh());
    this._applet_context_menu.addMenuItem(this.syncMenuItem);

    this.pinMenuItem = new PopupMenu.PopupMenuItem(t.menuOpenWindow);
    this.pinMenuItem.connect("activate", () => this._openDetachedWindow());
    this._applet_context_menu.addMenuItem(this.pinMenuItem);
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
        if (!ok) this.footLeft.text = this._t().syncFailed;
      });
    } catch (e) {
      this._setSyncing(false);
      global.logError(`[ai-usage-monitor] sync failed: ${e}`);
    }
  }

  _setSyncing(active) {
    this._syncing = active;
    const t = this._t();
    this.syncBtn.label = active ? t.syncing : t.sync;
    this.syncBtn.reactive = !active;
  }

  _openDetachedWindow() {
    this.menu.close(true);
    const installed = `${GLib.get_home_dir()}/.local/bin/ai-usage-window`;
    if (GLib.file_test(installed, GLib.FileTest.EXISTS)) {
      Util.spawn_async([installed]);
    } else {
      Main.notify("AI Usage Monitor", this._t().windowNotInstalled);
    }
  }

  _buildPopoverShell() {
    const t = this._t();
    const section = new PopupMenu.PopupMenuSection();
    this.popRoot = new St.BoxLayout({ vertical: true, style_class: "aiu-popover" });

    // Minimal Header
    const hdr = new St.BoxLayout({ vertical: false });
    this.hdrTitle = new St.Label({ text: "AI Usage Monitor", style_class: "aiu-header-title", x_expand: true, y_align: Clutter.ActorAlign.CENTER });
    const hRight = new St.BoxLayout({ vertical: false, style: "spacing: 6px;", y_align: Clutter.ActorAlign.CENTER });
    this.syncBtn = new St.Button({ label: t.sync, style_class: "aiu-btn", reactive: true, can_focus: true });
    this.syncBtn.connect("clicked", () => this._triggerDaemonRefresh());
    this.pinBtn = new St.Button({ label: t.pinWindow, style_class: "aiu-btn-accent", reactive: true, can_focus: true });
    this.pinBtn.connect("clicked", () => this._openDetachedWindow());
    hRight.add_child(this.syncBtn);
    hRight.add_child(this.pinBtn);

    hdr.add_child(this.hdrTitle);
    hdr.add_child(hRight);
    this.popRoot.add_child(hdr);

    // Tabs
    const tabsBox = new St.BoxLayout({ vertical: false, style_class: "aiu-tabs" });
    this.tabButtons = {};
    for (const id of ["agora", "tendencia", "sistema"]) {
      const btn = new St.Button({
        label: t.tabs[id],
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
    this.footLeft = new St.Label({ text: t.waitingService, style_class: "aiu-muted", x_expand: true });
    this.footRight = new St.Label({ text: t.legend, style_class: "aiu-muted" });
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
        // This provider failed before the others: the general age does not apply to it
        ownAgeSecs: p.fetchedAt && p.fetchedAt < (snap.fetchedAt || 0) - LAGGING_SECS ? Math.max(0, now - p.fetchedAt) : null,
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
    const t = this._t();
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
              const lbl = w.id === "7d" ? t.window7d : w.id;
              Main.notify("AI Usage Monitor", t.notifyReset(p.shortName, lbl, Math.round(w.remainingPercent)));
            }
          }
        }
        this.prevWindows[winKey] = { resetsAt: w.resetsAt, remainingPercent: w.remainingPercent };

        // 2) Critical (<=15% with time left) or Exhausted (0%) — 1x per cycle
        // A 5h quota running out says nothing new while the week is already spent
        const worthTelling = w.id === "7d" || !p.weekSpent;
        if (worthTelling && (w.paceStatus === "critical" || w.paceStatus === "exhausted")) {
          if (this._claimAlert(`${winKey}:${w.paceStatus}`, w.resetsAt)) {
            const cd = fmtCountdown(w.liveSecsLeft);
            const msg = w.paceStatus === "exhausted"
              ? t.notifyExhausted(p.shortName, w.id, cd)
              : t.notifyCritical(p.shortName, w.id, Math.round(w.remainingPercent), cd);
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
    const t = this._t();

    if (v.providers.length === 0) {
      this.panelBox.add_child(makeIconActor("unknown", 15, COLORS.stale));
      this.panelBox.add_child(new St.Label({
        text: v.state === "auth_expired" ? t.loginNeeded : t.noData,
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
        text: v.state === "auth_expired" ? t.panelLogin : "⊘",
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
    const lang = this._lang();
    const t = this._t();
    if (v.providers.length === 0) {
      this.set_applet_tooltip(`<b>AI Usage Monitor</b>\n${GLib.markup_escape_text(v.errorMessage || t.noDataTooltip, -1)}`, true);
      return;
    }
    const lines = [];
    for (const p of v.providers) {
      lines.push(`<b>${GLib.markup_escape_text(p.shortName, -1)}</b>${p.ownAgeSecs !== null ? ` ${t.readAgo(fmtAge(p.ownAgeSecs, lang))}` : ""}`);
      for (const w of p.windows) {
        const clock = w.id === "5h" ? ` (${fmtResetClock(w.resetsAt, lang)})` : "";
        const word = statusWord(w.paceStatus, p.stale, lang);
        lines.push(`<tt>  ${w.id}: ${Math.round(w.remainingPercent)}%${word ? ` ${word}` : ""} · ${fmtRenewal(w, p.stale, lang).toLowerCase()}${clock}</tt>`);
      }
    }
    if (v.errorMessage) lines.push(`⊘ ${GLib.markup_escape_text(v.errorMessage, -1)}`);
    lines.push(`<tt>${v.stale ? `⊘ ${t.stateWords[v.state]} · ` : ""}${fmtAge(v.ageSecs, lang)}</tt>`);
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
    const t = this._t();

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
      cr.showText(t.noWindowData);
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

    // Label "Ideal pace" near right half of diagonal
    cr.setFontSize(9);
    cr.setSourceRGB(0.58, 0.64, 0.72);
    cr.moveTo(x0 + plotW * 0.66, toY(42));
    cr.showText(t.idealPace);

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
    const lang = this._lang();
    const t = this._t();
    const card = new St.BoxLayout({ vertical: true, style_class: "aiu-provider-block" });

    // Compact provider header with geometric SVG icon
    const ph = new St.BoxLayout({ vertical: false, style: "spacing: 8px;" });
    ph.add_child(makeIconActor(p.iconKind, 18, iconColor(p)));
    ph.add_child(new St.Label({ text: p.shortName, style_class: "aiu-provider-name", x_expand: true, y_align: Clutter.ActorAlign.CENTER }));
    if (p.ownAgeSecs !== null) {
      ph.add_child(new St.Label({ text: t.readAgo(fmtAge(p.ownAgeSecs, lang)), style_class: "aiu-muted", y_align: Clutter.ActorAlign.CENTER }));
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
      const word = statusWord(win.paceStatus, stale, lang);
      if (word) {
        left.add_child(new St.Label({ text: word, style_class: `aiu-status-word aiu-kpi-${wst}`, y_align: Clutter.ActorAlign.CENTER }));
      }

      const rstTxt = fmtRenewal(win, stale, lang);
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
    const lang = this._lang();
    const t = this._t();
    this.bodyBox.destroy_all_children();

    this.footLeft.text = v.stale
      ? `⊘ ${t.stateWords[v.state]}${v.ageSecs ? ` · ${fmtAge(v.ageSecs, lang)}` : ""}`
      : t.updated(fmtAge(v.ageSecs, lang));
    this.footRight.text = this.activeTab === "agora" ? t.legend : "";

    if (this.activeTab === "agora") this._renderTabAgora(v);
    else if (this.activeTab === "tendencia") this._renderTabTendencia(v);
    else this._renderTabSistema(v);
  }

  _addBanner(text, styleClass) {
    const banner = new St.Label({ text, style_class: styleClass });
    banner.clutter_text.line_wrap = true;
    this.bodyBox.add_child(banner);
  }

  // Main view: one card per connected provider
  _renderTabAgora(v) {
    const lang = this._lang();
    const t = this._t();
    if (v.providers.length === 0) {
      this._addBanner(`○ ${v.errorMessage || t.noDataDoctor}`, "aiu-banner-stale");
      return;
    }

    if (v.stale) {
      const what = v.state === "auth_expired" ? t.loginNeeded : t.noNewData;
      // "stale" means the service itself went quiet; its own failures come with a reason
      const hint = v.state === "stale" ? t.serviceStoppedHint : null;
      const why = [v.errorMessage, hint].filter(Boolean).map((txt) => `\n${txt}`).join("");
      this._addBanner(`${t.staleBanner(what, fmtAge(v.ageSecs, lang))}${why}`, "aiu-banner-stale");
    } else {
      const spent = v.providers.filter((p) => !p.stale && p.binding && p.binding.paceStatus === "exhausted");
      if (spent.length > 0) {
        this._addBanner(
          spent.map((p) => t.spentBanner(p.shortName, p.binding.id, fmtCountdown(p.binding.liveSecsLeft))).join("\n"),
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
    const lang = this._lang();
    const t = this._t();
    if (v.providers.length === 0) {
      this.bodyBox.add_child(new St.Label({ text: t.waitingData, style_class: "aiu-banner-stale" }));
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
      text: t.chartTitle(selProv.shortName, this.trendWindowId),
      style_class: "aiu-provider-name",
      x_expand: true
    }));

    const est = selProv.raw ? selProv.raw.estimate : null;
    const statusTxt = selWin
      ? t.vsIdeal(selWin.paceDeltaPercent >= 0 ? "+" : "", Math.round(selWin.paceDeltaPercent))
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
    leg.add_child(new St.Label({ text: t.legObserved, style_class: `aiu-muted aiu-kpi-${stCls}` }));
    leg.add_child(new St.Label({ text: t.legIdeal, style_class: "aiu-muted" }));
    leg.add_child(new St.Label({ text: t.legProjection, style_class: "aiu-muted" }));
    chCard.add_child(leg);
    this.bodyBox.add_child(chCard);

    // Compact summary footer (burn rate / ETA / sustainable / credits)
    const meta = new St.BoxLayout({ vertical: true, style_class: "aiu-card", style: "spacing: 4px;" });
    const rateStr = est && est.burnRatePctPerHour !== null
      ? t.recentPace(fmtDecimal(est.burnRatePctPerHour, lang))
      : t.samplesInCycle(series.length);
    const etaStr = est && est.projectedExhaustionSecs
      ? t.runsOutIn(fmtCountdown(est.projectedExhaustionSecs))
      : "";
    meta.add_child(new St.Label({ text: `${rateStr}${etaStr}`, style_class: "aiu-mono-sm" }));

    const sustStr = est && est.sustainableDailyPct
      ? t.sustainable7d(fmtDecimal(est.sustainableDailyPct, lang))
      : t.sustainable7dNone;
    const credStr = this.showCredits && selProv.raw && selProv.raw.credits && selProv.raw.credits.hasCredits && selProv.raw.credits.balanceNumeric !== null
      ? t.credits(fmtFixed(selProv.raw.credits.balanceNumeric, 2, lang))
      : "";
    meta.add_child(new St.Label({ text: `${sustStr}${credStr}`, style_class: "aiu-muted" }));
    this.bodyBox.add_child(meta);
  }

  _renderTabSistema(v) {
    const lang = this._lang();
    const t = this._t();

    const densCard = new St.BoxLayout({ vertical: true, style_class: "aiu-card" });
    densCard.add_child(new St.Label({ text: t.sysDensity, style_class: "aiu-header-title" }));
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
    provCard.add_child(new St.Label({ text: t.sysProviders, style_class: "aiu-header-title" }));
    const pRow = new St.BoxLayout({ vertical: false, style: "spacing: 6px;" });
    for (const [code, label] of [["all", t.sysAll], ["codex", "Codex"], ["gemini", "Gemini"], ["claude", "Claude"]]) {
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

    const langCard = new St.BoxLayout({ vertical: true, style_class: "aiu-card" });
    langCard.add_child(new St.Label({ text: t.sysLanguage, style_class: "aiu-header-title" }));
    const lRow = new St.BoxLayout({ vertical: false, style: "spacing: 6px;" });
    for (const [code, label] of [["en", "English"], ["pt", "Português"]]) {
      const btn = new St.Button({
        label,
        style_class: lang === code ? "aiu-btn-accent" : "aiu-btn",
        x_expand: true, reactive: true, can_focus: true
      });
      btn.connect("clicked", () => this._setLanguage(code));
      lRow.add_child(btn);
    }
    langCard.add_child(lRow);
    this.bodyBox.add_child(langCard);

    const sysCard = new St.BoxLayout({ vertical: true, style_class: "aiu-card" });
    sysCard.add_child(new St.Label({ text: t.sysService, style_class: "aiu-header-title" }));
    sysCard.add_child(new St.Label({ text: t.sysConnected(v.providers.map((p) => p.shortName).join(", ") || t.sysNone), style_class: "aiu-mono-sm" }));
    sysCard.add_child(new St.Label({ text: t.sysLastRead(t.stateWords[v.state] || t.sysRunning, fmtAge(v.ageSecs, lang)), style_class: "aiu-muted" }));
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
    if (this._cfgMonitor) {
      if (this._cfgMonitorSig) this._cfgMonitor.disconnect(this._cfgMonitorSig);
      this._cfgMonitor.cancel();
      this._cfgMonitor = null;
    }
    if (this.settings) {
      this.settings.finalize();
    }
  }
}

function main(metadata, orientation, panelHeight, instanceId) {
  return new AiUsageMonitorApplet(metadata, orientation, panelHeight, instanceId);
}
