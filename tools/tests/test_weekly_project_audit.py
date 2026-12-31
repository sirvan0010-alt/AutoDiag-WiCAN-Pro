"""Regression tests for the weekly read-only audit."""
from __future__ import annotations
import tempfile
import unittest
from pathlib import Path
from tools.weekly_project_audit import audit_project, render_report


class WeeklyProjectAuditTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        p = self.root / "docs/TODAY_MASTER_PLAN_2026-09-02.md"
        p.parent.mkdir(parents=True)
        sections = "\\n".join(f"### 43.{n} Audit" for n in range(1, 11))
        p.write_text(
            "# Plan\\nCAN Learning / controlled TX\\nHosted public CI simulator/fixture-only\\n"
            "https://github.com/example/repo/actions/runs/123\\n" + sections,
            encoding="utf-8",
        )

    def tearDown(self):
        self.temp.cleanup()

    def test_complete_plan_passes(self):
        self.assertEqual(([], [], 0), audit_project(self.root))

    def test_missing_safety_boundaries_fail(self):
        p = self.root / "docs/TODAY_MASTER_PLAN_2026-09-02.md"
        p.write_text("\\n".join(f"### 43.{n} Audit" for n in range(1, 11)), encoding="utf-8")
        errors, _, _ = audit_project(self.root)
        self.assertTrue(any("product boundary" in e for e in errors))
        self.assertTrue(any("hosted-CI isolation" in e for e in errors))

    def test_debt_is_warning_not_failure(self):
        p = self.root / "src/example.kt"
        p.parent.mkdir()
        p.write_text("// TODO later\\n// FIXME later\\n", encoding="utf-8")
        errors, warnings, count = audit_project(self.root)
        self.assertEqual([], errors)
        self.assertEqual(2, count)
        self.assertTrue(any("2 occurrence" in w for w in warnings))

    def test_missing_plan_fails_closed(self):
        (self.root / "docs/TODAY_MASTER_PLAN_2026-09-02.md").unlink()
        self.assertTrue(audit_project(self.root)[0])

    def test_report_limits_are_explicit(self):
        report, code = render_report(self.root)
        self.assertEqual(0, code)
        self.assertIn("does not certify CAN signals, TX safety, physical hardware", report)
        self.assertIn("Network checks", report)


if __name__ == "__main__":
    unittest.main()
