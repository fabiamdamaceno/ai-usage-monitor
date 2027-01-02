// Runs the real applet.js with a minimal stand-in for the Cinnamon API: node --test desktop-cinnamon/tests/applet.test.js
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const test = require("node:test");

const file = path.join(__dirname, "../applet/ai-usage-monitor@local/applet.js");
const source = fs.readFileSync(file, "utf8");

const NOW = 1797700000;
let now = NOW;
let labels = [];
let notes = [];

// Accepts any call or property, for the parts of Cinnamon these tests do not look at
const anything = () => new Proxy(function () {}, {
  get: (_t, key) => (key === Symbol.toPrimitive ? () => "" : anything()),
  apply: () => anything(),
  construct: () => anything()
});

class Box {
  constructor(props) { Object.assign(this, props); }
  add_child() {}
  destroy_all_children() {}
  connect() {}
}
class Label extends Box {
  constructor(props) {
    super(props);
    this.clutter_text = {};
    labels.push(props.text);
  }
}

const imports = {
  ui: {
    applet: { Applet: class {} },
    popupMenu: anything(),
    settings: anything(),
    main: { notify: (_title, text) => notes.push(text) }
  },
  gi: {
    St: { BoxLayout: Box, DrawingArea: Box, Bin: Box, Button: Box, Label },
    Gio: anything(),
    GLib: {
      markup_escape_text: (s) => s,
      DateTime: { new_from_unix_local: () => null },
      FileTest: { EXISTS: 1 }
    },
    Clutter: anything()
  },
  mainloop: anything(),
  misc: { util: anything() },
  byteArray: anything(),
  cairo: anything()
};

const FakeDate = class extends Date { static now() { return now * 1000; } };
const { Applet, ...helpers } = new Function(
  "imports", "global", "Date",
  `${source}; return { Applet: AiUsageMonitorApplet, worstStatus, resolvePcLang, upsertEnvLang, fmtAge, fmtDecimal, fmtFixed };`
)(imports, {}, FakeDate);

function win(id, remainingPercent, paceStatus = "ok", secsLeft = 9000) {
  return { id, remainingPercent, paceStatus, resetsAt: now + secsLeft, timeRemainingPercent: 50, isBinding: false };
}

function payload(windows, extra = {}) {
  const provider = { id: "openai-codex", displayName: "ChatGPT & Codex", buckets: [{ id: "b", windows }], stale: false };
  return {
    snapshot: {
      fetchedAt: now,
      syncState: "fresh",
      errorMessage: extra.errorMessage || null,
      providers: extra.providers || [Object.assign(provider, extra.provider)]
    }
  };
}

function applet(state, lang = "en") {
  now = NOW;
  labels = [];
  notes = [];
  return Object.assign(Object.create(Applet.prototype), {
    payload: state, notifyCritical: true, lastAlertKeys: {}, prevWindows: {},
    panelBox: new Box(), bodyBox: new Box(), density: "M3-Dual", panelProviders: "all",
    language: lang
  });
}

const panel = (state, lang = "en") => { const a = applet(state, lang); a._renderPanel(a._computeEffectiveView()); return labels; };
const body = (state, lang = "en") => { const a = applet(state, lang); a._renderTabAgora(a._computeEffectiveView()); return labels; };

test.beforeEach(() => { now = NOW; });

test("shows both quotas in the panel", () => {
  assert.deepEqual(panel(payload([win("5h", 56), win("7d", 66)])), ["5h 56% · 7d 66%"]);
});

test("a lone weekly quota is never labeled 5h", () => {
  const state = payload([win("7d", 28)]);
  assert.deepEqual(panel(state), ["7d 28%"]);
  assert.ok(!body(state).includes("5h"));
});

test("no quota shows a dash, not 0%", () => {
  assert.deepEqual(panel(payload([])), ["—"]);
});

test("an unknown provider keeps its own name", () => {
  const texts = body(payload([win("5h", 50)], { provider: { id: "xai-grok", displayName: "Grok" } }));
  assert.ok(texts.includes("Grok"));
  assert.ok(!texts.includes("Claude"));
});

test("says why a provider failed, with or without the others", () => {
  const errorMessage = "Claude: login expired or rejected. Run `claude auth login` on your PC";
  assert.ok(body(payload([win("5h", 50)], { errorMessage })).some((t) => t.includes("claude auth login")));
  assert.ok(body(payload([], { errorMessage, providers: [] })).some((t) => t.includes("claude auth login")));
});

function renewFiveHours(weekly, lang = "en") {
  const a = applet(payload([win("5h", 5), weekly]), lang);
  a._checkDesktopAlert();
  notes = [];
  now += 10000;
  a.payload = payload([win("5h", 100, "ok", 18000), weekly]);
  a._checkDesktopAlert();
  return notes;
}

test("announces a renewed 5h quota only when it can be used", () => {
  assert.deepEqual(renewFiveHours(win("7d", 40), "en"), ["Codex · 5h reset (100%)"]);
  assert.deepEqual(renewFiveHours(win("7d", 40), "pt"), ["Codex · 5h renovada (100%)"]);
  assert.deepEqual(renewFiveHours(win("7d", 0, "exhausted"), "en"), []);
});

