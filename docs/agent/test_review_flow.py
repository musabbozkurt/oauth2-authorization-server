import copy
import json
import os
import re
import requests
import subprocess
import tempfile
import textwrap
import time
import unittest
from pathlib import Path
from unittest.mock import MagicMock, patch

import review_agent as review
import review_fix_agent as fixer

ROOT = Path(os.getenv("GITHUB_WORKSPACE", Path(__file__).resolve().parents[2]))
PATH = "src/main/java/example/Service.java"
PR = {
    "number": 7, "state": "open", "draft": False,
    "url": "https://api.github.com/repos/example/project/pulls/7",
    "head": {"sha": "reviewed-sha", "ref": "feature", "repo": {"full_name": "example/project"}},
    "base": {"sha": "base-sha", "repo": {"owner": {"login": "example"}, "name": "project"}},
}
FILES = {PATH: ("diff", {line: f"work({line});" for line in range(10, 30)})}


def comment(line=10, body="**[high]** Concrete failure"):
    return {"path": PATH, "line": line, "side": "RIGHT", "body": body}


def thread(line=10, body="Earlier wording", author="github-actions[bot]", **changes):
    return {
        "id": "thread", "path": PATH, "line": line, "originalLine": line,
        "isResolved": False, "isOutdated": False,
        "comments": {"nodes": [{"body": body, "author": {"login": author}}]}, **changes,
    }


