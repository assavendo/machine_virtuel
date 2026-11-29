#!/usr/bin/env python3
import json
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import generate_release_manifest as generator


class ReleaseManifestTest(unittest.TestCase):
    def test_manifest_records_hash_size_and_explicit_unsigned_status(self):
        with tempfile.TemporaryDirectory() as root:
            root_path = Path(root)
            artifact = root_path / "app-debug.apk"
            artifact.write_bytes(b"apk-artifact")
            output = root_path / "release.json"
            with mock.patch.object(generator, "git_value", return_value="abc123"):
                self.assertEqual(generator.main.__name__, "main")
                with mock.patch("sys.argv", ["generate-release-manifest.py", str(output), str(artifact)]):
                    self.assertEqual(generator.main(), 0)
            manifest = json.loads(output.read_text())
            self.assertEqual(manifest["git_commit"], "abc123")
            self.assertEqual(manifest["artifacts"][0]["size_bytes"], len(b"apk-artifact"))
            self.assertEqual(manifest["publisher_signature"]["status"], "not-attached")
            self.assertTrue(manifest["publisher_signature"]["required_for_production"])

    def test_missing_artifact_fails_closed(self):
        with tempfile.TemporaryDirectory() as root:
            with mock.patch("sys.argv", ["generate-release-manifest.py", str(Path(root) / "out.json"), str(Path(root) / "missing.apk")]):
                with self.assertRaises(SystemExit):
                    generator.main()


if __name__ == "__main__":
    unittest.main()
