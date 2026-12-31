"""Regression tests for the diagnostic-data integrity auditor."""
from __future__ import annotations

import hashlib
import json
import tempfile
import unittest
from pathlib import Path

from tools.validate_diagnostic_data import audit_dataset


class DiagnosticDataAuditTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.data = self.root / "diagnostic-data"
        self.data.mkdir()
        self._write("vehicles.json", {"schemaVersion": 1, "vehicles": [
            {"id": "vehicle-a", "verification": "UNVERIFIED",
             "provenance": {"source_id": "source-a"}}
        ]})
        self._write("ecus.json", {"schemaVersion": 1, "ecus": [
            {"id": "ecu-a", "vehicle_ids": ["vehicle-a"], "verification": "UNVERIFIED",
             "provenance": {"source_id": "source-a"}}
        ]})
        self._write("signals.json", {"schemaVersion": 1, "signals": [
            {"id": "signal-a", "vehicle_ids": ["vehicle-a"], "verification": "UNVERIFIED",
             "provenance": {"source_id": "source-a"}}
        ]})
        self._write("dtcs.json", {"schemaVersion": 1, "dtcs": []})
        (self.data / "reconstruction").mkdir()
        (self.data / "reconstruction" / "candidate_signals_ev.json").write_text(
            '[{"signal":"candidate-a","status":"CANDIDATE","evidence":[{"kind":"symbol","reference":"test"}]}]\n',
            encoding="utf-8",
        )
        self._write_manifest()

    def tearDown(self) -> None:
        self.temp.cleanup()

    def _write(self, filename: str, value: dict) -> None:
        (self.data / filename).write_text(json.dumps(value, indent=2) + "\n", encoding="utf-8")

    def _write_manifest(self) -> None:
        counts = {}
        hashes = {}
        for collection, filename in (("vehicles", "vehicles.json"), ("ecus", "ecus.json"),
                                      ("signals", "signals.json"), ("dtcs", "dtcs.json")):
            document = json.loads((self.data / filename).read_text(encoding="utf-8"))
            counts[collection] = len(document[collection])
            hashes[filename] = hashlib.sha256((self.data / filename).read_bytes()).hexdigest()
        candidate_path = self.data / "reconstruction" / "candidate_signals_ev.json"
        hashes["reconstruction/candidate_signals_ev.json"] = hashlib.sha256(candidate_path.read_bytes()).hexdigest()
        manifest = {
            "schemaVersion": 1, "datasetVersion": "test-1",
            "sources": [{"id": "source-a", "verification": "UNVERIFIED"}],
            "records": counts, "integrity": {"algorithm": "SHA-256", "files": hashes},
        }
        (self.data / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")

    def _codes(self) -> set[str]:
        return {item["code"] for item in audit_dataset(self.root)}

    def test_valid_dataset_passes(self) -> None:
        self.assertEqual([], audit_dataset(self.root))

    def test_manifest_count_mismatch_is_reported(self) -> None:
        manifest = json.loads((self.data / "manifest.json").read_text(encoding="utf-8"))
        manifest["records"]["signals"] = 9
        (self.data / "manifest.json").write_text(json.dumps(manifest), encoding="utf-8")
        self.assertIn("record_count_mismatch", self._codes())

    def test_missing_hash_is_reported(self) -> None:
        manifest = json.loads((self.data / "manifest.json").read_text(encoding="utf-8"))
        manifest["integrity"]["files"].pop("signals.json")
        (self.data / "manifest.json").write_text(json.dumps(manifest), encoding="utf-8")
        self.assertIn("missing_integrity_hash", self._codes())

    def test_missing_or_changed_hash_is_reported(self) -> None:
        with (self.data / "signals.json").open("a", encoding="utf-8") as stream:
            stream.write(" ")
        self.assertIn("integrity_hash_mismatch", self._codes())

    def test_broken_provenance_is_reported(self) -> None:
        path = self.data / "vehicles.json"
        value = json.loads(path.read_text(encoding="utf-8"))
        value["vehicles"][0]["provenance"]["source_id"] = "missing-source"
        self._write("vehicles.json", value)
        self._write_manifest()
        self.assertIn("broken_provenance", self._codes())

    def test_broken_vehicle_scope_is_reported(self) -> None:
        path = self.data / "ecus.json"
        value = json.loads(path.read_text(encoding="utf-8"))
        value["ecus"][0]["vehicle_ids"] = ["missing-vehicle"]
        self._write("ecus.json", value)
        self._write_manifest()
        self.assertIn("broken_vehicle_reference", self._codes())

    def test_duplicate_ids_are_reported(self) -> None:
        path = self.data / "signals.json"
        value = json.loads(path.read_text(encoding="utf-8"))
        value["signals"].append(dict(value["signals"][0], name="Conflicting definition"))
        self._write("signals.json", value)
        self._write_manifest()
        self.assertIn("duplicate_record_id", self._codes())

    def test_candidate_status_history_cannot_regress(self) -> None:
        path = self.data / "reconstruction" / "candidate_signals_ev.json"
        path.write_text(
            '[{"signal":"regression","status":"CORROBORATED","evidence":[{"kind":"a","reference":"1"},{"kind":"b","reference":"2"}],"statusHistory":[{"status":"CANDIDATE"},{"status":"VERIFIED"},{"status":"CORROBORATED"}]}]',
            encoding="utf-8",
        )
        self.assertIn("invalid_status_transition", self._codes())

    def test_verified_candidate_requires_wire_evidence(self) -> None:
        path = self.data / "reconstruction" / "candidate_signals_ev.json"
        path.write_text(
            '[{"signal":"unsafe-promotion","status":"VERIFIED","evidence":[{"kind":"symbol","reference":"test"}]}]',
            encoding="utf-8",
        )
        self.assertIn("premature_candidate_promotion", self._codes())


if __name__ == "__main__":
    unittest.main()
