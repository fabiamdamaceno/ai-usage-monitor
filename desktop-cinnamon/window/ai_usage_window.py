#!/usr/bin/env python3
"""AI Usage Monitor — Detached Window for Linux desktops.

Shows all connected providers (Codex, Gemini, Claude) with geometric Cairo vector icons and 40-tick high-contrast bars.
Extra details ([EST], credits, burn-down chart) expand on demand via 'Details ▾'.
"""

from __future__ import annotations

import json
import math
import os
import threading
import time
import urllib.request
from pathlib import Path
from typing import Any

import cairo
import gi

gi.require_version("Gtk", "3.0")
from gi.repository import Gdk, Gio, GLib, Gtk  # noqa: E402

CSS = b"""
window, .aiu-bg {
  background-color: #0E1116;
  color: #FFFFFF;
}
.aiu-card {
  background-color: #0B0F15;
  border: 1px solid #4A576B;
  border-radius: 10px;
  padding: 11px 14px;
}
.aiu-title {
  font-size: 15px;
  font-weight: bold;
  color: #FFFFFF;
}
.aiu-prov-name {
  font-size: 13px;
  font-weight: bold;
  color: #FFFFFF;
}
.aiu-gauge-title {
  font-family: "JetBrains Mono", monospace;
  font-size: 12px;
  font-weight: bold;
  color: #C8D3E3;
}
.aiu-kpi {
  font-family: "JetBrains Mono", monospace;
  font-size: 22px;
  font-weight: bold;
}
.aiu-spent {
  font-family: "JetBrains Mono", monospace;
  font-size: 11px;
  font-weight: bold;
  color: #FF6B6B;
}
.aiu-status-word {
  font-size: 12px;
  font-weight: bold;
}
.aiu-ok { color: #42E396; }
.aiu-warn { color: #FFC247; }
.aiu-crit { color: #FF6B6B; }
.aiu-stale { color: #9AA4B2; }
.aiu-reset {
  font-family: "JetBrains Mono", monospace;
  font-size: 11px;
  font-weight: bold;
  color: #CBD5E1;
}
.aiu-mono {
  font-family: "JetBrains Mono", monospace;
  font-size: 11px;
  color: #CBD5E1;
}
.aiu-muted {
  font-family: "JetBrains Mono", monospace;
  font-size: 10px;
  color: #8F9CAE;
}
button.aiu-btn {
  background-image: none;
  background-color: #1F2630;
  border: 1px solid #58677E;
  border-radius: 6px;
  color: #FFFFFF;
  padding: 4px 10px;
  font-family: "JetBrains Mono", monospace;
  font-size: 11px;
  font-weight: bold;
}
button.aiu-btn:hover {
  background-color: #2A3442;
}
button.aiu-btn:focus {
  border: 1px solid #FFFFFF;
  box-shadow: 0 0 0 1px #FFFFFF;
}
button.aiu-btn:checked, button.aiu-btn.aiu-btn-on {
  background-color: #0E1116;
  border: 1px solid #63B3FF;
  color: #63B3FF;
}
"""

COLORS_RGB = {
    "ok": (0.259, 0.890, 0.588),          # #42E396
    "warn": (1.0, 0.761, 0.278),          # #FFC247
    "critical": (1.0, 0.420, 0.420),      # #FF6B6B
    "exhausted": (1.0, 0.420, 0.420),     # #FF6B6B
    "stale": (0.604, 0.643, 0.698),       # #9AA4B2
    "focus": (0.388, 0.702, 1.0),         # #63B3FF
    "track_bg": (0.024, 0.035, 0.055),    # #06090E
    "track_border": (0.345, 0.404, 0.494),# #58677E
    "unlit": (0.200, 0.255, 0.333),       # #334155
    "notch": (0.392, 0.455, 0.545),       # #64748B
}

# All user-facing texts for the Linux window. English is the default; existing pre-i18n installs keep Portuguese.
STRINGS: dict[str, dict[str, Any]] = {
    "en": {
        "status_words": {"warn": "caution", "critical": "critical", "exhausted": "exhausted"},
        "state_words": {
            "stale": "Old data",
            "offline": "No reading",
            "auth_expired": "Sign in needed",
            "unconfigured": "No data",
        },
        "doctor_hint": "In a terminal: ~/.local/bin/ai-usage-daemon doctor",
        "btn_top": "On top",
        "btn_details_closed": "Details ▾",
        "btn_details_open": "Details ▴",
        "btn_sync": "Sync",
        "btn_syncing": "Syncing…",
        "sync_failed": "⊘ Sync failed · is the service running?",
        "est_header": "PACE & CREDITS [EST]",
        "waiting_samples": "Waiting for samples…",
        "waiting_service": "Waiting for service…",
        "legend": "% = left · marker = time left",
        "no_data": "No data",
        "no_data_yet": "Service has not sent data yet.",
        "service_stopped": "The service stopped updating.",
        "no_window_data": "No data for this window",
        "ideal_pace": "Ideal pace",
        "resets_in": "Resets in {cd}",
        "already_reset": "Already reset",
        "resetting": "Resetting…",
        "updated": "Updated {age}",
        "read_ago": "⊘ read {age}",
        "spent_banner": "■ {name} ({wid}) exhausted · resets in {cd}",
        "spoken_left": "{pct} left",
        "old_data": "old data",
        "collecting_samples": "collecting samples [EST]",
        "sust": "sust. ~{val}%/d",
        "credits": "credits {val}",
    },
    "pt": {
        "status_words": {"warn": "atenção", "critical": "crítico", "exhausted": "esgotado"},
        "state_words": {
            "stale": "Desatualizado",
            "offline": "Sem leitura",
            "auth_expired": "Falta login",
            "unconfigured": "Sem dados",
        },
        "doctor_hint": "No terminal: ~/.local/bin/ai-usage-daemon doctor",
        "btn_top": "Topo",
        "btn_details_closed": "Detalhes ▾",
        "btn_details_open": "Detalhes ▴",
        "btn_sync": "Sync",
        "btn_syncing": "Lendo…",
        "sync_failed": "⊘ Sync falhou · o serviço está rodando?",
        "est_header": "RITMO & CRÉDITOS [EST]",
        "waiting_samples": "Aguardando amostras...",
        "waiting_service": "Aguardando o serviço…",
        "legend": "% = o que resta · traço = tempo que falta",
        "no_data": "Sem dados",
        "no_data_yet": "O serviço ainda não enviou dados.",
        "service_stopped": "O serviço parou de atualizar.",
        "no_window_data": "Sem dados para esta janela",
        "ideal_pace": "Ritmo ideal",
        "resets_in": "Renova em {cd}",
        "already_reset": "Já renovou",
        "resetting": "Renovando…",
        "updated": "Atualizado {age}",
        "read_ago": "⊘ lido {age}",
        "spent_banner": "■ {name} ({wid}) esgotado · renova em {cd}",
        "spoken_left": "restam {pct}",
        "old_data": "dado antigo",
        "collecting_samples": "coletando amostras [EST]",
        "sust": "sust. ~{val}%/d",
        "credits": "créditos {val}",
    },
}

