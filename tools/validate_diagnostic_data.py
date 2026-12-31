"""Audit the versioned diagnostic knowledge dataset without changing its facts."""
from __future__ import annotations

import hashlib
import json
import sys
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
DATA_DIR = ROOT / "diagnostic-data"
COLLECTIONS = {
    "vehicles": "vehicles.json",
    "ecus": "ecus.json",
    "signals": "signals.json",
    "dtcs": "dtcs.json",
}
AUDITED_FILES = (*COLLECTIONS.values(), "reconstruction/candidate_signals_ev.json")
VALID_VERIFICATION = {"UNVERIFIED", "PARTIALLY_VERIFIED", "VERIFIED"}
VALID_CANDIDATE_STATUS = {"CANDIDATE", "CORROBORATED", "VERIFIED", "REJECTED"}


def read_json(path: Path) -> Any:
    with path.open("r", encoding="utf-8") as stream:
        return json.load(stream)


def audit_dataset(root: Path = ROOT) -> list[dict[str, str]]:
    """Return deterministic findings; errors block publication, warnings preserve unknowns."""
    data_dir = root / "diagnostic-data"
    findings: list[dict[str, str]] = []

    def add(code: str, severity: str, message: str) -> None:
        findings.append({"code": code, "severity": severity, "message": message})

    def load(path: Path, label: str) -> Any | None:
        try:
            return read_json(path)
        except FileNotFoundError:
            add("missing_file", "error", f"{label}: file is missing")
        except (json.JSONDecodeError, UnicodeDecodeError) as exc:
            add("invalid_json", "error", f"{label}: invalid JSON ({exc})")
        return None

    manifest = load(data_dir / "manifest.json", "manifest.json")
    if not isinstance(manifest, dict):
        if manifest is not None:
            add("invalid_manifest", "error", "manifest.json: root must be an object")
        return findings

    if manifest.get("schemaVersion") != 1:
        add("unsupported_schema", "error", "manifest.json: schemaVersion must be 1")
    if not isinstance(manifest.get("datasetVersion"), str) or not manifest["datasetVersion"].strip():
        add("missing_dataset_version", "error", "manifest.json: datasetVersion is required")

    sources = manifest.get("sources")
    if not isinstance(sources, list):
        add("invalid_sources", "error", "manifest.json: sources must be an array")
        sources = []
    source_ids: set[str] = set()
    for source in sources:
        if not isinstance(source, dict) or not isinstance(source.get("id"), str) or not source["id"].strip():
            add("invalid_source", "error", "manifest.json: every source requires a non-empty id")
            continue
        if source["id"] in source_ids:
            add("duplicate_source_id", "error", f"Duplicate source id: {source['id']}")
        source_ids.add(source["id"])
        state = source.get("verification")
        if state is not None and (not isinstance(state, str) or state not in VALID_VERIFICATION):
            add("invalid_verification", "error", f"Source {source['id']}: invalid verification state {state!r}")

    records_manifest = manifest.get("records")
    if not isinstance(records_manifest, dict):
        add("invalid_record_counts", "error", "manifest.json: records must be an object")
        records_manifest = {}

    all_ids: dict[str, tuple[str, str]] = {}
    vehicle_ids: set[str] = set()
    loaded_collections: dict[str, list[dict[str, Any]]] = {}

    for collection, filename in COLLECTIONS.items():
        path = data_dir / filename
        document = load(path, filename)
        if not isinstance(document, dict):
            if document is not None:
                add("invalid_collection", "error", f"{filename}: root must be an object")
            loaded_collections[collection] = []
            continue
        if document.get("schemaVersion") != 1:
            add("unsupported_schema", "error", f"{filename}: schemaVersion must be 1")
        records = document.get(collection)
        if not isinstance(records, list):
            add("invalid_collection", "error", f"{filename}: {collection} must be an array")
            records = []
        loaded_collections[collection] = [item for item in records if isinstance(item, dict)]
        if len(loaded_collections[collection]) != len(records):
            add("invalid_record", "error", f"{filename}: every {collection} record must be an object")
        declared = records_manifest.get(collection)
        if not isinstance(declared, int) or isinstance(declared, bool) or declared != len(records):
            add("record_count_mismatch", "error",
                f"manifest records.{collection}={declared!r}, actual {len(records)}")

        for record in loaded_collections[collection]:
            record_id = record.get("id")
            if not isinstance(record_id, str) or not record_id.strip():
                add("missing_record_id", "error", f"{filename}: record has no non-empty id")
                continue
            if record_id in all_ids:
                previous_collection, previous_file = all_ids[record_id]
                add("duplicate_record_id", "error",
                    f"{record_id}: duplicated in {previous_collection} ({previous_file}) and {collection} ({filename}); check for conflicting definitions")
            else:
                all_ids[record_id] = (collection, filename)
            state = record.get("verification")
            if not isinstance(state, str) or state not in VALID_VERIFICATION:
                add("invalid_verification", "error", f"{record_id}: invalid or missing verification state {state!r}")
            provenance = record.get("provenance")
            source_id = provenance.get("source_id") if isinstance(provenance, dict) else None
            if not isinstance(source_id, str) or source_id not in source_ids:
                add("broken_provenance", "error", f"{record_id}: provenance.source_id does not resolve to a manifest source")
            if collection == "vehicles":
                vehicle_ids.add(record_id)

    for collection in ("ecus", "signals"):
        for record in loaded_collections[collection]:
            record_id = record.get("id", "<missing-id>")
            refs = record.get("vehicle_ids")
            if refs is None:
                if collection == "signals":
                    add("unscoped_signal", "warning",
                        f"{record_id}: no vehicle_ids; keep manufacturer-specific requests disabled until scope is established")
                else:
                    add("missing_vehicle_scope", "error", f"{record_id}: ECU requires vehicle_ids")
                continue
            if not isinstance(refs, list) or not refs or any(not isinstance(ref, str) for ref in refs):
                add("missing_vehicle_scope", "error", f"{record_id}: vehicle_ids must be a non-empty array")
                continue
            if len(refs) != len(set(refs)):
                add("duplicate_vehicle_reference", "error", f"{record_id}: vehicle_ids contains duplicates")
            for vehicle_id in refs:
                if vehicle_id not in vehicle_ids:
                    add("broken_vehicle_reference", "error", f"{record_id}: unknown vehicle id {vehicle_id!r}")

    integrity = manifest.get("integrity")
    if not isinstance(integrity, dict) or integrity.get("algorithm") != "SHA-256":
        add("invalid_integrity_algorithm", "error", "manifest integrity.algorithm must be SHA-256")
        hashes = {}
    else:
        hashes = integrity.get("files")
        if not isinstance(hashes, dict):
            add("invalid_integrity_map", "error", "manifest integrity.files must be an object")
            hashes = {}
    for filename in AUDITED_FILES:
        expected = hashes.get(filename) if isinstance(hashes, dict) else None
        if not isinstance(expected, str) or len(expected) != 64:
            add("missing_integrity_hash", "error", f"integrity.files.{filename}: SHA-256 hash is required")
            continue
        path = data_dir / filename
        if path.is_file():
            actual = hashlib.sha256(path.read_bytes()).hexdigest()
            if actual.lower() != expected.lower():
                add("integrity_hash_mismatch", "error", f"{filename}: SHA-256 does not match manifest")
    if isinstance(hashes, dict):
        unexpected = sorted(set(hashes) - set(AUDITED_FILES))
        for filename in unexpected:
            add("unexpected_integrity_entry", "warning", f"Integrity entry is not an audited collection: {filename}")

    candidates_path = data_dir / "reconstruction" / "candidate_signals_ev.json"
    candidates = load(candidates_path, "reconstruction/candidate_signals_ev.json")
    if candidates is not None:
        if not isinstance(candidates, list):
            add("invalid_candidates", "error", "candidate_signals_ev.json: root must be an array")
        else:
            seen_candidates: dict[str, dict[str, Any]] = {}
            for candidate in candidates:
                if not isinstance(candidate, dict):
                    add("invalid_candidate", "error", "candidate_signals_ev.json: each candidate must be an object")
                    continue
                name = candidate.get("signal")
                if not isinstance(name, str) or not name.strip():
                    add("missing_candidate_name", "error", "candidate signal requires a name")
                    continue
                if name in seen_candidates:
                    add("duplicate_candidate", "error", f"Duplicate candidate signal: {name}")
                seen_candidates[name] = candidate
                status = candidate.get("status")
                if not isinstance(status, str) or status not in VALID_CANDIDATE_STATUS:
                    add("invalid_candidate_status", "error", f"{name}: invalid status {status!r}")
                evidence = candidate.get("evidence")
                if not isinstance(evidence, list) or not evidence:
                    add("missing_candidate_evidence", "error", f"{name}: candidate requires evidence")
                    continue
                if any(not isinstance(item, dict) or not isinstance(item.get("kind"), str) or not isinstance(item.get("reference"), str) for item in evidence):
                    add("invalid_candidate_evidence", "error", f"{name}: every evidence item requires kind and reference strings")
                kinds = {item.get("kind") for item in evidence if isinstance(item, dict) and isinstance(item.get("kind"), str) and item.get("kind")}
                if status == "CORROBORATED" and len(kinds) < 2:
                    add("weak_corroboration", "warning", f"{name}: CORROBORATED has fewer than two evidence kinds")
                if status == "VERIFIED":
                    required = ("identifier", "byte_offset", "bit_length", "signed", "scaling", "unit")
                    missing = [field for field in required if candidate.get(field) is None]
                    if missing:
                        add("premature_candidate_promotion", "error",
                            f"{name}: VERIFIED lacks required wire/decoder evidence: {', '.join(missing)}")
                history = candidate.get("statusHistory")
                if history is not None:
                    if not isinstance(history, list) or not history:
                        add("invalid_status_history", "error", f"{name}: statusHistory must be a non-empty array")
                    else:
                        states = [item.get("status") for item in history if isinstance(item, dict)]
                        if len(states) != len(history) or states[-1:] != [status]:
                            add("invalid_status_history", "error", f"{name}: statusHistory must end at the current status")
                        if any(not isinstance(state, str) or state not in VALID_CANDIDATE_STATUS for state in states):
                            add("invalid_status_history", "error", f"{name}: statusHistory contains an invalid state")
                        if "REJECTED" in states[:-1]:
                            add("invalid_status_transition", "error", f"{name}: REJECTED is terminal")
                        order = {"CANDIDATE": 0, "CORROBORATED": 1, "VERIFIED": 2}
                        ranked = [order[state] for state in states if isinstance(state, str) and state in order]
                        if any(after < before for before, after in zip(ranked, ranked[1:])):
                            add("invalid_status_transition", "error", f"{name}: candidate status cannot move backwards")

    return findings


def main() -> int:
    findings = audit_dataset()
    errors = [item for item in findings if item["severity"] == "error"]
    warnings = [item for item in findings if item["severity"] == "warning"]
    for item in findings:
        print(f"[{item['severity'].upper()}] {item['code']}: {item['message']}")
    print(f"Diagnostic data audit: {len(errors)} error(s), {len(warnings)} warning(s).")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
