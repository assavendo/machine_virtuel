#!/usr/bin/env python3
"""Generate a deterministic release manifest for already-built artifacts.

This records integrity and provenance; it does not claim publisher authentication.
"""
import argparse
import hashlib
import json
import os
import subprocess
from pathlib import Path


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def git_value(name: str) -> str:
    value = os.environ.get(name)
    if value:
        return value
    try:
        return subprocess.check_output(["git", "rev-parse", name], text=True).strip()
    except (OSError, subprocess.CalledProcessError):
        return "unknown"


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("output", type=Path)
    parser.add_argument("artifacts", nargs="+", type=Path)
    args = parser.parse_args()
    records = []
    for artifact in sorted(args.artifacts, key=lambda item: item.as_posix()):
        if not artifact.is_file() or not artifact.stat().st_size:
            raise SystemExit(f"artifact missing or empty: {artifact}")
        records.append({
            "name": artifact.name,
            "path": artifact.as_posix(),
            "size_bytes": artifact.stat().st_size,
            "sha256": sha256(artifact),
        })
    manifest = {
        "format": "PhoenixVM-release-manifest",
        "format_version": 1,
        "git_commit": git_value("HEAD"),
        "git_tag": os.environ.get("GITHUB_REF_NAME", ""),
        "workflow_run_id": os.environ.get("GITHUB_RUN_ID", ""),
        "publisher_signature": {"status": "not-attached", "required_for_production": True},
        "artifacts": records,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    temporary = args.output.with_name(args.output.name + ".tmp")
    temporary.write_text(json.dumps(manifest, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    temporary.replace(args.output)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