# A provider read this long before the others has failed since then, even if it is not old yet
LAGGING_SECS = 120


def normalize_lang(raw: str | None) -> str | None:
    if not raw:
        return None
    v = raw.strip().lower()
    if v in ("pt", "pt-br", "pt_br", "pt-pt", "pt_pt", "portuguese", "português"):
        return "pt"
    if v in ("en", "en-us", "en_us", "en-gb", "en_gb", "english"):
        return "en"
    return None


def _read_env_lang(path: Path) -> str | None:
    if not path.is_file():
        return None
    found = None
    try:
        for raw_line in path.read_text(encoding="utf-8").splitlines():
            line = raw_line.strip()
            if not line or line.startswith(("#", ";")) or "=" not in line:
                continue
            key, val = line.split("=", 1)
            if key.strip() != "AI_USAGE_LANG":
                continue
            val = val.strip()
            if len(val) >= 2 and val[0] == val[-1] and val[0] in ("'", '"'):
                val = val[1:-1]
            parsed = normalize_lang(val)
            if parsed:
                found = parsed
    except OSError:
        return None
    return found


def detect_lang(config_dir: Path | None = None, env_lang: str | None = None) -> str:
    """Explicit env var > daemon.local.env > daemon.env > legacy install (pt) > fresh install (en)."""
    cfg = config_dir if config_dir is not None else (Path.home() / ".config" / "ai-usage-monitor")
    explicit = normalize_lang(os.environ.get("AI_USAGE_LANG") if env_lang is None else env_lang)
    if explicit:
        return explicit
    for name in ("daemon.local.env", "daemon.env"):
        from_file = _read_env_lang(cfg / name)
        if from_file:
            return from_file
    if (cfg / "daemon.env").exists() or (cfg / "api.token").exists():
        return "pt"
    return "en"


def round_rect(cr: Any, x: float, y: float, w: float, h: float, r: float) -> None:
    rad = min(r, w / 2.0, h / 2.0)
    cr.new_sub_path()
    cr.arc(x + w - rad, y + rad, rad, -math.pi / 2, 0)
    cr.arc(x + w - rad, y + h - rad, rad, 0, math.pi / 2)
    cr.arc(x + rad, y + h - rad, rad, math.pi / 2, math.pi)
    cr.arc(x + rad, y + rad, rad, math.pi, 1.5 * math.pi)
    cr.close_path()


def fmt_pct(value: float) -> str:
    """Rounds halves up, like the applet and the phone; Python's round() would turn 62.5 into 62."""
    return f"{math.floor(value + 0.5)}%"


def fmt_decimal(value: float, lang: str = "en", fixed: int | None = None) -> str:
    text = f"{value:.{fixed}f}" if fixed is not None else str(value)
    return text.replace(".", ",") if lang == "pt" else text


def fmt_renewal(secs_left: int, stale: bool, lang: str = "en") -> str:
    t = STRINGS[lang]
    if secs_left > 0:
        return t["resets_in"].format(cd=fmt_countdown(secs_left))
    return t["already_reset"] if stale else t["resetting"]


def worst_status(windows: list[dict[str, Any]]) -> str:
    """The most serious state, so the icon never looks fine while one quota is running out."""
    found = {w.get("paceStatus") for w in windows}
    return next((s for s in ("exhausted", "critical", "warn") if s in found), "ok")


def provider_short_name(pid: str, display_name: str = "") -> str:
    k = (pid or "").lower()
    if "codex" in k or "openai" in k:
        return "Codex"
    if "gemini" in k or "antigravity" in k:
        return "Gemini"
    if "claude" in k or "anthropic" in k:
        return "Claude"
    return display_name or pid


def provider_icon_kind(pid: str) -> str:
    k = (pid or "").lower()
    if "codex" in k or "openai" in k:
        return "codex"
    if "gemini" in k or "antigravity" in k:
        return "gemini"
    if "claude" in k or "anthropic" in k:
        return "claude"
    return "unknown"


def fmt_countdown(secs: int) -> str:
    if secs <= 0:
        return "0m"
    d, rem = divmod(secs, 86400)
    h, rem = divmod(rem, 3600)
    m = rem // 60
    if d > 0:
        return f"{d}d {h}h"
    if h > 0:
        return f"{h}h{m:02d}m"
    return f"{max(1, m)}m"


