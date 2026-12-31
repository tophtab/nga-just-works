#!/usr/bin/env python3
"""Run the workflow's Bash against local Git, APK metadata, and GitHub fixtures.

Requires the workflow's Bash/Git tools and jq; no Android build or network access.
"""

from __future__ import annotations

import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import textwrap
import unittest
from pathlib import Path


REPOSITORY_ROOT = Path(__file__).resolve().parent.parent
WORKFLOW = (REPOSITORY_ROOT / ".github/workflows/build.yml").read_text(encoding="utf-8")
CI_WORKFLOW = (REPOSITORY_ROOT / ".github/workflows/ci.yml").read_text(encoding="utf-8")
IDENTITY = "Derive release identity"
SDK_SETUP = "Setup Android SDK"
STAGING = "Verify and stage APK"
PUBLICATION = "Create GitHub Release"


def workflow_step(name: str, workflow: str = WORKFLOW) -> str:
    # Read literal step blocks without introducing a YAML dependency. actionlint
    # separately checks the complete workflow and its GitHub expressions.
    lines = workflow.splitlines(keepends=True)
    for start, line in enumerate(lines):
        if line.rstrip() == "      - name: " + name:
            end = start + 1
            # A following step OR job ends this step; do not execute job YAML
            # as Bash when the current step is the last one in a pre-job.
            while end < len(lines):
                if lines[end].strip() and not lines[end].startswith("        "):
                    break
                end += 1
            return "".join(lines[start + 1:end])
    raise AssertionError(f"Missing workflow step: {name}")


GH_FIXTURE = r'''
import json
import os
import sys
from pathlib import Path

state_path = Path(os.environ["WORKFLOW_FIXTURE_STATE"])
state = json.loads(state_path.read_text())
args = sys.argv[1:]
with Path(os.environ["WORKFLOW_FIXTURE_CALLS"]).open("a") as log:
    log.write(json.dumps(args) + "\n")

assert args[0] == "release" and args[1] == "create"
tag = args[2]
assert not any(release["tag_name"] == tag for release in state["releases"])
state["releases"].append({"id": len(state["releases"]) + 1, "tag_name": tag})
state_path.write_text(json.dumps(state))
'''


