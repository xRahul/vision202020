"""Structural tests for release.yml prepare/build split (stdlib only)."""

import re
import unittest
from pathlib import Path

WORKFLOWS = Path(__file__).resolve().parent.parent / ".github" / "workflows"
WORKFLOW = WORKFLOWS / "release.yml"
ATTEST_PIN = "actions/attest-build-provenance@4d101475d8b20a2381f78447822ac1eab6504dd8"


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

    def test_required_check_workflows_are_dispatchable(self) -> None:
        for name in ("ci.yml", "dependency-review.yml", "osv.yml", "gitleaks.yml"):
            text = (WORKFLOWS / name).read_text(encoding="utf-8")
            self.assertIn("workflow_dispatch:", text, f"{name} needs workflow_dispatch for release PR checks")
        dep_review = (WORKFLOWS / "dependency-review.yml").read_text(encoding="utf-8")
        self.assertIn("base-ref:", dep_review)
        self.assertIn("head-ref:", dep_review)

    def test_prepare_job_gates_and_dispatches(self) -> None:
        self.assertIn("github.ref_type == 'branch'", self.prepare)
        self.assertIn("gh pr create", self.prepare)
        self.assertIn("pulls/$PR_NUMBER/merge", self.prepare)
        self.assertIn("gh workflow run release.yml --ref", self.prepare)
        self.assertIn("actions: write", self.prepare)
        self.assertIn("pull-requests: write", self.prepare)
        self.assertIn("git ls-remote --tags origin", self.prepare)
        self.assertIn("secrets.RELEASE_TOKEN", self.prepare)
        self.assertNotIn("gh workflow run ci.yml --ref", self.prepare)

    def test_prepare_uses_release_token_for_pr_and_no_skip_ci(self) -> None:
        self.assertIn("x-access-token:${RELEASE_TOKEN}", self.prepare)
        self.assertIn("x-access-token:${GITHUB_TOKEN}", self.prepare)
        self.assertNotIn("[skip ci]", self.prepare)
        self.assertIn('if [ -z "${RELEASE_TOKEN:-}" ]', self.prepare)

    def test_build_job_is_tag_only_and_attests(self) -> None:
        self.assertIn("github.ref_type == 'tag'", self.build)
        self.assertIn(ATTEST_PIN, self.build)

    def test_build_job_never_mutates_git_history(self) -> None:
        for forbidden in ("git push", "git commit", "git tag -a", "checkout -B main"):
            self.assertNotIn(forbidden, self.build)

    def test_prepare_verifies_branch_pr_and_tag_order(self) -> None:
        verify = self.prepare.index('"$APKSIGNER" verify --print-certs')
        push_branch = self.prepare.index(
            'git push "https://x-access-token:${RELEASE_TOKEN}@github.com/${REPO}.git" "HEAD:refs/heads/$BRANCH"'
        )
        merge = self.prepare.index("pulls/$PR_NUMBER/merge")
        push_tag = self.prepare.index(
            'git push "https://x-access-token:${GITHUB_TOKEN}@github.com/${REPO}.git" "refs/tags/$TAG_NAME"'
        )
        dispatch = self.prepare.index("gh workflow run release.yml --ref")
        self.assertLess(
            verify,
            push_branch,
            "prepare-release must verify the signed APK (apksigner verify) "
            "before pushing the release PR branch",
        )
        self.assertLess(push_branch, merge, "release branch must be pushed before PR merge")
        self.assertLess(merge, push_tag, "tag must be pushed only after the release PR merges")
        self.assertLess(
            push_tag,
            dispatch,
            "prepare-release must push the tag before dispatching the "
            "tag build (gh workflow run release.yml --ref) at the pushed tag",
        )

    def test_prepare_never_pushes_main_directly(self) -> None:
        self.assertNotIn("git push --atomic", self.prepare)
        self.assertNotIn("refs/heads/main", self.prepare)
        self.assertNotIn("push origin main", self.prepare)

    def test_build_job_has_no_git_count_fallback(self) -> None:
        self.assertNotIn(
            "GIT_COUNT",
            self.build,
            "build-and-release must use the pinned versionCode from "
            "version.properties; the GIT_COUNT fallback is deleted",
        )
        self.assertIsNone(
            re.search(r"rev-list\s+--count", self.build),
            "build-and-release must not derive versionCode from git rev-list --count",
        )

    def test_build_job_builds_before_attesting(self) -> None:
        build = self.build.index("assembleRelease")
        attest = self.build.index("actions/attest-build-provenance@")
        self.assertLess(
            build,
            attest,
            "build-and-release must assembleRelease before "
            "actions/attest-build-provenance@ so attested artifacts exist",
        )

    def test_single_attest_action(self) -> None:
        self.assertEqual(self.text.count("actions/attest-build-provenance@"), 1)

    def test_all_actions_pinned_to_full_sha(self) -> None:
        uses = re.findall(r"uses:\s*(\S+)", self.text)
        self.assertGreater(len(uses), 0)
        for ref in uses:
            self.assertRegex(ref, r"@[0-9a-f]{40}$", f"unpinned action ref: {ref}")

    def test_no_top_level_concurrency_job_level_per_ref(self) -> None:
        head = self.text[: self.text.index("\njobs:")]
        self.assertNotIn("concurrency:", head)
        self.assertIn("release-prepare", self.prepare)
        self.assertIn("release-${{ github.ref }}", self.build)
        self.assertIn("cancel-in-progress: false", self.prepare)
        self.assertIn("cancel-in-progress: false", self.build)

    def test_prepare_main_branch_only(self) -> None:
        self.assertIn("github.ref_name == 'main'", self.prepare)

    def test_build_tag_format_and_ancestry(self) -> None:
        self.assertIn(r"^v[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$", self.build)
        self.assertIn("merge-base --is-ancestor", self.build)

    def test_release_exists_guard_before_attest_and_publish(self) -> None:
        guard = self.build.index("gh release view")
        attest = self.build.index("actions/attest-build-provenance@")
        publish = self.build.index("softprops/action-gh-release@")
        self.assertLess(guard, attest, "release-exists guard must run before attest")
        self.assertLess(guard, publish, "release-exists guard must run before publish")

    def test_draft_publish_verify_assets_then_undraft(self) -> None:
        self.assertIn("draft: true", self.build)
        publish = self.build.index("softprops/action-gh-release@")
        verify_assets = self.build.index("Verify Release Assets")
        undraft = self.build.index("gh release edit")
        self.assertLess(publish, verify_assets)
        self.assertLess(verify_assets, undraft)
        self.assertIn("--draft=false", self.build)

    def test_tag_move_and_attestation_commit_checks(self) -> None:
        self.assertIn("git rev-list -n1", self.build)
        self.assertIn("gitCommit", self.build)
        attest = self.build.index("actions/attest-build-provenance@")
        verify = self.build.index("gitCommit")
        publish = self.build.index("softprops/action-gh-release@")
        self.assertLess(attest, verify, "attestation commit check must follow attest")
        self.assertLess(verify, publish, "attestation commit check must precede publish")

    def test_checkouts_do_not_persist_credentials(self) -> None:
        self.assertIn("persist-credentials: false", self.build)
        self.assertIn("persist-credentials: false", self.prepare)

    def test_prepare_resume_mode_and_dispatch_retry(self) -> None:
        self.assertIn("outputs.mode", self.prepare)
        self.assertIn("MODE=resume", self.prepare)
        self.assertIn("echo \"mode=$MODE\"", self.prepare)
        self.assertIn("if [ \"$MODE\" = resume ]", self.prepare)
        self.assertIn("gh release view", self.prepare)
        self.assertIn("sleep", self.prepare)

    def test_prepare_polls_required_jobs_via_actions_api(self) -> None:
        self.assertIn(
            'gh api --paginate --slurp "repos/$REPO/actions/runs?head_sha=$SHA&per_page=100"',
            self.prepare,
        )
        self.assertIn(
            'gh api --paginate --slurp "repos/$REPO/actions/runs/$RUN_ID/jobs?per_page=100"',
            self.prepare,
        )
        self.assertIn("jq -c '.[].jobs[]'", self.prepare)
        self.assertIn("select(.name == $name)", self.prepare)
        self.assertNotIn("/check-runs", self.prepare)
        self.assertIn("Actions read", self.prepare)
        self.assertNotIn("Checks read", self.prepare)

    def test_store_validation_dispatched_after_publish(self) -> None:
        publish = self.build.index("gh release edit")
        store_dispatch = self.build.index("gh workflow run store-publish.yml --ref main")
        self.assertLess(publish, store_dispatch)
        self.assertIn("actions: write", self.build)

    def test_build_rechecks_tag_and_release_before_draft(self) -> None:
        recheck = self.build.index("Re-verify Tag and Release State Before Draft")
        attest = self.build.index("actions/attest-build-provenance@")
        publish = self.build.index("softprops/action-gh-release@")
        self.assertLess(attest, recheck, "tag/release recheck must run after attestation")
        self.assertLess(recheck, publish, "tag/release recheck must run before draft release")
        self.assertIn('git ls-remote origin "refs/tags/$TAG_NAME^{}"', self.build)

    def test_prepare_generates_sbom_before_push(self) -> None:
        sbom = self.prepare.index("cyclonedxBom")
        push = self.prepare.index("HEAD:refs/heads/$BRANCH")
        self.assertLess(sbom, push)

    def test_fdroid_recipe_commit_not_masked_and_verified_in_build(self) -> None:
        for line in self.prepare.splitlines():
            if "chore(fdroid)" in line:
                self.assertNotIn("|| true", line)
        self.assertIn("git diff --cached --quiet", self.prepare)
        self.assertIn("metadata/in.rahulja.vision202020.yml", self.build)


if __name__ == "__main__":
    unittest.main()