class CommentTests(unittest.TestCase):
    def test_requires_confident_defect_and_exact_added_code(self):
        candidate = {"path": PATH, "line": 10, "code": "work(10);",
                     "body": "Specific failure and fix", "severity": "high", "confidence": 9}
        self.assertIsNotNone(review.to_comment(candidate, FILES))
        for change in ({"severity": "low"}, {"confidence": 7}, {"confidence": True},
                       {"confidence": 11}, {"code": "invented();"}, {"path": "missing.java"},
                       {"body": None}, {"code": None}):
            with self.subTest(change=change):
                self.assertIsNone(review.to_comment({**candidate, **change}, FILES))

    def test_exact_code_can_correct_model_line_number(self):
        candidate = {"path": PATH, "line": 11, "code": "work(10);",
                     "body": "Specific failure", "severity": "medium", "confidence": 8}
        self.assertEqual(10, review.to_comment(candidate, FILES)[0]["line"])

    def test_tools_and_model_share_one_comment_per_line(self):
        selected = review.select_comments(
            [comment(body="**[medium]** Issue"), comment(body="**[Secret scan]** Issue"), comment(11)], FILES)
        self.assertEqual(2, len(selected))
        self.assertIn("[Secret scan]", selected[0]["body"])

    def test_suppresses_reworded_and_moved_open_findings(self):
        selected = review.select_comments([comment()], FILES)
        for existing in (thread(body="Different words"),
                         thread(line=200, body=selected[0]["body"], isOutdated=True)):
            with self.subTest(existing=existing):
                with patch.object(review, "fetch_bot_threads", return_value=[existing]):
                    self.assertEqual([], review.drop_already_commented(selected, PR, {}))

    def test_nearby_different_finding_is_not_suppressed(self):
        with patch.object(review, "fetch_bot_threads", return_value=[thread(line=12)]):
            self.assertEqual([comment()], review.drop_already_commented([comment()], PR, {}))

    def test_human_and_resolved_threads_do_not_suppress_new_findings(self):
        for existing in (thread(author="human"), thread(isResolved=True)):
            with patch.object(review, "fetch_bot_threads", return_value=[existing]):
                self.assertEqual([comment()], review.drop_already_commented([comment()], PR, {}))

    def test_deduplication_failure_prevents_publication(self):
        findings = [comment()]
        with patch.object(review, "fetch_bot_threads", side_effect=requests.ConnectionError):
            with self.assertRaises(requests.ConnectionError):
                review.drop_already_commented(findings, PR, {})

    def test_empty_review_and_rejected_inline_review_never_create_plain_comment(self):
        with patch.object(review.requests, "get") as get, patch.object(review.requests, "post") as post:
            self.assertFalse(review.post_review(PR, {}, "summary", []))
            get.assert_not_called()
            post.assert_not_called()
            get.return_value.json.return_value = PR
            post.return_value.raise_for_status.side_effect = requests.HTTPError("rejected")
            findings = [comment()]
            with self.assertRaises(requests.HTTPError):
                review.post_review(PR, {}, "summary", findings)
            self.assertEqual(1, post.call_count)
            self.assertTrue(post.call_args.args[0].endswith("/reviews"))

    def test_stale_head_is_not_reviewed(self):
        with patch.object(review.requests, "get") as get, patch.object(review.requests, "post") as post:
            get.return_value.json.return_value = {**PR, "head": {**PR["head"], "sha": "new-head"}}
            self.assertFalse(review.post_review(PR, {}, "summary", [comment()]))
            post.assert_not_called()

    def test_pmd_only_posts_priority_one_and_two(self):
        with tempfile.TemporaryDirectory() as directory:
            report = Path(directory) / "pmd.json"
            report.write_text(json.dumps({"files": [{"filename": PATH, "violations": [
                {"beginline": 10, "description": "Bug", "rule": "Bug", "priority": 2},
                {"beginline": 11, "description": "Style", "rule": "Style", "priority": 3},
            ]}]}))
            with patch.dict(os.environ, {"PMD_REPORT": str(report)}):
                self.assertEqual([10], [c["line"] for c in review.load_pmd_comments(FILES, set())])

    def test_invalid_model_output_is_not_a_successful_empty_review(self):
        chain = MagicMock()
        for output in ("invalid JSON", "{}", '{"comments": "invalid"}'):
            with self.subTest(output=output):
                chain.invoke.return_value = output
                deadline = time.monotonic() + 10
                with self.assertRaises(ValueError):
                    review.review_chunks(chain, [["diff"]], FILES, set(), deadline)

    def test_main_posts_at_most_five_findings_and_no_summary_only_review(self):
        for findings in ([], [comment(line) for line in range(10, 20)]):
            with self.subTest(count=len(findings)), tempfile.TemporaryDirectory() as directory:
                output = Path(directory) / "findings.json"
                with patch.dict(os.environ, {"REVIEW_FINDINGS": str(output), "GITHUB_OUTPUT": ""}), \
                        patch.object(review, "load_pull_request", return_value=PR), \
                        patch.object(review.requests, "get") as get, \
                        patch.object(review, "load_gitleaks_comments", return_value=[]), \
                        patch.object(review, "load_spotbugs_comments", return_value=[]), \
                        patch.object(review, "load_pmd_comments", return_value=[]), \
                        patch.object(review, "fetch_sonar_comments", return_value=[]), \
                        patch.object(review, "available_providers", return_value=["Ollama"]), \
                        patch.object(review, "parse_diff", return_value=FILES), \
                        patch.object(review, "review_with", return_value=(findings, 0)), \
                        patch.object(review, "fetch_bot_threads", return_value=[]), \
                        patch.object(review, "post_review", return_value=True) as post:
                    get.return_value.status_code = 200
                    review.main()
                    if findings:
                        self.assertEqual(5, len(post.call_args.args[3]))
                        self.assertNotIn("Generic summary", post.call_args.args[2])
                    else:
                        post.assert_not_called()
                    self.assertEqual(min(5, len(findings)), len(json.loads(output.read_text())))


