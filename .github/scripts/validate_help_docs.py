#!/usr/bin/env python3
"""Validate the Czech user help, its local links, examples and plan numbering."""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
GUIDE = ROOT / "docs/USER_GUIDE_CS.md"
README = ROOT / "README.md"
PLAN = ROOT / "docs/TODAY_MASTER_PLAN_2026-09-02.md"
INFO = ROOT / "android/app/src/main/java/com/autodiag/wican/ui/components/InfoTooltip.kt"
CATALOG = ROOT / "android/app/src/main/java/com/autodiag/wican/ui/components/DiagnosticHelp.kt"
LIVE = ROOT / "android/app/src/main/java/com/autodiag/wican/LiveDataScreen.kt"
RAW = ROOT / "android/app/src/main/java/com/autodiag/wican/RawCanMonitorScreen.kt"

errors: list[str] = []

def require(condition: bool, message: str) -> None:
    if not condition:
        errors.append(message)

def validate_markdown(path: Path) -> None:
    content = path.read_text(encoding="utf-8")
    marker = chr(96) * 3
    in_fence = False
    language = ""
    code_lines: list[str] = []
    fence_count = 0
    for line in content.splitlines():
        if line.startswith(marker):
            fence_count += 1
            if not in_fence:
                language = line[len(marker):].strip().lower()
                code_lines = []
                in_fence = True
            else:
                if language == "json":
                    try:
                        json.loads("\\n".join(code_lines))
                    except json.JSONDecodeError as exc:
                        errors.append(f"{path.relative_to(ROOT)}: neplatný JSON příklad: {exc}")
                in_fence = False
                language = ""
    require(fence_count % 2 == 0 and not in_fence,
            f"{path.relative_to(ROOT)}: neuzavřený blok kódu")

    for target in re.findall(r"\[[^\]]+\]\(([^)]+)\)", content):
        target = target.strip().split()[0].strip("<>")
        if not target or target.startswith(("#", "http://", "https://", "mailto:", "tel:")):
            continue
        local_path = target.split("#", 1)[0].split("?", 1)[0]
        if not local_path:
            continue
        resolved = (path.parent / local_path).resolve()
        require(resolved.is_relative_to(ROOT) and resolved.exists(),
                f"{path.relative_to(ROOT)}: nefunkční lokální odkaz {target}")

for path in (GUIDE, README):
    require(path.exists(), f"chybí soubor {path.relative_to(ROOT)}")
    if path.exists():
        validate_markdown(path)

guide = GUIDE.read_text(encoding="utf-8") if GUIDE.exists() else ""
required_sections = [
    "## 2. Připojení a režimy",
    "## 3. Dostupnost údaje není totéž co jeho ověření",
    "## 4. Zdroj dat, měření a odhady",
    "## 5. Vozidlo a rozsah platnosti",
    "## 6. Živá data",
    "## 7. Live CAN Monitor",
    "## 8. Baterie, články a Riso",
    "## 9. Automatizace",
    "## 10. Chyby a bezpečné řešení",
]
for section in required_sections:
    require(section in guide, f"nápověda neobsahuje povinnou sekci: {section}")

for token in (
    "`AVAILABLE`", "`PARTIAL`", "`UNAVAILABLE`", "`UNKNOWN`", "`ERROR`",
    "`UNVERIFIED`", "`PARTIALLY_VERIFIED`", "`VERIFIED`",
    "`READ_LOG_ANALYZE`", "`NOTIFY_ALERT`", "`WRITE_COMMAND`",
    "VIN", "session", "ECU", "zdroj", "skóre", "pravděpodobnost", "confidence",
):
    require(token.casefold() in guide.casefold(), f"nápověda nevysvětluje povinný termín {token}")

if README.exists():
    readme = README.read_text(encoding="utf-8")
    require("docs/USER_GUIDE_CS.md" in readme, "README neodkazuje na českou uživatelskou nápovědu")

if PLAN.exists():
    plan = PLAN.read_text(encoding="utf-8")
    headings = re.findall(r"^###\s+(43\.\d+)\b", plan, flags=re.MULTILINE)
    expected = [f"43.{n}" for n in range(1, 11)]
    for item in expected:
        require(headings.count(item) == 1, f"hlavní plán musí obsahovat právě jednu sekci {item}")
    require([item for item in headings if item in expected] == expected,
            "číslování bodů 43.1–43.10 není v hlavním plánu v pořadí")

for path in (INFO, CATALOG, LIVE, RAW):
    require(path.exists(), f"chybí aktivní UI soubor {path.relative_to(ROOT)}")

if all(path.exists() for path in (INFO, CATALOG, LIVE, RAW)):
    info = INFO.read_text(encoding="utf-8")
    catalog = CATALOG.read_text(encoding="utf-8")
    live = LIVE.read_text(encoding="utf-8")
    raw = RAW.read_text(encoding="utf-8")
    require("tooltipState.show()" in info, "InfoTooltip nemá funkční akci pro zobrazení tooltipu")
    require("this.contentDescription = contentDescription" in info,
            "InfoTooltip nepředává přístupný popisek")
    require("LIVE_DATA_PREVIEW" in catalog and "RAW_CAN_MONITOR" in catalog,
            "centrální katalog neobsahuje nápovědu obou aktuálních obrazovek")
    require("InfoTooltip(" in live and "DiagnosticHelp.LIVE_DATA_PREVIEW" in live,
            "Live Data obrazovka není napojena na centrální nápovědu")
    require("SIMULATED" in live and "MEASURED" not in live,
            "simulovaný Live Data náhled nesmí být označen jako měřené vozidlové hodnoty")
    require("InfoTooltip(" in raw and "DiagnosticHelp.RAW_CAN_MONITOR" in raw and "RX only" in raw,
            "RAW CAN monitor nemá připojenou nápovědu RX-only")

if errors:
    print("Validace nápovědy SELHALA:")
    for error in errors:
        print(f"- {error}")
    sys.exit(1)

print("Validace nápovědy OK: odkazy, kódové bloky, povinné pojmy, UI tooltipy a číslování 43.1–43.10.")