class ReleaseWorkflowTest(unittest.TestCase):
    def setUp(self) -> None:
        temporary_directory = tempfile.TemporaryDirectory()
        self.addCleanup(temporary_directory.cleanup)
        self.root = Path(temporary_directory.name)
        self.bin = self.root / "bin"
        self.bin.mkdir()
        self.state_path = self.root / "github.json"
        self.calls_path = self.root / "github-calls.jsonl"
        self.manifest_path = self.root / "manifest.json"
        self.env = {
            **os.environ,
            "PATH": str(self.bin) + os.pathsep + os.environ["PATH"],
            "GIT_CONFIG_GLOBAL": os.devnull,
            "GIT_CONFIG_NOSYSTEM": "1",
            "GIT_AUTHOR_NAME": "Workflow Test",
            "GIT_AUTHOR_EMAIL": "workflow@example.invalid",
            "GIT_COMMITTER_NAME": "Workflow Test",
            "GIT_COMMITTER_EMAIL": "workflow@example.invalid",
            "GITHUB_EVENT_NAME": "push",
            "GITHUB_REPOSITORY": "offline/release-tests",
            "GITHUB_RUN_NUMBER": "51",
            "GITHUB_ENV": str(self.root / "github-env"),
            "GITHUB_OUTPUT": str(self.root / "github-output"),
            "GITHUB_PATH": str(self.root / "github-path"),
            "GH_TOKEN": "offline-fixture",
            "ANDROID_HOME": str(self.root / "sdk"),
            "WORKFLOW_FIXTURE_STATE": str(self.state_path),
            "WORKFLOW_FIXTURE_CALLS": str(self.calls_path),
            "WORKFLOW_FIXTURE_MANIFEST": str(self.manifest_path),
        }
        self.outputs: dict[str, str] = {}
        self.executable(self.bin / "gh", GH_FIXTURE)
        self.executable(self.bin / "apkanalyzer", '''
import json
import os
import sys
from pathlib import Path
assert sys.argv[1] == "manifest"
print(json.loads(Path(os.environ["WORKFLOW_FIXTURE_MANIFEST"]).read_text())[sys.argv[2]])
''')
        # Synthetic APK bytes are never assembled or signed; only metadata and
        # signer responses are replaced while staging/checksums run unchanged.
        self.executable(self.root / "sdk/build-tools/36.0.0/apksigner", '''
import os
import sys
assert sys.argv[1:4] == ["verify", "--verbose", "--print-certs"]
sys.exit(int(os.environ.get("WORKFLOW_FIXTURE_SIGNER_EXIT", "0")))
''')
        (self.root / "scripts").symlink_to(REPOSITORY_ROOT / "scripts", target_is_directory=True)
        (self.root / "release-notes").mkdir()
        shutil.copyfile(
            REPOSITORY_ROOT / "release-notes/5.6.1.md",
            self.root / "release-notes/5.6.1.md",
        )
        self.command("git", "init", "--quiet", "--initial-branch=main", "--template=")
        self.command("git", "commit", "--quiet", "--allow-empty", "-m", "stable")
        self.command("git", "tag", "5.6.1")
        self.sha = self.command("git", "rev-parse", "HEAD").stdout.strip()
        self.env["GITHUB_SHA"] = self.sha
        self.seed_releases([])

    def executable(self, path: Path, source: str) -> None:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(f"#!{sys.executable}\n" + source, encoding="utf-8")
        path.chmod(0o755)

    def command(self, *args: str) -> subprocess.CompletedProcess[str]:
        return subprocess.run(
            args, cwd=self.root, env=self.env, capture_output=True, text=True, check=True,
        )

    def run_step(self, name: str, cwd: Path | None = None) -> subprocess.CompletedProcess[str]:
        block = workflow_step(name)
        script = textwrap.dedent(block.split("        run: |\n", 1)[1])
        self.assertNotIn("${{", script, "Pass dynamic workflow values through env")
        step_env = {
            key: self.outputs[output]
            for key, output in re.findall(
                r"^          (\w+): \$\{\{ steps\.release\.outputs\.(\w+) \}\}$",
                block, flags=re.MULTILINE,
            )
        }
        return subprocess.run(
            ["bash", "--noprofile", "--norc", "-e", "-o", "pipefail", "-c", script],
            cwd=cwd or self.root, env={**self.env, **step_env}, capture_output=True, text=True,
            check=False,
        )

    def assert_success(self, result: subprocess.CompletedProcess[str] | None) -> None:
        self.assertIsNotNone(result)
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)

    def derive(self, ref: str, event: str = "push") -> subprocess.CompletedProcess[str]:
        self.env["GITHUB_EVENT_NAME"] = event
        self.env["GITHUB_REF"] = ref
        self.env["GITHUB_REF_NAME"] = ref.removeprefix("refs/heads/").removeprefix("refs/tags/")
        for key in ("GITHUB_ENV", "GITHUB_OUTPUT"):
            Path(self.env[key]).write_text("")
        result = self.run_step(IDENTITY)
        self.outputs = self.read_values("GITHUB_OUTPUT")
        self.env.update(self.read_values("GITHUB_ENV"))
        return result

    def read_values(self, name: str) -> dict[str, str]:
        return dict(line.split("=", 1) for line in Path(self.env[name]).read_text().splitlines())

    def stage(self, **manifest_overrides: str) -> subprocess.CompletedProcess[str]:
        shutil.rmtree(self.root / "dist", ignore_errors=True)
        source = self.root / "nga_phone_base_3.0/build/outputs/apk/release"
        source.mkdir(parents=True, exist_ok=True)
        (source / "app.apk").write_bytes(b"synthetic APK fixture\n")
        self.manifest_path.write_text(json.dumps({
            "application-id": "com.github.tophtab.ngajustworks",
            "version-name": self.env["CI_VERSION_NAME"],
            "version-code": self.env["CI_VERSION_CODE"],
            "min-sdk": "29",
            "target-sdk": "36",
            "debuggable": "false",
            **manifest_overrides,
        }))
        return self.run_step(STAGING)

    def seed_releases(self, releases: list[str]) -> None:
        self.state_path.write_text(json.dumps({
            "releases": [
                {"id": index, "tag_name": tag}
                for index, tag in enumerate(releases, start=1)
            ],
        }))
        self.calls_path.write_text("")

    def state(self) -> dict:
        return json.loads(self.state_path.read_text())

    def calls(self) -> list[list[str]]:
        return [json.loads(line) for line in self.calls_path.read_text().splitlines()]

    def publish(self) -> subprocess.CompletedProcess[str]:
        return self.run_step(PUBLICATION)

    def test_stable_tag_identity_and_staged_assets(self) -> None:
        self.assert_success(self.derive("refs/tags/5.6.1"))
        self.assertEqual(
            ("5.6.1", "50601000"),
            (self.env["CI_VERSION_NAME"], self.env["CI_VERSION_CODE"]),
        )
        self.assertEqual(("5.6.1", "NGA Just Works 5.6.1"), (self.outputs["tag"], self.outputs["title"]))
        self.assertEqual(
            "verifyReleaseTag :nga_phone_base_3.0:assembleRelease",
            self.outputs["gradle_tasks"],
        )
        self.assertEqual({"tag", "title", "gradle_tasks"}, set(self.outputs))
        self.assert_success(self.stage())
        filename = "NGA-Just-Works-5.6.1.apk"
        digest = hashlib.sha256((self.root / "dist" / filename).read_bytes()).hexdigest()
        self.assertEqual(
            {filename, filename + ".sha256", "NGA-Just-Works.apk", "NGA-Just-Works.apk.sha256"},
            {p.name for p in (self.root / "dist").iterdir()},
        )
        self.assertEqual(
            f"{digest}  {filename}\n",
            (self.root / "dist" / (filename + ".sha256")).read_text(),
        )
        self.assertEqual(
            f"{digest}  NGA-Just-Works.apk\n",
            (self.root / "dist" / "NGA-Just-Works.apk.sha256").read_text(),
        )

    def test_invalid_tags_and_non_tag_refs_fail_identity(self) -> None:
        for event, ref in (
            ("push", "refs/tags/v5.6.1"),
            ("push", "refs/tags/5.100.0"),
            ("push", "refs/heads/main"),
            ("push", "refs/pull/10/merge"),
            ("workflow_dispatch", "refs/heads/main"),
            ("workflow_dispatch", "refs/tags/5.6.1"),
        ):
            with self.subTest(event=event, ref=ref):
                self.assertNotEqual(0, self.derive(ref, event).returncode)
                self.assertEqual({}, self.outputs)
                self.assertEqual({}, self.read_values("GITHUB_ENV"))

    def test_version_code_is_derived_from_the_release_tag(self) -> None:
        self.assert_success(self.derive("refs/tags/6.5.1"))
        self.assertEqual("6.5.1", self.env["CI_VERSION_NAME"])
        self.assertEqual("60501000", self.env["CI_VERSION_CODE"])

    def test_stable_publication_uses_validated_notes_and_verify_tag(self) -> None:
        self.assert_success(self.derive("refs/tags/5.6.1"))
        self.assert_success(self.stage())
        publication = self.publish()
        self.assert_success(publication)
        self.assertEqual(1, len(self.calls()))
        create = self.calls()[0]
        self.assertEqual(["release", "create", "5.6.1"], create[:3])
        self.assertIn("--verify-tag", create)
        self.assertEqual("release-notes/5.6.1.md", create[create.index("--notes-file") + 1])
        self.assertNotIn("--prerelease", create)
        (self.root / "release-notes/5.6.1.md").unlink()
        self.calls_path.write_text("")
        result = self.publish()
        self.assertNotEqual(0, result.returncode)
        self.assertEqual([], self.calls())

    def test_staging_rejects_incorrect_manifest_values(self) -> None:
        self.assert_success(self.derive("refs/tags/5.6.1"))
        for field, value in (
            ("application-id", "com.github.tophtab.ngajustworks.debug"),
            ("version-name", "5.6.1-debug.51"),
            ("version-code", "1"),
            ("debuggable", "true"),
            ("min-sdk", "26"),
            ("target-sdk", "35"),
        ):
            with self.subTest(field=field):
                self.assertNotEqual(0, self.stage(**{field: value}).returncode)
                self.assertEqual([], list((self.root / "dist").glob("*.sha256")))

    def test_signature_verification_failure_stops_staging(self) -> None:
        self.assert_success(self.derive("refs/tags/5.6.1"))
        self.env["WORKFLOW_FIXTURE_SIGNER_EXIT"] = "1"
        self.assertNotEqual(0, self.stage().returncode)
        self.assertEqual([], list((self.root / "dist").glob("*.sha256")))

    def test_publication_rejects_missing_extra_or_corrupt_assets(self) -> None:
        self.assert_success(self.derive("refs/tags/5.6.1"))
        for defect in ("missing_apk", "missing_checksum", "extra", "corrupt"):
            with self.subTest(defect=defect):
                self.assert_success(self.stage())
                apk = next((self.root / "dist").glob("NGA-Just-Works-5.6.1.apk"))
                if defect == "missing_apk":
                    apk.unlink()
                elif defect == "missing_checksum":
                    apk.with_suffix(".apk.sha256").unlink()
                elif defect == "extra":
                    (self.root / "dist/extra.txt").write_text("unexpected")
                else:
                    apk.write_bytes(b"corrupt")
                result = self.publish()
                self.assertNotEqual(0, result.returncode)
                self.assertEqual([], self.calls())

    def test_sdk_setup_avoids_retired_tools_and_installs_required_packages(self) -> None:
        # Execute the real SDK setup step against an offline recorder so
        # missing-package detection, shell quoting, and PATH export are exercised.
        sdk_calls_path = self.root / "sdkmanager-calls.jsonl"
        self.env["WORKFLOW_FIXTURE_SDK_CALLS"] = str(sdk_calls_path)
        self.executable(self.root / "sdk/cmdline-tools/latest/bin/sdkmanager", '''
import json
import os
import sys
from pathlib import Path
with Path(os.environ["WORKFLOW_FIXTURE_SDK_CALLS"]).open("a") as log:
    log.write(json.dumps(sys.argv[1:]) + "\\n")
''')
        # 1) When packages are absent, licenses are accepted and required packages are installed.
        shutil.rmtree(self.root / "sdk/build-tools", ignore_errors=True)
        Path(self.env["GITHUB_PATH"]).write_text("")
        sdk_calls_path.write_text("")
        self.assert_success(self.run_step(SDK_SETUP))
        calls = [json.loads(line) for line in sdk_calls_path.read_text().splitlines()]
        self.assertEqual([["--licenses"], ["platform-tools", "platforms;android-37.2", "build-tools;36.0.0"]], calls)
        for call in calls:
            self.assertNotIn("tools", call)
        exported_paths = Path(self.env["GITHUB_PATH"]).read_text().splitlines()
        self.assertEqual(
            [str(self.root / "sdk/cmdline-tools/latest/bin"), str(self.root / "sdk/platform-tools")],
            exported_paths,
        )

        # 2) When all required packages and licenses already exist on the runner, sdkmanager is skipped.
        for rel in ("platform-tools", "platforms/android-37.2", "build-tools/36.0.0", "licenses"):
            (self.root / "sdk" / rel).mkdir(parents=True, exist_ok=True)
        sdk_calls_path.write_text("")
        self.assert_success(self.run_step(SDK_SETUP))
        self.assertEqual("", sdk_calls_path.read_text())

    def test_single_job_concurrency_and_read_only_gradle_cache(self) -> None:
        workflow_header = WORKFLOW.split("jobs:\n", 1)[0]
        self.assertNotIn("concurrency:", workflow_header)
        self.assertNotIn("  ref-identity:\n", WORKFLOW)
        build_header = WORKFLOW.split("  build-and-publish:\n", 1)[1].split("    steps:\n", 1)[0]
        self.assertIn("    concurrency:", build_header)
        self.assertIn("      group: ${{ github.workflow }}-${{ github.ref }}", build_header)
        self.assertIn("      cancel-in-progress: false", build_header)
        self.assertLess(WORKFLOW.index("- name: " + IDENTITY), WORKFLOW.index("- name: Setup Gradle"))

        # Both release and CI workflows must align on Temurin JDK 21.
        for wf in (WORKFLOW, CI_WORKFLOW):
            setup_java = workflow_step("Setup Java", wf)
            self.assertIn("distribution: temurin", setup_java)
            self.assertIn("java-version: 21", setup_java)
            self.assertNotIn("java-version: 17", setup_java)

        # Disable setup-gradle's job-ID-scoped cache in both workflows so tag
        # releases do not restore a stale build-and-publish cache.
        setup_gradle = workflow_step("Setup Gradle")
        self.assertIn("cache-disabled: true", setup_gradle)
        self.assertNotIn("cache-read-only: false", setup_gradle)
        ci_setup_gradle = workflow_step("Setup Gradle", CI_WORKFLOW)
        self.assertIn("cache-disabled: true", ci_setup_gradle)

        # Release builds must restore the shared JDK 21 cache strictly read-only
        # using actions/cache/restore@v4 with the same key/restore-keys as ci.yml.
        expected_key = (
            "key: gradle-${{ runner.os }}-jdk21-${{ hashFiles("
            "'gradle/wrapper/gradle-wrapper.properties', "
            "'gradle/libs.versions.toml', '**/*.gradle*') }}"
        )
        expected_restore_prefix = "gradle-${{ runner.os }}-jdk21-"
        release_cache = workflow_step("Restore shared Gradle cache")
        self.assertIn("uses: actions/cache/restore@v4", release_cache)
        self.assertNotIn("uses: actions/cache@v4", WORKFLOW)
        self.assertNotIn("uses: actions/cache/save@v4", WORKFLOW)
        self.assertIn("~/.gradle/caches", release_cache)
        self.assertIn("~/.gradle/wrapper", release_cache)
        self.assertIn(expected_key, release_cache)
        self.assertIn(expected_restore_prefix, release_cache)

        # CI must restore read-only on non-main refs and restore/save on main,
        # cleaning transient Gradle lock files and gc.properties before saving.
        ci_pr_cache = workflow_step("Restore shared Gradle cache", CI_WORKFLOW)
        self.assertIn("if: github.ref != 'refs/heads/main'", ci_pr_cache)
        self.assertIn("uses: actions/cache/restore@v4", ci_pr_cache)
        self.assertIn(expected_key, ci_pr_cache)
        self.assertIn(expected_restore_prefix, ci_pr_cache)

        ci_main_cache = workflow_step("Restore and save shared Gradle cache", CI_WORKFLOW)
        self.assertIn("if: github.ref == 'refs/heads/main'", ci_main_cache)
        self.assertIn("uses: actions/cache@v4", ci_main_cache)
        self.assertIn("~/.gradle/caches", ci_main_cache)
        self.assertIn("~/.gradle/wrapper", ci_main_cache)
        self.assertIn(expected_key, ci_main_cache)
        self.assertIn(expected_restore_prefix, ci_main_cache)

        ci_clean = workflow_step("Clean Gradle cache lock files", CI_WORKFLOW)
        self.assertIn("github.ref == 'refs/heads/main'", ci_clean)
        self.assertIn("*.lock", ci_clean)
        self.assertIn("gc.properties", ci_clean)

    def test_workflow_only_publishes_stable_tags(self) -> None:
        triggers = WORKFLOW.split("on:\n", 1)[1].split("permissions:\n", 1)[0]
        self.assertIn('    tags: ["*.*.*"]', triggers)
        self.assertNotIn("paths-ignore:", triggers)
        self.assertNotIn("branches:", triggers)
        self.assertNotIn("assemblePreview", WORKFLOW)
        self.assertNotIn("prerelease", WORKFLOW)
        self.assertNotIn("preview", WORKFLOW.lower())
        self.assertIn("      cancel-in-progress: false", WORKFLOW)
        self.assertNotIn("Remove older channel prereleases", WORKFLOW)


if __name__ == "__main__":
    unittest.main()