def fmt_age(secs: int, lang: str = "en") -> str:
    s = max(0, secs)
    if lang == "pt":
        if s < 60:
            return f"há {s}s"
        m = s // 60
        if m < 60:
            return f"há {m}m"
        return f"há {m // 60}h{m % 60:02d}m"
    if s < 60:
        return f"{s}s ago"
    m = s // 60
    if m < 60:
        return f"{m}m ago"
    return f"{m // 60}h{m % 60:02d}m ago"


def state_file_path() -> Path:
    xdg = os.environ.get("XDG_RUNTIME_DIR")
    if xdg:
        return Path(xdg) / "ai-usage-monitor" / "state.json"
    return Path.home() / ".cache" / "ai-usage-monitor" / "state.json"


def read_api_token() -> str:
    tok_path = Path.home() / ".config" / "ai-usage-monitor" / "api.token"
    if tok_path.exists():
        return tok_path.read_text(encoding="utf-8").strip()
    return ""


class ProviderIconWidget(Gtk.DrawingArea):
    """Crisp Cairo vector icon (Codex hexagon, Gemini 4-point star, Claude 12-ray sunburst)."""

    def __init__(self, kind: str, size: int = 18, rgb: tuple[float, float, float] = COLORS_RGB["ok"]) -> None:
        super().__init__()
        self.kind = kind
        self.rgb = rgb
        self.set_size_request(size, size)
        self.connect("draw", self._on_draw)

    def _on_draw(self, _widget: Gtk.Widget, cr: Any) -> bool:
        w = self.get_allocated_width()
        h = self.get_allocated_height()
        s = min(w, h) / 20.0
        cr.save()
        cr.translate((w - 20.0 * s) / 2.0, (h - 20.0 * s) / 2.0)
        cr.scale(s, s)
        cr.set_source_rgb(*self.rgb)

        if self.kind == "codex":
            cr.set_line_width(1.8)
            cr.set_line_join(cairo.LINE_JOIN_ROUND)
            cr.set_line_cap(cairo.LINE_CAP_ROUND)
            cr.move_to(10, 2)
            cr.line_to(17, 6)
            cr.line_to(17, 14)
            cr.line_to(10, 18)
            cr.line_to(3, 14)
            cr.line_to(3, 6)
            cr.close_path()
            cr.stroke()
            cr.move_to(7.2, 7.8)
            cr.line_to(9.8, 10.0)
            cr.line_to(7.2, 12.2)
            cr.stroke()
            cr.move_to(10.8, 12.2)
            cr.line_to(13.4, 12.2)
            cr.stroke()
        elif self.kind == "gemini":
            cr.move_to(10, 1.8)
            cr.curve_to(10.5, 6.4, 13.6, 9.5, 18.2, 10)
            cr.curve_to(13.6, 10.5, 10.5, 13.6, 10, 18.2)
            cr.curve_to(9.5, 13.6, 6.4, 10.5, 1.8, 10)
            cr.curve_to(6.4, 9.5, 9.5, 6.4, 10, 1.8)
            cr.close_path()
            cr.fill()
        elif self.kind == "unknown":
            cr.set_line_width(1.8)
            cr.arc(10, 10, 7, 0, math.pi * 2)
            cr.stroke()
            cr.arc(10, 10, 1.8, 0, math.pi * 2)
            cr.fill()
        else:
            cr.set_line_cap(cairo.LINE_CAP_ROUND)
            rays = [
                (12.12, 9.55, 17.83, 8.33, 1.6),
                (12.53, 10.83, 16.03, 11.96, 1.2),
                (11.45, 11.61, 15.35, 15.94, 1.6),
                (10.56, 12.61, 11.32, 16.19, 1.2),
                (9.33, 12.06, 7.53, 17.61, 1.6),
                (8.02, 11.78, 5.29, 14.24, 1.2),
                (7.88, 10.45, 2.17, 11.67, 1.6),
                (7.47, 9.17, 3.97, 8.04, 1.2),
                (8.55, 8.39, 4.65, 4.06, 1.6),
                (9.44, 7.39, 8.68, 3.81, 1.2),
                (10.67, 7.94, 12.48, 2.39, 1.6),
                (11.98, 8.22, 14.71, 5.76, 1.2),
            ]
            for x1, y1, x2, y2, lw in rays:
                cr.set_line_width(lw)
                cr.move_to(x1, y1)
                cr.line_to(x2, y2)
                cr.stroke()
            cr.arc(10, 10, 1.85, 0, math.pi * 2)
            cr.fill()
        cr.restore()
        return False


class TickBar40Widget(Gtk.DrawingArea):
    """High-contrast 40-tick gauge (2.5% per tick · 2 ticks = 5%)."""

    def __init__(self, rem: float, time_rem: float | None, status: str, stale: bool) -> None:
        super().__init__()
        self.set_size_request(-1, 26)
        self.remaining_pct = max(0.0, min(100.0, rem))
        self.time_remaining_pct = time_rem
        self.status = status
        self.stale = stale
        self.connect("draw", self._on_draw)

    def _on_draw(self, _widget: Gtk.Widget, cr: Any) -> bool:
        w = self.get_allocated_width()
        h = self.get_allocated_height()
        ticks = 40
        lit = round(ticks * (self.remaining_pct / 100.0))
        col = COLORS_RGB["stale"] if self.stale else COLORS_RGB.get(self.status, COLORS_RGB["ok"])

        round_rect(cr, 0.5, 0.5, w - 1, h - 1, 6.0)
        cr.set_source_rgb(*COLORS_RGB["track_bg"])
        cr.fill_preserve()
        cr.set_source_rgb(*COLORS_RGB["track_border"])
        cr.set_line_width(1.2)
        cr.stroke()

        pad_x = 7.0
        usable_w = max(40.0, w - pad_x * 2)
        step = usable_w / ticks
        tick_w = max(3.0, math.floor(step - 2.6))
        tick_y = 5.5
        tick_h = h - 11.0

        for i in range(ticks):
            tx = pad_x + i * step + (step - tick_w) / 2.0
            if i > 0 and i % 10 == 0:
                cr.set_source_rgb(*COLORS_RGB["notch"])
                cr.rectangle(pad_x + i * step - 0.75, 1.0, 1.5, 2.5)
                cr.fill()
            cr.set_source_rgb(*(col if i < lit else COLORS_RGB["unlit"]))
            round_rect(cr, tx, tick_y, tick_w, tick_h, 1.5)
            cr.fill()

        if not self.stale and self.time_remaining_pct is not None:
            frac = max(0.02, min(0.98, self.time_remaining_pct / 100.0))
            nx = pad_x + usable_w * frac
            cr.set_source_rgba(0.024, 0.035, 0.055, 0.88)
            cr.rectangle(nx - 2.5, 1.5, 5.0, h - 3.0)
            cr.fill()
            cr.set_source_rgb(1.0, 1.0, 1.0)
            round_rect(cr, nx - 1.25, 1.5, 2.5, h - 3.0, 1.0)
            cr.fill()
        return False


