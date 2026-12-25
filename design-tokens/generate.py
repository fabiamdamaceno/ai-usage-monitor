#!/usr/bin/env python3
"""Generate CSS (Cinnamon/GTK) and Kotlin (Android/Wear OS) theme tokens from tokens.json."""

from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent
TOKENS_FILE = ROOT / "tokens.json"
OUT_DIR = ROOT / "generated"
KOTLIN_FILE = (
    ROOT.parent
    / "android-wear/shared/src/main/kotlin/com/aiusagemonitor/shared/theme/ThemeTokens.kt"
)


def to_camel(name: str) -> str:
    parts = name.split("-")
    return parts[0] + "".join(p.capitalize() for p in parts[1:])


def main() -> None:
    data = json.loads(TOKENS_FILE.read_text(encoding="utf-8"))
    prim = data["primitives"]
    OUT_DIR.mkdir(parents=True, exist_ok=True)

    # 1. CSS variables (Dark default + Light override)
    css_lines = [
        "/* Auto-generated from design-tokens/tokens.json — DO NOT EDIT MANUALLY */",
        ":root {",
    ]
    for k, ref in data["semantic"]["dark"].items():
        css_lines.append(f"  --{k}: {prim[ref]};")
    for k, val in data["spacingPx"].items():
        css_lines.append(f"  --{k}: {val}px;")
    for k, val in data["radiusPx"].items():
        css_lines.append(f"  --{k}: {val}px;")
    css_lines.append("}")
    css_lines.append("")
    css_lines.append(".theme-light {")
    for k, ref in data["semantic"]["light"].items():
        css_lines.append(f"  --{k}: {prim[ref]};")
    css_lines.append("}")
    css_lines.append("")
    (OUT_DIR / "cinnamon-tokens.css").write_text("\n".join(css_lines), encoding="utf-8")

    # 2. Kotlin tokens (Android Jetpack Glance / Compose + Wear OS)
    kt_lines = [
        "// Auto-generated from design-tokens/tokens.json — DO NOT EDIT MANUALLY",
        "package com.aiusagemonitor.shared.theme",
        "",
        "object ThemeTokens {",
        "    object Dark {",
    ]
    for k, ref in data["semantic"]["dark"].items():
        hex_val = prim[ref].lstrip("#")
        kt_lines.append(f"        const val {to_camel(k)}: Long = 0xFF{hex_val}")
    kt_lines.append("    }")
    kt_lines.append("")
    kt_lines.append("    object Light {")
    for k, ref in data["semantic"]["light"].items():
        hex_val = prim[ref].lstrip("#")
        kt_lines.append(f"        const val {to_camel(k)}: Long = 0xFF{hex_val}")
    kt_lines.append("    }")
    kt_lines.append("")
    kt_lines.append("    object SpacingDp {")
    for k, val in data["spacingPx"].items():
        kt_lines.append(f"        const val {to_camel(k)}: Int = {val}")
    kt_lines.append("    }")
    kt_lines.append("")
    kt_lines.append("    object RadiusDp {")
    for k, val in data["radiusPx"].items():
        kt_lines.append(f"        const val {to_camel(k)}: Int = {val}")
    kt_lines.append("    }")
    kt_lines.append("}")
    kt_lines.append("")
    KOTLIN_FILE.write_text("\n".join(kt_lines), encoding="utf-8")

    print(f"Generated {OUT_DIR / 'cinnamon-tokens.css'} and {KOTLIN_FILE}")


if __name__ == "__main__":
    main()
