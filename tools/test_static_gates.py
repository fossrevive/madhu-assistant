"""Unit tests for madhu-assistant static gates, beta blocker, and signing rules."""

from __future__ import annotations

import pathlib
import sys
import unittest

TOOLS_DIR = pathlib.Path(__file__).resolve().parent
ROOT = TOOLS_DIR.parent
sys.path.insert(0, str(TOOLS_DIR))

import check_static_gates as gates  # noqa: E402


class MadhuAssistantGatesTest(unittest.TestCase):
    def test_repo_passes_all_static_gates(self) -> None:
        errors = gates.run_all_gates(ROOT)
        self.assertEqual(errors, [], f"Unexpected gate failures: {errors}")

    def test_version_properties_locked_to_0_1_0_dev_1(self) -> None:
        props = gates.parse_version_properties(ROOT / "version.properties")
        self.assertEqual(props["MAJOR"], "0")
        self.assertEqual(props["MINOR"], "1")
        self.assertEqual(props["PATCH"], "0")
        self.assertEqual(props["DEV_BUILD"], "1")
        self.assertEqual(props["STAGE"], "dev")
        self.assertEqual(props["VERSION_CODE"], "101")
        self.assertEqual(props["BETA_UNLOCKED"], "false")

    def test_beta_blocker_blocks_unapproved_bumps(self) -> None:
        self.assertTrue(gates.check_beta_blocker({"MAJOR": "1", "MINOR": "1", "STAGE": "dev", "BETA_UNLOCKED": "true"}))
        self.assertTrue(gates.check_beta_blocker({"MAJOR": "0", "MINOR": "2", "STAGE": "dev", "BETA_UNLOCKED": "false"}))
        self.assertTrue(gates.check_beta_blocker({"MAJOR": "0", "MINOR": "1", "STAGE": "beta", "BETA_UNLOCKED": "false"}))
        self.assertEqual(gates.check_beta_blocker({"MAJOR": "0", "MINOR": "2", "STAGE": "beta", "BETA_UNLOCKED": "true"}), [])

    def test_single_variable_feedback_email_configured_once(self) -> None:
        props = (ROOT / "gradle.properties").read_text(encoding="utf-8")
        self.assertIn("FEEDBACK_EMAIL=fossrevive@proton.me", props)
        gradle_text = (ROOT / "app" / "build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn('buildConfigField("String", "FEEDBACK_EMAIL"', gradle_text)

    def test_application_id_and_fdroid_metadata_standardized(self) -> None:
        gradle_text = (ROOT / "app" / "build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn('applicationId = "io.github.fossrevive.assistant"', gradle_text)
        self.assertTrue((ROOT / "fdroid" / "io.github.fossrevive.assistant.yml").is_file())

    def test_manifest_allows_opt_in_madhu_accessibility_and_blocks_internet(self) -> None:
        manifest = (ROOT / "app" / "src" / "main" / "AndroidManifest.xml").read_text(encoding="utf-8")
        self.assertIn("MadhuAccessibilityService", manifest)
        self.assertIn("moe.shizuku.privileged.api", manifest)
        self.assertNotIn("android.permission.INTERNET", manifest)
        self.assertNotIn("android.permission.QUERY_ALL_PACKAGES", manifest)
        for base in (
            "io.github.fossrevive.qr",
            "io.github.fossrevive.stt",
            "io.github.fossrevive.madhumangal",
            "io.github.fossrevive.dbviewer",
            "io.github.fossrevive.toggles",
        ):
            self.assertIn(f"{base}.beta", manifest)
            self.assertIn(f"{base}.dev", manifest)

    def test_dev_flavor_and_workflow_support_monotonic_versioning(self) -> None:
        gradle_text = (ROOT / "app" / "build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn('applicationIdSuffix = ".dev"', gradle_text)
        self.assertIn("DEV_VERSION_CODE", gradle_text)
        self.assertIn("DEV_VERSION_NAME", gradle_text)

        wf_text = (ROOT / ".github" / "workflows" / "dev_release.yml").read_text(encoding="utf-8")
        self.assertIn("DEV_VERSION_CODE=$((1000 + GITHUB_RUN_NUMBER))", wf_text)
        self.assertIn('-PDEV_VERSION_CODE="$DEV_VERSION_CODE"', wf_text)
        self.assertIn('-PDEV_VERSION_NAME="$DEV_VERSION_NAME"', wf_text)
        self.assertIn("aapt2", wf_text)
        self.assertIn("dump badging", wf_text)
        self.assertIn("apksigner", wf_text)


if __name__ == "__main__":
    unittest.main()