class BurnDownChartWidget(Gtk.DrawingArea):
    """SRE Burn-down Line Chart: Fixed Y (0-100%), X (Start->Reset), Steady-Burn Diagonal + [EST] Projection."""

    def __init__(self, lang: str = "en") -> None:
        super().__init__()
        self.set_size_request(-1, 165)
        self.prov: dict[str, Any] | None = None
        self.win: dict[str, Any] | None = None
        self.series: list[dict[str, Any]] = []
        self.stale: bool = True
        self.lang: str = lang
        self.connect("draw", self._on_draw)

    def update_chart(
        self,
        prov: dict[str, Any] | None,
        win: dict[str, Any] | None,
        series: list[dict[str, Any]],
        stale: bool,
        lang: str,
    ) -> None:
        self.prov = prov
        self.win = win
        self.series = series
        self.stale = stale
        self.lang = lang
        self.queue_draw()

    def _on_draw(self, _widget: Gtk.Widget, cr: Any) -> bool:
        w = self.get_allocated_width()
        h = self.get_allocated_height()
        now = int(time.time())
        t = STRINGS[self.lang]

        round_rect(cr, 0.5, 0.5, w - 1, h - 1, 8.0)
        cr.set_source_rgb(*COLORS_RGB["track_bg"])
        cr.fill_preserve()
        cr.set_source_rgb(0.204, 0.239, 0.294)
        cr.set_line_width(1.0)
        cr.stroke()

        pad_l, pad_r, pad_t, pad_b = 38.0, 14.0, 16.0, 26.0
        plot_w = max(40.0, w - pad_l - pad_r)
        plot_h = max(40.0, h - pad_t - pad_b)
        x0, y0 = pad_l, pad_t
        x1, y1 = pad_l + plot_w, pad_t + plot_h

        def to_y(pct: float) -> float:
            return y0 + plot_h * (1.0 - max(0.0, min(100.0, pct)) / 100.0)

        cr.select_font_face("JetBrains Mono", cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_NORMAL)
        cr.set_font_size(10)
        for pct, show_lbl, dashed, alpha in (
            (100, True, False, 1.0),
            (75, False, True, 0.55),
            (50, True, True, 0.9),
            (25, False, True, 0.55),
            (0, True, False, 1.0),
        ):
            gy = round(to_y(pct)) + 0.5
            cr.save()
            if dashed:
                cr.set_dash([3.0, 3.0] if show_lbl else [2.0, 4.0], 0)
            cr.set_line_width(1.0)
            cr.set_source_rgba(
                0.28 if pct == 0 else 0.17,
                0.34 if pct == 0 else 0.22,
                0.43 if pct == 0 else 0.30,
                alpha,
            )
            cr.move_to(x0, gy)
            cr.line_to(x1, gy)
            cr.stroke()
            cr.restore()

            if show_lbl:
                lbl = f"{pct}%"
                ext = cr.text_extents(lbl)
                cr.set_source_rgb(0.561, 0.612, 0.682)
                cr.move_to(x0 - ext.width - 6, gy + 3.5)
                cr.show_text(lbl)

        if not self.win:
            cr.set_source_rgb(0.561, 0.612, 0.682)
            cr.move_to(x0 + 12, y0 + plot_h / 2)
            cr.show_text(t["no_window_data"])
            return False

        dur_secs = max(60, int(self.win.get("durationMins", 300)) * 60)
        cycle_end = int(self.win.get("resetsAt", now + dur_secs))
        cycle_start = cycle_end - dur_secs

        def to_x(ts: float) -> float:
            return x0 + plot_w * max(0.0, min(1.0, (ts - cycle_start) / dur_secs))

        # Steady-Burn Ideal Diagonal
        cr.save()
        cr.set_dash([5.0, 4.0], 0)
        cr.set_line_width(1.4)
        cr.set_source_rgb(0.45, 0.52, 0.62)
        cr.move_to(x0, to_y(100.0))
        cr.line_to(x1, to_y(0.0))
        cr.stroke()
        cr.restore()

        cr.set_font_size(9)
        cr.set_source_rgb(0.58, 0.64, 0.72)
        cr.move_to(x0 + plot_w * 0.66, to_y(42.0))
        cr.show_text(t["ideal_pace"])

        rem_now = float(self.win.get("remainingPercent", 0.0))
        now_x = to_x(now)
        now_y = to_y(rem_now)

        cr.save()
        cr.set_dash([2.0, 3.0], 0)
        cr.set_line_width(1.0)
        cr.set_source_rgb(0.20, 0.255, 0.333)
        cr.move_to(now_x, y0)
        cr.line_to(now_x, y1)
        cr.stroke()
        cr.restore()

        pts = [
            (float(p["fetchedAt"]), float(p["remainingPercent"]))
            for p in self.series
            if cycle_start <= int(p.get("fetchedAt", 0)) <= cycle_end
        ]
        if not pts or (now - pts[-1][0]) > 20:
            pts.append((float(min(now, cycle_end)), rem_now))

        st = self.win.get("paceStatus", "ok")
        col = COLORS_RGB["stale"] if self.stale else COLORS_RGB.get(st, COLORS_RGB["ok"])

        if len(pts) >= 2:
            cr.save()
            cr.move_to(to_x(pts[0][0]), y1)
            for ts, rv in pts:
                cr.line_to(to_x(ts), to_y(rv))
            cr.line_to(to_x(pts[-1][0]), y1)
            cr.close_path()
            cr.set_source_rgba(col[0], col[1], col[2], 0.16)
            cr.fill()
            cr.restore()

            cr.save()
            cr.set_source_rgb(*col)
            cr.set_line_width(2.4)
            cr.set_line_cap(cairo.LINE_CAP_ROUND)
            cr.set_line_join(cairo.LINE_JOIN_ROUND)
            cr.move_to(to_x(pts[0][0]), to_y(pts[0][1]))
            for ts, rv in pts[1:]:
                cr.line_to(to_x(ts), to_y(rv))
            cr.stroke()
            cr.restore()

        # Projection [EST]
        est = self.prov.get("estimate") if self.prov else None
        burn_hr = None
        if self.win.get("id") == "5h" and est and est.get("burnRatePctPerHour") and est["burnRatePctPerHour"] > 0.1:
            burn_hr = float(est["burnRatePctPerHour"])
        elif len(pts) >= 2:
            dt_hrs = (pts[-1][0] - pts[0][0]) / 3600.0
            drop = pts[0][1] - pts[-1][1]
            if dt_hrs >= 0.15 and drop > 0.5:
                burn_hr = drop / dt_hrs

        if not self.stale and burn_hr and burn_hr > 0.1 and rem_now > 0 and now < cycle_end:
            secs_to_zero = (rem_now / burn_hr) * 3600.0
            exhaust_ts = now + secs_to_zero
            cr.save()
            cr.set_dash([4.0, 4.0], 0)
            cr.set_line_width(2.0)
            if exhaust_ts < cycle_end:
                ex_x = to_x(exhaust_ts)
                cr.set_source_rgb(*COLORS_RGB["critical"])
                cr.move_to(now_x, now_y)
                cr.line_to(ex_x, to_y(0.0))
                cr.stroke()
                cr.restore()
                cr.set_source_rgb(*COLORS_RGB["critical"])
                cr.arc(ex_x, to_y(0.0), 4.0, 0, math.pi * 2)
                cr.fill()
            else:
                rem_at_rst = max(0.0, rem_now - burn_hr * ((cycle_end - now) / 3600.0))
                cr.set_source_rgb(*COLORS_RGB["focus"])
                cr.move_to(now_x, now_y)
                cr.line_to(x1, to_y(rem_at_rst))
                cr.stroke()
                cr.restore()

        cr.set_source_rgb(*COLORS_RGB["track_bg"])
        cr.arc(now_x, now_y, 6.2, 0, math.pi * 2)
        cr.fill()
        cr.set_source_rgb(*col)
        cr.arc(now_x, now_y, 4.4, 0, math.pi * 2)
        cr.fill()

        now_tag = fmt_pct(rem_now)
        cr.select_font_face("JetBrains Mono", cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_BOLD)
        cr.set_font_size(10)
        t_ext = cr.text_extents(now_tag)
        tag_x = max(x0 + 4, min(x1 - t_ext.width - 4, now_x - t_ext.width / 2))
        tag_y = now_y - 10 if now_y > y0 + 20 else now_y + 17
        cr.set_source_rgb(*col)
        cr.move_to(tag_x, tag_y)
        cr.show_text(now_tag)

        is_weekly = self.win.get("id") == "7d" or int(self.win.get("durationMins", 300)) >= 1440
        steps = 7 if is_weekly else 5
        unit = "d" if is_weekly else "h"
        cr.select_font_face("JetBrains Mono", cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_NORMAL)
        cr.set_font_size(9.5)
        for i in range(steps + 1):
            tx = round(x0 + (plot_w * i) / steps) + 0.5
            cr.set_line_width(1.1)
            cr.set_source_rgb(0.392, 0.455, 0.545)
            cr.move_to(tx, y1)
            cr.line_to(tx, y1 + 4.5)
            cr.stroke()

            lbl = f"{i}{unit}"
            ext = cr.text_extents(lbl)
            lx = x0 if i == 0 else (x1 - ext.width if i == steps else tx - ext.width / 2)
            cr.set_source_rgb(0.561, 0.612, 0.682)
            cr.move_to(lx, h - 6)
            cr.show_text(lbl)
        return False