test("alerts once even when the reset time wobbles around a 5-minute mark", () => {
  const AT_MARK = 9200; // NOW + 9200 is a multiple of 300
  const a = applet(payload([win("5h", 12, "critical", AT_MARK)]));
  a._checkDesktopAlert();
  for (const wobble of [-1, 1, -1]) {
    a.payload = payload([win("5h", 11, "critical", AT_MARK + wobble)]);
    a._checkDesktopAlert();
  }
  assert.equal(notes.length, 1);
  a.payload = payload([win("5h", 10, "critical", AT_MARK + 18000)]);
  a._checkDesktopAlert();
  assert.equal(notes.filter((n) => n.includes("at 10%")).length, 1);
});

test("a spent week silences 5h warnings", () => {
  const a = applet(payload([win("5h", 10, "critical"), win("7d", 0, "exhausted")]));
  a._checkDesktopAlert();
  assert.deepEqual(notes.map((n) => n.split(" · ")[0]), ["Codex (7d) exhausted"]);
});

test("the icon follows the worst quota", () => {
  const worst = (...states) => helpers.worstStatus(states.map((paceStatus) => ({ paceStatus })));
  assert.equal(worst("ok", "critical"), "critical");
  assert.equal(worst("exhausted", "warn"), "exhausted");
  assert.equal(worst("ok", "ok"), "ok");
});

test("says the state in words, not only in color", () => {
  const textsEn = body(payload([win("5h", 10, "critical"), win("7d", 40, "warn")]), "en");
  assert.ok(textsEn.includes("critical") && textsEn.includes("caution"));
  const textsPt = body(payload([win("5h", 10, "critical"), win("7d", 40, "warn")]), "pt");
  assert.ok(textsPt.includes("crítico") && textsPt.includes("atenção"));
});

test("shows the age of the one provider that failed", () => {
  const old = { id: "openai-codex", stale: true, fetchedAt: NOW - 19620, buckets: [{ windows: [win("5h", 80, "ok", -60)] }] };
  const textsEn = body(payload([], { providers: [old] }), "en");
  assert.ok(textsEn.includes("⊘ read 5h27m ago"));
  assert.ok(textsEn.includes("Already reset"));
  const textsPt = body(payload([], { providers: [old] }), "pt");
  assert.ok(textsPt.includes("⊘ lido há 5h27m"));
  assert.ok(textsPt.includes("Já renovou"));
});

test("a failed provider shows its age before turning old, and when all of them fail", () => {
  const provider = (secsAgo) => ({ id: "openai-codex", stale: secsAgo > 600, fetchedAt: NOW - secsAgo, buckets: [{ windows: [win("5h", 80)] }] });
  assert.ok(body(payload([], { providers: [provider(540)] }), "en").includes("⊘ read 9m ago"));
  assert.ok(!body(payload([], { providers: [provider(60)] }), "en").some((t) => t.includes("read")));
  const allFailed = payload([], { providers: [provider(18000)] });
  allFailed.snapshot.syncState = "offline";
  assert.ok(body(allFailed, "en").includes("⊘ read 5h00m ago"));
});

test("a missing login is told in plain words", () => {
  const state = payload([], { providers: [] });
  state.snapshot.syncState = "auth_expired";
  assert.deepEqual(panel(state, "en"), ["Sign in needed"]);
  assert.deepEqual(panel(state, "pt"), ["Falta login"]);
});

test("names every spent provider", () => {
  const spent = (id) => ({ id, stale: false, buckets: [{ windows: [win("5h", 100), Object.assign(win("7d", 0, "exhausted"), { isBinding: true })] }] });
  const banner = body(payload([], { providers: [spent("openai-codex"), spent("anthropic-claude")] })).find((t) => t.includes("■"));
  assert.ok(banner.includes("Codex") && banner.includes("Claude"));
});

test("fresh install defaults to English while legacy install keeps Portuguese", () => {
  assert.equal(helpers.resolvePcLang({ settingLang: null, envLang: null, localEnvText: null, daemonEnvText: null, hasLegacyFiles: false }), "en");
  assert.equal(helpers.resolvePcLang({ settingLang: null, envLang: null, localEnvText: null, daemonEnvText: "PATH=/usr/bin\n", hasLegacyFiles: true }), "pt");
  assert.equal(helpers.resolvePcLang({ settingLang: null, envLang: null, localEnvText: "AI_USAGE_LANG=pt\n", daemonEnvText: "AI_USAGE_LANG=en\n", hasLegacyFiles: true }), "pt");
  assert.equal(helpers.resolvePcLang({ settingLang: "en", envLang: null, localEnvText: "AI_USAGE_LANG=pt\n", daemonEnvText: "AI_USAGE_LANG=pt\n", hasLegacyFiles: true }), "en");
});

test("updates daemon.local.env language without dropping other settings", () => {
  assert.equal(helpers.upsertEnvLang("AI_USAGE_POLL_SECS=60\n", "pt"), "AI_USAGE_POLL_SECS=60\nAI_USAGE_LANG=pt\n");
  assert.equal(helpers.upsertEnvLang("AI_USAGE_POLL_SECS=60\nAI_USAGE_LANG=pt\n", "en"), "AI_USAGE_POLL_SECS=60\nAI_USAGE_LANG=en\n");
});

test("formats ages and decimals according to the chosen language", () => {
  assert.equal(helpers.fmtAge(45, "en"), "45s ago");
  assert.equal(helpers.fmtAge(45, "pt"), "há 45s");
  assert.equal(helpers.fmtDecimal(14.2, "en"), "14.2");
  assert.equal(helpers.fmtDecimal(14.2, "pt"), "14,2");
  assert.equal(helpers.fmtFixed(25, 2, "en"), "25.00");
  assert.equal(helpers.fmtFixed(25, 2, "pt"), "25,00");
});
