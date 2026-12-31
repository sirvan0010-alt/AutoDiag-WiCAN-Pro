"""Deterministic read-only weekly repository audit."""
from __future__ import annotations
import argparse
import os
import re
from pathlib import Path

PLAN = Path("docs/TODAY_MASTER_PLAN_2026-09-02.md")
SECTIONS = tuple(f"43.{n}" for n in range(1, 11))
SKIP_DIRS = {".git", ".gradle", ".idea", ".venv", "build", "dist", "node_modules"}
DEBT = re.compile(r"\b(?:TODO|FIXME|HACK)\b")


def audit_project(root: Path) -> tuple[list[str], list[str], int]:
    errors: list[str] = []
    warnings: list[str] = []
    path = root / PLAN
    if not path.is_file():
        return [f"Missing authoritative plan: {PLAN.as_posix()}"], warnings, 0
    plan = path.read_text(encoding="utf-8")
    missing = [s for s in SECTIONS if not re.search(rf"(?m)^###?\s+{re.escape(s)}(?:\s|$)", plan)]
    if missing:
        errors.append("Missing master-plan sections: " + ", ".join(missing))
    if "CAN Learning" not in plan or "controlled TX" not in plan:
        errors.append("Plan is missing the RX-learning / controlled-TX product boundary.")
    if "Hosted public CI" not in plan or "simulator/fixture-only" not in plan:
        errors.append("Plan is missing the hosted-CI isolation boundary.")
    if not re.search(r"https://github\.com/[^/\s]+/[^/\s]+/actions/runs/\d+", plan):
        warnings.append("No GitHub Actions run evidence links were found in the master plan.")
    count = 0
    files = 0
    for item in sorted(root.rglob("*")):
        if not item.is_file() or item.name in {"weekly_project_audit.py", "test_weekly_project_audit.py"}:
            continue
        if any(part in SKIP_DIRS for part in item.relative_to(root).parts):
            continue
        try:
            matches = len(DEBT.findall(item.read_text(encoding="utf-8")))
        except (UnicodeDecodeError, OSError):
            continue
        if matches:
            count += matches
            files += 1
    if count:
        warnings.append(f"Open TODO/FIXME/HACK debt: {count} occurrence(s) across {files} file(s).")
    return errors, warnings, count


def render_report(root: Path) -> tuple[str, int]:
    errors, warnings, count = audit_project(root)
    lines = [
        "# Weekly project health audit", "",
        f"- Result: **{'FAIL' if errors else 'PASS'}**",
        f"- Repository revision: {os.environ.get('AUDIT_COMMIT_SHA', os.environ.get('GITHUB_SHA', 'local/unavailable'))}",
        f"- Workflow run: {os.environ.get('GITHUB_RUN_ID', 'local/unavailable')}",
        "- Scope: read-only plan coverage, product safety boundaries, CI evidence-link presence and TODO debt.",
        "- Network checks, live GitHub run-status queries and vehicle/hardware tests are out of scope.", "",
        "## Errors", *([f"- {x}" for x in errors] or ["- None"]), "",
        "## Warnings", *([f"- {x}" for x in warnings] or ["- None"]), "",
        "## Interpretation", "",
        f"- TODO/FIXME/HACK occurrences: {count}; inventory warnings do not fail the audit.",
        "- PASS does not certify CAN signals, TX safety, physical hardware, vehicle behavior or CI runs from other revisions.",
        "- Review exact-SHA workflow checks and hardware evidence separately before changing verification states.", ""
    ]
    return "\n".join(lines), 1 if errors else 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    report, code = render_report(Path.cwd())
    if args.output:
        args.output.write_text(report, encoding="utf-8")
    print(report, end="")
    return code


if __name__ == "__main__":
    raise SystemExit(main())
