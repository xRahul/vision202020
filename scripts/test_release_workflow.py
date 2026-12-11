"""Structural tests for release.yml prepare/build split (stdlib only)."""

import unittest
from pathlib import Path

WORKFLOW = (
    Path(__file__).resolve().parent.parent / ".github" / "workflows" / "release.yml"
)
ATTEST_PIN = "actions/attest-build-provenance@977bb373ede98d70efdf65b84cb5f73e068dcc2a"


class ReleaseWorkflowTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.text = WORKFLOW.read_text(encoding="utf-8")
        prepare_start = cls.text.index("\n  prepare-release:")
        build_start = cls.text.index("\n  build-and-release:")
        first, last = sorted((prepare_start, build_start))
        cls.prepare = cls.text[first:last]
        cls.build = cls.text[last:]

    def test_prepare_and_build_jobs_exist(self) -> None:
        self.assertIn("prepare-release:", self.text)
        self.assertIn("build-and-release:", self.text)

    def test_prepare_job_gates_and_dispatches(self) -> None:
        self.assertIn("github.ref_type == 'branch'", self.prepare)
        self.assertIn("git push --atomic", self.prepare)
        self.assertIn("gh workflow run release.yml --ref", self.prepare)
        self.assertIn("actions: write", self.prepare)
        self.assertIn("git ls-remote --tags origin", self.prepare)

    def test_build_job_is_tag_only_and_attests(self) -> None:
        self.assertIn("github.ref_type == 'tag'", self.build)
        self.assertIn(ATTEST_PIN, self.build)

    def test_build_job_never_mutates_git_history(self) -> None:
        for forbidden in ("git push", "git commit", "git tag -a", "checkout -B main"):
            self.assertNotIn(forbidden, self.build)

    def test_single_attest_action(self) -> None:
        self.assertEqual(self.text.count("actions/attest-build-provenance@"), 1)


if __name__ == "__main__":
    unittest.main()