class PullRequestTests(unittest.TestCase):
    def test_workflow_run_fetches_live_pr_and_rejects_ineligible_heads(self):
        with tempfile.TemporaryDirectory() as directory:
            event = Path(directory) / "event.json"
            event.write_text(json.dumps({"workflow_run": {
                "head_sha": "reviewed-sha", "pull_requests": [{"number": 7}]}}))
            env = {"GITHUB_EVENT_PATH": str(event), "GITHUB_REPOSITORY": "example/project",
                   "PR_NUMBER": "", "EXPECTED_HEAD_SHA": ""}
            with patch.dict(os.environ, env), patch.object(review.requests, "get") as get:
                for change in ({}, {"draft": True}, {"state": "closed"},
                               {"head": {**PR["head"], "sha": "new-head"}},
                               {"head": {**PR["head"], "repo": {"full_name": "fork/project"}}}):
                    with self.subTest(change=change):
                        get.return_value.json.return_value = {**PR, **change}
                        result = review.load_pull_request("test-token")
                        self.assertEqual(not change, result is not None)

    def test_skipped_chunks_are_not_recorded_as_complete_review(self):
        for skipped, expected in ((0, "complete=true"), (2, "complete=false")):
            with self.subTest(skipped=skipped), tempfile.TemporaryDirectory() as directory:
                output = Path(directory) / "output"
                with patch.dict(os.environ, {"REVIEW_FINDINGS": "", "GITHUB_OUTPUT": str(output)}), \
                        patch.object(review, "load_pull_request", return_value=PR), \
                        patch.object(review.requests, "get") as get, \
                        patch.object(review, "load_gitleaks_comments", return_value=[]), \
                        patch.object(review, "load_spotbugs_comments", return_value=[]), \
                        patch.object(review, "load_pmd_comments", return_value=[]), \
                        patch.object(review, "fetch_sonar_comments", return_value=[]), \
                        patch.object(review, "available_providers", return_value=["Ollama"]), \
                        patch.object(review, "parse_diff", return_value=FILES), \
                        patch.object(review, "review_with", return_value=([], skipped)), \
                        patch.object(review, "fetch_bot_threads", return_value=[]):
                    get.return_value.status_code = 200
                    review.main()
                self.assertIn(expected, output.read_text())


class FixTests(unittest.TestCase):
    def test_full_build_runs_tests_using_ci_command(self):
        with patch.object(fixer.subprocess, "run") as run:
            run.return_value.returncode = 1
            self.assertFalse(fixer.build_succeeds())
            run.assert_called_once_with(["mvn", "-B", "package", "--file", "pom.xml"])

    def test_only_newly_published_threads_can_be_fixed(self):
        with tempfile.TemporaryDirectory() as directory:
            findings = Path(directory) / "findings.json"
            marked = review.select_comments([comment()], FILES)
            findings.write_text(json.dumps(marked))
            with patch.dict(os.environ, {"REVIEW_FINDINGS": str(findings)}), \
                    patch.object(fixer, "fetch_bot_threads", return_value=[
                        thread(), thread(line=11, body=marked[0]["body"]),
                        thread(body=marked[0]["body"] + " **[Secret scan]**"),
                        thread(body=marked[0]["body"]),
                    ]):
                self.assertEqual([(PATH, 10, marked[0]["body"])], fixer.fixable_threads(PR, {}))

    def test_compile_failure_reverts_the_proposal(self):
        with tempfile.TemporaryDirectory(dir=ROOT) as directory:
            source = Path(directory) / "Example.java"
            source.write_text("original;\n")
            with patch.object(fixer, "propose_line", return_value="replacement;"), \
                    patch.object(fixer, "compiles", return_value=False):
                kept, paths = fixer.apply_fixes(None, [(str(source), 1, "finding")], time.monotonic() + 10)
            self.assertEqual((0, []), (kept, paths))
            self.assertEqual("original;\n", source.read_text())

    def test_no_commit_or_push_unless_build_passes_on_same_revision(self):
        for succeeds, latest, expected_push in (
                (False, PR, False), (True, None, False),
                (True, {**PR, "head": {**PR["head"], "sha": "new-head"}}, False),
                (True, PR, True)):
            with self.subTest(build=succeeds, latest=latest):
                events = []

                def git(*args, **kwargs):
                    events.append(args)
                    return "reviewed-sha" if args[0] == "rev-parse" else ""

                def build():
                    events.append(("build",))
                    return succeeds

                with patch.object(fixer, "load_pull_request", side_effect=[PR, latest]), \
                        patch.object(fixer, "git", side_effect=git), \
                        patch.object(fixer, "fix_rounds_used", return_value=0), \
                        patch.object(fixer, "fixable_threads", return_value=[(PATH, 10, "finding")]), \
                        patch.object(fixer, "build_llm", return_value=MagicMock()), \
                        patch.object(fixer, "apply_fixes", return_value=(1, [PATH])), \
                        patch.object(fixer, "build_succeeds", side_effect=build):
                    if expected_push:
                        fixer.main()
                    else:
                        with self.assertRaises(RuntimeError):
                            fixer.main()
                commits = [event for event in events if event[0] in ("commit", "push")]
                self.assertEqual(["commit", "push"] if expected_push else [], [event[0] for event in commits])
                if expected_push:
                    self.assertLess(events.index(("build",)), events.index(commits[0]))
                    self.assertIn(("add", "--", PATH), events)
                    self.assertEqual(("push", "origin", "HEAD:feature"), commits[1])

    def test_dirty_worktree_is_not_committed(self):
        with patch.object(fixer, "load_pull_request", return_value=PR), \
                patch.object(fixer, "git", return_value=" M unrelated.java"), \
                patch.object(fixer, "build_succeeds") as build:
            with self.assertRaises(RuntimeError):
                fixer.main()
            build.assert_not_called()

    def test_build_exception_does_not_commit_or_push(self):
        events = []

        def git(*args):
            events.append(args[0])
            return "reviewed-sha" if args[0] == "rev-parse" else ""

        with patch.object(fixer, "load_pull_request", return_value=PR), \
                patch.object(fixer, "git", side_effect=git), \
                patch.object(fixer, "fix_rounds_used", return_value=0), \
                patch.object(fixer, "fixable_threads", return_value=[(PATH, 10, "finding")]), \
                patch.object(fixer, "build_llm", return_value=MagicMock()), \
                patch.object(fixer, "apply_fixes", return_value=(1, [PATH])), \
                patch.object(fixer, "build_succeeds", side_effect=subprocess.TimeoutExpired("mvn", 1)):
            with self.assertRaises(subprocess.TimeoutExpired):
                fixer.main()
        self.assertNotIn("commit", events)
        self.assertNotIn("push", events)


