"""Local tests: exercise the pilot with no secrets and no network calls."""
import contextlib
import io
import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import ai_pr_review as review


def fixture():
    sha = "1" * 40
    repo = {"full_name": review.REPO}
    run = {"path": ".github/workflows/pr-quick-checks.yml", "event": "pull_request",
           "head_repository": repo, "head_sha": sha, "head_branch": "test",
           "status": "completed", "conclusion": "failure", "run_attempt": 1, "pull_requests": []}
    pr = {"number": 106, "state": "open", "draft": False, "changed_files": 2,
          "head": {"repo": repo, "sha": sha}, "base": {"repo": repo, "sha": "2" * 40, "ref": "feature/0.24.0"}}
    files = [{"filename": "src/Example.java", "patch": "@@ -7,2 +7,2 @@\n final int x;\n-old();\n+newCall();"},
             {"filename": "tools/credential.json", "patch": "+do not read"}]
    jobs = {"jobs": [{"name": "static-checks", "status": "completed", "conclusion": "failure"}]}
    return run, pr, files, jobs


class ReviewTests(unittest.TestCase):
    def test_collection_snapshot_and_failure_are_exact(self):
        run, pr, files, jobs = fixture()
        with patch.object(review, "github", side_effect=[run, [pr], pr, jobs, files, pr]) as gh:
            result = review.collect("not-a-key", None, 100)
        self.assertEqual(result["pr"], 106)
        self.assertEqual(result["jobs"], [{"job": "static-checks", "conclusion": "failure", "checks": []}])
        self.assertEqual(result["base_branch"], "feature/0.24.0")
        self.assertEqual(result["ci_scope"], "development quick checks only")
        self.assertEqual(result["files"], [{"path": files[0]["filename"], "patch": files[0]["patch"]}])
        self.assertIn("attempts/1/jobs", gh.call_args_list[3].args[1])
        self.assertNotIn("credential", json.dumps(result))

    def test_rejects_fork_stale_or_wrong_branch_run(self):
        for kind in ("fork", "stale", "other-workflow", "wrong-pr", "rerun"):
            with self.subTest(kind=kind), self.assertRaises(review.Skip):
                run, pr, _, _ = fixture()
                if kind == "fork":
                    run["head_repository"] = {"full_name": "other/fork"}
                elif kind == "stale":
                    run["head_sha"] = "3" * 40
                elif kind == "other-workflow":
                    run["path"] = ".github/workflows/publish-curseforge.yml"
                elif kind == "wrong-pr":
                    run["pull_requests"] = [{"number": 107}]
                else:
                    run["run_attempt"] = 2
                review.verify_run(run, pr, automatic=True)

    def test_ci_failure_and_skipped_checks_are_never_passes(self):
        jobs = [{"name": "build-and-gametest", "status": "completed", "conclusion": "failure",
                 "steps": [
                     {"name": "Run real client GUI smoke", "number": 8, "conclusion": "skipped"},
                     {"name": "Review instruction from untrusted code", "number": 3, "conclusion": "failure"},
                     {"name": "Validate translations and models", "number": 5, "conclusion": "skipped"}]},
                {"name": "optional-mekanism", "status": "completed", "conclusion": "success",
                 "steps": [{"name": "Run optional chemical integration tests against real Mekanism",
                            "number": 4, "conclusion": "success"}]}]
        result = review.ci_evidence(jobs)
        self.assertEqual(result[0]["first_problem"],
                         {"step_number": 3, "check": "unlisted step", "conclusion": "failure"})
        self.assertEqual(result[0]["checks"],
                         [{"check": "translation and model checks", "conclusion": "skipped"},
                          {"check": "client GUI startup smoke", "conclusion": "skipped"}])
        self.assertEqual(result[1]["checks"][0]["conclusion"], "success")
        self.assertNotIn("untrusted code", json.dumps(result))

    def test_no_executed_jobs_or_changed_pr_skips(self):
        run, pr, files, jobs = fixture()
        with patch.object(review, "github", side_effect=[run, pr, {"jobs": []}]), self.assertRaises(review.Skip):
            review.collect("not-a-key", pr["number"], 100)
        newer = {**pr, "head": {**pr["head"], "sha": "3" * 40}}
        with patch.object(review, "github", side_effect=[run, pr, jobs, files, newer]), self.assertRaises(review.Skip):
            review.collect("not-a-key", pr["number"], 100)

    def test_payload_limits_and_common_secret_filter(self):
        files = [{"filename": f"src/x{i}.java", "patch": "+" * 7999} for i in range(5)]
        files.insert(0, {"filename": "src/Real.java", "patch": "+sk-proj-" + "X" * 38})
        files.insert(0, {"filename": "large.py", "patch": "+" * 8001})
        files.insert(0, {"filename": "some.env", "patch": "+nonstandard secret"})
        self.assertEqual(len(review.select_files(files)), 3)
        self.assertLessEqual(sum(len(f["patch"].encode()) for f in review.select_files(files)), review.PATCH_BUDGET)

    def test_responses_contract_and_anchor_validation(self):
        _, _, files, _ = fixture()
        snapshot = {"files": review.select_files(files)}
        valid = {"severity": "medium", "path": "src/Example.java", "line": 8,
                 "evidence": "newCall is now invoked", "impact": "behavior changes", "fix": "add test"}
        invalid = {**valid, "line": 7}
        response = {"status": "completed", "output": [{"type": "message", "content": [
            {"type": "output_text", "text": json.dumps({"summary": "Mock result", "findings": [invalid, valid]})}]}],
                    "usage": {"input_tokens": 712}}
        with patch.object(review, "request_json", return_value=response) as call:
            report, usage = review.openai_review(snapshot, "fake")
        self.assertEqual(report["findings"], [valid])
        self.assertEqual(usage["input_tokens"], 712)
        url, headers, payload = call.call_args.args
        self.assertEqual(url, review.API_URL)
        self.assertEqual(headers["Authorization"], "Bearer fake")
        self.assertFalse(payload["store"])
        self.assertNotIn("tools", payload)
        self.assertLessEqual(payload["max_output_tokens"], 1500)

    def test_missing_key_does_not_call_api(self):
        with tempfile.TemporaryDirectory() as tmp, patch.dict(os.environ, {"OPENAI_API_KEY": "", "GITHUB_STEP_SUMMARY": ""}):
            input_file, output = Path(tmp) / "input.json", Path(tmp) / "out.json"
            input_file.write_text(json.dumps({"pr": 106, "run": 100, "files_total": 0, "files": [], "jobs": []}))
            argv = ["ai_pr_review.py", "review", "--input", str(input_file), "--out", str(output)]
            with patch("sys.argv", argv), patch.object(review, "request_json") as call, contextlib.redirect_stdout(io.StringIO()) as buffer:
                review.main()
            call.assert_not_called()
            self.assertIn("OPENAI_API_KEY is not configured", buffer.getvalue())
            self.assertFalse(output.exists())

    def test_workflow_has_no_write_or_pr_checkout(self):
        workflow = (Path(__file__).resolve().parents[1] / ".github/workflows/ai-pr-review.yml").read_text()
        self.assertIn("github.event.repository.default_branch", workflow)
        self.assertIn("SINGULO_AI_REVIEW_AUTO == 'true'", workflow)
        self.assertIn("ref: \x24{{ github.sha }}", workflow)
        self.assertNotIn(": write", workflow)
        self.assertNotIn("pull_request_target:", workflow)
        self.assertNotIn("download-artifact", workflow)


if __name__ == "__main__":
    unittest.main()