def usable_screen_height() -> int:
    display = Gdk.Display.get_default()
    monitor = display.get_primary_monitor() or display.get_monitor(0)
    # Some displays report no size at all
    return (monitor.get_workarea().height if monitor else 0) or 768


class AiUsageWindow(Gtk.Window):
    def __init__(self) -> None:
        super().__init__(title="AI Usage Monitor")
        self.set_default_size(460, -1)
        self._fitted_to: tuple | None = None
        self.set_border_width(14)
        for icon_candidate in (
            Path.home() / ".local/share/cinnamon/applets/ai-usage-monitor@local/icon.png",
            Path(__file__).resolve().parent.parent / "icons/app-icon.png",
        ):
            if icon_candidate.exists():
                try:
                    self.set_icon_from_file(str(icon_candidate))
                    break
                except Exception:
                    pass
        self.api_base = os.environ.get("AI_USAGE_API_URL", "http://127.0.0.1:8787")
        self.lang = detect_lang()
        self._syncing = False
        self.trend_prov_kind = "codex"
        self.trend_win_id = "5h"
        self.payload: dict[str, Any] | None = None

        provider = Gtk.CssProvider()
        provider.load_from_data(CSS)
        Gtk.StyleContext.add_provider_for_screen(
            Gdk.Screen.get_default(), provider, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION
        )

        t = STRINGS[self.lang]
        root = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10)
        self.add(root)

        # Minimal Header
        hdr = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        lbl_title = Gtk.Label(label="AI Usage Monitor", xalign=0)
        lbl_title.get_style_context().add_class("aiu-title")
        hdr.pack_start(lbl_title, True, True, 0)

        self.btn_top = Gtk.ToggleButton(label=t["btn_top"])
        self.btn_top.get_style_context().add_class("aiu-btn")
        self.btn_top.connect("toggled", lambda b: self.set_keep_above(b.get_active()))
        hdr.pack_start(self.btn_top, False, False, 0)

        self.btn_details = Gtk.ToggleButton(label=t["btn_details_closed"])
        self.btn_details.get_style_context().add_class("aiu-btn")
        self.btn_details.connect("toggled", self._on_toggle_details)
        hdr.pack_start(self.btn_details, False, False, 0)

        self.btn_sync = Gtk.Button(label=t["btn_sync"])
        self.btn_sync.get_style_context().add_class("aiu-btn")
        self.btn_sync.connect("clicked", lambda _b: self._trigger_refresh())
        hdr.pack_start(self.btn_sync, False, False, 0)
        root.pack_start(hdr, False, False, 0)

        # Dynamic Multi-Provider Container (Codex, Gemini, Claude)
        self.providers_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10)
        # Grows with its content and scrolls when the screen is too short for the details
        body = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10)
        body.pack_start(self.providers_box, False, False, 0)
        scroll = Gtk.ScrolledWindow()
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        scroll.set_propagate_natural_height(True)
        # What is left after the title bar, the header, the footer and the margins
        scroll.set_max_content_height(max(300, usable_screen_height() - 185))
        self.scroll = scroll
        scroll.add(body)
        root.pack_start(scroll, True, True, 0)

        # Collapsible On-Demand Details
        self.details_box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10)
        self.details_box.set_no_show_all(True)
        self.details_box.hide()

        est_card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=4)
        est_card.get_style_context().add_class("aiu-card")
        self.lbl_eh = Gtk.Label(label=t["est_header"], xalign=0)
        self.lbl_eh.get_style_context().add_class("aiu-muted")
        self.lbl_est = Gtk.Label(label=t["waiting_samples"], xalign=0)
        self.lbl_est.set_line_wrap(True)
        self.lbl_est.get_style_context().add_class("aiu-mono")
        est_card.pack_start(self.lbl_eh, False, False, 0)
        est_card.pack_start(self.lbl_est, False, False, 0)
        self.details_box.pack_start(est_card, False, False, 0)

        hist_card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
        hist_card.get_style_context().add_class("aiu-card")
        h_top = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        self.lbl_chart = Gtk.Label(xalign=0)
        self.lbl_chart.get_style_context().add_class("aiu-gauge-title")
        h_top.pack_start(self.lbl_chart, True, True, 0)
        self.trend_buttons: dict[str, Gtk.Button] = {}
        for kind, lbl in (("codex", "Codex"), ("gemini", "Gemini"), ("claude", "Claude")):
            b = Gtk.Button(label=lbl)
            b.get_style_context().add_class("aiu-btn")
            b.connect("clicked", self._on_select_trend_prov, kind)
            self.trend_buttons[kind] = b
            h_top.pack_start(b, False, False, 0)
        for wid in ("5h", "7d"):
            b = Gtk.Button(label=wid)
            b.get_style_context().add_class("aiu-btn")
            b.connect("clicked", self._on_select_trend_win, wid)
            self.trend_buttons[wid] = b
            h_top.pack_start(b, False, False, 0)
        hist_card.pack_start(h_top, False, False, 0)

        self.chart = BurnDownChartWidget(self.lang)
        hist_card.pack_start(self.chart, True, True, 0)
        self.details_box.pack_start(hist_card, True, True, 0)
        body.pack_start(self.details_box, True, True, 0)

        # Minimal Footer
        foot = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
        self.lbl_status = Gtk.Label(label=t["waiting_service"], xalign=0)
        self.lbl_status.get_style_context().add_class("aiu-muted")
        self.lbl_leg = Gtk.Label(label=t["legend"], xalign=1)
        self.lbl_leg.get_style_context().add_class("aiu-muted")
        foot.pack_start(self.lbl_status, True, True, 0)
        foot.pack_start(self.lbl_leg, False, False, 0)
        root.pack_start(foot, False, False, 0)

        self._setup_monitor()
        self._load_state()
        GLib.timeout_add_seconds(30, self._on_tick)

    def _sync_static_labels(self) -> None:
        t = STRINGS[self.lang]
        self.btn_top.set_label(t["btn_top"])
        self.btn_details.set_label(t["btn_details_open"] if self.btn_details.get_active() else t["btn_details_closed"])
        self.btn_sync.set_label(t["btn_syncing"] if self._syncing else t["btn_sync"])
        self.lbl_eh.set_text(t["est_header"])
        self.lbl_leg.set_text(t["legend"])

    def _refresh_lang(self) -> None:
        new_lang = detect_lang()
        if new_lang != self.lang:
            self.lang = new_lang
            self._sync_static_labels()

    def _on_toggle_details(self, btn: Gtk.ToggleButton) -> None:
        t = STRINGS[self.lang]
        if btn.get_active():
            btn.set_label(t["btn_details_open"])
            self.details_box.set_no_show_all(False)
            self.details_box.show_all()
            # On a short screen they open below the fold; wait for the new height before going there
            GLib.timeout_add(200, self._scroll_to_details)
        else:
            btn.set_label(t["btn_details_closed"])
            self.details_box.hide()
            self.details_box.set_no_show_all(True)
        self._render()

    def _scroll_to_details(self) -> bool:
        position = self.scroll.get_vadjustment()
        position.set_value(position.get_upper())
        return False

    def _fit_height(self) -> None:
        """Follows the content only when its blocks change, so a size chosen by the person stays."""
        blocks = (len(self.providers_box.get_children()), self.btn_details.get_active())
        if blocks != self._fitted_to:
            self._fitted_to = blocks
            GLib.idle_add(self._resize_to_content)

    def _resize_to_content(self) -> bool:
        # Measured from the content: the window's own height may include a title bar resize() leaves out
        content = self.get_child().get_preferred_height()[1]
        self.resize(self.get_size()[0], content + 2 * self.get_border_width())
        return False

    def _on_select_trend_prov(self, _btn: Gtk.Button, kind: str) -> None:
        self.trend_prov_kind = kind
        self._render()

    def _on_select_trend_win(self, _btn: Gtk.Button, wid: str) -> None:
        self.trend_win_id = wid
        self._render()

    def _setup_monitor(self) -> None:
        self._gfile = Gio.File.new_for_path(str(state_file_path()))
        self._monitor = self._gfile.monitor_file(Gio.FileMonitorFlags.NONE, None)
        self._monitor.connect("changed", lambda *_args: self._load_state())

        cfg_dir = Path.home() / ".config" / "ai-usage-monitor"
        if cfg_dir.exists():
            self._cfg_dir = Gio.File.new_for_path(str(cfg_dir))
            self._cfg_monitor = self._cfg_dir.monitor_directory(Gio.FileMonitorFlags.NONE, None)
            self._cfg_monitor.connect("changed", self._on_config_changed)

    def _on_config_changed(self, _mon: Any, gfile: Any, _other: Any, _ev: Any) -> None:
        name = gfile.get_basename() if gfile else ""
        if name in ("daemon.local.env", "daemon.env"):
            self._refresh_lang()
            self._render()

    def _on_tick(self) -> bool:
        self._refresh_lang()
        self._render()
        return True

    def _on_refresh_done(self, ok: bool) -> bool:
        self._syncing = False
        t = STRINGS[self.lang]
        self.btn_sync.set_label(t["btn_sync"])
        self.btn_sync.set_sensitive(True)
        if not ok:
            self.lbl_status.set_text(t["sync_failed"])
        return False

    def _trigger_refresh(self) -> None:
        self._syncing = True
        self.btn_sync.set_label(STRINGS[self.lang]["btn_syncing"])
        self.btn_sync.set_sensitive(False)

        def worker() -> None:
            try:
                req = urllib.request.Request(
                    f"{self.api_base}/v1/refresh",
                    method="POST",
                    headers={"Authorization": f"Bearer {read_api_token()}"},
                )
                urllib.request.urlopen(req, timeout=25).close()
                ok = True
            except Exception:
                ok = False
            GLib.idle_add(self._on_refresh_done, ok)
        threading.Thread(target=worker, daemon=True).start()

    def _load_state(self) -> None:
        self._refresh_lang()
        p = state_file_path()
        if not p.exists():
            self.payload = None
            self._render()
            return
        try:
            self.payload = json.loads(p.read_text(encoding="utf-8"))
        except Exception:
            return
        self._render()

    def _status_cls(self, status: str, stale: bool) -> str:
        if stale:
            return "aiu-stale"
        if status in ("critical", "exhausted"):
            return "aiu-crit"
        if status == "warn":
            return "aiu-warn"
        return "aiu-ok"

    def _add_notice(self, text: str, css_class: str = "aiu-mono") -> None:
        label = Gtk.Label(label=text, xalign=0)
        label.set_line_wrap(True)
        label.get_style_context().add_class(css_class)
        self.providers_box.pack_start(label, False, False, 0)

    def _render(self) -> None:
        t = STRINGS[self.lang]
        for child in list(self.providers_box.get_children()):
            self.providers_box.remove(child)

        if not self.payload or not self.payload.get("snapshot"):
            self.lbl_status.set_text(f"⊘ {t['no_data']}")
            self._add_notice(f"○ {t['no_data_yet']} {t['doctor_hint']}")
            self.providers_box.show_all()
            self._fit_height()
            return
        snap = self.payload["snapshot"]
        now = int(time.time())
        age = max(0, now - int(snap.get("fetchedAt", 0)))
        state = snap.get("syncState", "offline")
        if state in ("fresh", "aging") and age > 600:
            state = "stale"
        stale = state in ("stale", "offline", "auth_expired", "unconfigured")

        self.lbl_status.set_text(
            f"⊘ {t['state_words'].get(state, state)} · {fmt_age(age, self.lang)}"
            if stale
            else t["updated"].format(age=fmt_age(age, self.lang))
        )

        providers = snap.get("providers", [])
        est_lines = []

        # Why something could not be read, even when the other providers are fine
        if snap.get("errorMessage"):
            self._add_notice(f"⊘ {snap['errorMessage']}")
        # "stale" means the service itself went quiet; its own failures come with a reason
        if state == "stale":
            self._add_notice(f"⊘ {t['service_stopped']} {t['doctor_hint']}")

        for prov in providers if not stale else []:
            wins = prov["buckets"][0]["windows"] if prov.get("buckets") else []
            spent = next((w for w in wins if w.get("isBinding") and w.get("paceStatus") == "exhausted"), None)
            if spent and not prov.get("stale"):
                left = fmt_countdown(max(0, int(spent.get("resetsAt", 0)) - now))
                name = provider_short_name(prov.get("id", ""), prov.get("displayName", ""))
                self._add_notice(
                    t["spent_banner"].format(name=name, wid=spent.get("id"), cd=left),
                    "aiu-spent",
                )

        for prov in providers:
            pid = prov.get("id", "unknown")
            p_stale = stale or bool(prov.get("stale"))
            wins = prov["buckets"][0]["windows"] if prov.get("buckets") else []
            icon_rgb = COLORS_RGB["stale" if p_stale else worst_status(wins)]

            card = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8)
            card.get_style_context().add_class("aiu-card")

            ph = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
            ph.pack_start(ProviderIconWidget(provider_icon_kind(pid), 18, icon_rgb), False, False, 0)
            name = provider_short_name(pid, prov.get("displayName", ""))
            pname = Gtk.Label(label=name, xalign=0)
            pname.get_style_context().add_class("aiu-prov-name")
            ph.pack_start(pname, True, True, 0)
            read_at = int(prov.get("fetchedAt") or 0)
            if read_at and read_at < int(snap.get("fetchedAt", 0)) - LAGGING_SECS:
                # This provider failed before the others: the general age does not apply to it
                own_age = Gtk.Label(label=t["read_ago"].format(age=fmt_age(now - read_at, self.lang)), xalign=1)
                own_age.get_style_context().add_class("aiu-muted")
                ph.pack_start(own_age, False, False, 0)
            card.pack_start(ph, False, False, 0)

            for win in wins:
                rem = float(win.get("remainingPercent", 0))
                st = win.get("paceStatus", "ok")
                secs_left = max(0, int(win.get("resetsAt", 0)) - now)

                top = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=8)
                lh = Gtk.Label(label=win.get("id", ""), xalign=0)
                lh.get_style_context().add_class("aiu-gauge-title")
                lv = Gtk.Label(label=fmt_pct(rem), xalign=0)
                lv.get_style_context().add_class("aiu-kpi")
                lv.get_style_context().add_class(self._status_cls(st, p_stale))
                lr = Gtk.Label(label=fmt_renewal(secs_left, p_stale, self.lang), xalign=1)
                lr.get_style_context().add_class("aiu-reset")
                top.pack_start(lh, False, False, 0)
                word = None if p_stale else t["status_words"].get(st)
                top.pack_start(lv, word is None, True, 0)
                if word:
                    lw = Gtk.Label(label=word, xalign=0)
                    lw.get_style_context().add_class("aiu-status-word")
                    lw.get_style_context().add_class(self._status_cls(st, p_stale))
                    top.pack_start(lw, True, True, 0)
                top.pack_start(lr, False, False, 0)
                card.pack_start(top, False, False, 0)

                bar = TickBar40Widget(rem, win.get("timeRemainingPercent"), st, p_stale)
                spoken = [
                    name,
                    win.get("id", ""),
                    t["spoken_left"].format(pct=fmt_pct(rem)),
                    t["old_data"] if p_stale else word,
                    fmt_renewal(secs_left, p_stale, self.lang),
                ]
                bar.get_accessible().set_name(", ".join(s for s in spoken if s))
                card.pack_start(bar, False, False, 0)

            self.providers_box.pack_start(card, False, False, 0)

            est = prov.get("estimate")
            cred = prov.get("credits")
            parts = [f"{name}:"]
            if est and est.get("burnRatePctPerHour") is not None:
                parts.append(f"~{fmt_decimal(est['burnRatePctPerHour'], self.lang)}%/h [EST]")
            else:
                parts.append(t["collecting_samples"])
            if est and est.get("sustainableDailyPct"):
                parts.append(t["sust"].format(val=fmt_decimal(est["sustainableDailyPct"], self.lang)))
            if cred and cred.get("hasCredits") and cred.get("balanceNumeric") is not None:
                parts.append(t["credits"].format(val=fmt_decimal(cred["balanceNumeric"], self.lang, fixed=2)))
            est_lines.append(" · ".join(parts))

        self.providers_box.show_all()
        self.lbl_est.set_text("\n".join(est_lines) if est_lines else t["waiting_samples"])

        # Update Burn-down chart for selected provider & window
        sel_p = next((pr for pr in providers if provider_icon_kind(pr.get("id", "")) == self.trend_prov_kind), providers[0] if providers else None)
        sel_w = None
        if sel_p and sel_p.get("buckets"):
            ws = sel_p["buckets"][0].get("windows", [])
            sel_w = next((w for w in ws if w.get("id") == self.trend_win_id), ws[0] if ws else None)
        series_map = self.payload.get("cycleSeries", {}) if self.payload else {}
        series = series_map.get(f"{sel_p['id']}:{sel_w['id']}", []) if (sel_p and sel_w) else []
        kinds = {provider_icon_kind(pr.get("id", "")) for pr in providers}
        shown = {provider_icon_kind(sel_p.get("id", "")) if sel_p else None, sel_w.get("id") if sel_w else None}
        for key, button in self.trend_buttons.items():
            button.set_visible(key in kinds or key in ("5h", "7d"))
            style = button.get_style_context()
            (style.add_class if key in shown else style.remove_class)("aiu-btn-on")
        if sel_p and sel_w:
            name = provider_short_name(sel_p.get("id", ""), sel_p.get("displayName", ""))
            self.lbl_chart.set_text(f"{name} · {sel_w.get('id')}")
        else:
            self.lbl_chart.set_text(t["no_data"])
        self._fit_height()
        self.chart.update_chart(sel_p, sel_w, series, stale or bool(sel_p and sel_p.get("stale")), self.lang)


def main() -> None:
    win = AiUsageWindow()
    win.connect("destroy", Gtk.main_quit)
    win.show_all()
    Gtk.main()


if __name__ == "__main__":
    main()