class WorkflowEligibilityTests(unittest.TestCase):
    def test_eligibility_script_skips_duplicate_stale_bot_and_unreviewable_changes(self):
        trusted = Path(__file__).with_name("ai-pr-reviewer.yml")
        workflow = (trusted if trusted.exists() else ROOT / ".github/workflows/ai-pr-reviewer.yml").read_text()
        script = textwrap.dedent(re.search(r"script: \|\n((?: {12}[^\n]*\n|\n)+)", workflow).group(1))
        for case in ("eligible", "draft", "closed", "stale", "fork", "bot-fix", "reviewed", "docs", "removed-only"):
            with self.subTest(case=case):
                pr = copy.deepcopy(PR)
                run = {"head_sha": "reviewed-sha", "head_commit": {"message": "User change"}}
                statuses, files = [], [{"filename": PATH, "additions": 1}]
                if case == "draft":
                    pr["draft"] = True
                elif case == "closed":
                    pr["state"] = "closed"
                elif case == "stale":
                    run["head_sha"] = "old-head"
                elif case == "fork":
                    pr["head"]["repo"]["full_name"] = "fork/project"
                elif case == "bot-fix":
                    run["head_commit"]["message"] = "ai-fix: tested change"
                elif case == "reviewed":
                    statuses = [{"context": "AI PR Reviewer", "state": "success"}]
                elif case == "docs":
                    files = [{"filename": "docs/guide.md", "additions": 1}]
                elif case == "removed-only":
                    files[0]["additions"] = 0
                run["pull_requests"] = [{"number": 7}]
                harness = f"""
                    const pr = {json.dumps(pr)}, statuses = {json.dumps(statuses)}, files = {json.dumps(files)};
                    const outputs = {{}};
                    const context = {{repo: {{owner:'example', repo:'project'}}, payload: {{workflow_run: {json.dumps(run)}}}}};
                    const core = {{info: () => {{}}, setOutput: (key, value) => outputs[key] = value}};
                    const github = {{
                      rest: {{pulls: {{get: async () => ({{data: pr}}), listFiles: 'files'}},
                              repos: {{listCommitStatusesForRef: 'statuses'}}}},
                      paginate: async method => method === 'files' ? files : statuses
                    }};
                    process.env.GITHUB_REPOSITORY = 'example/project';
                    (async () => {{
                      {script}
                    }})().then(() => console.log(JSON.stringify(outputs)))
                      .catch(error => {{ console.error(error); process.exit(1); }});
                """
                result = subprocess.run(["node", "-e", harness], capture_output=True, text=True, check=True)
                self.assertEqual(case == "eligible", json.loads(result.stdout).get("review") == "true")


if __name__ == "__main__":
    unittest.main()
