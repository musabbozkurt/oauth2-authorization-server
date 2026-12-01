"""Apply new review findings, then require a full Maven build before committing or pushing."""
import json
import os
import re
import subprocess
import time
from langchain_core.output_parsers import StrOutputParser
from langchain_core.prompts import ChatPromptTemplate
from pathlib import Path

from review_agent import BOT_LOGINS, parse_json, available_providers, build_llm, fetch_bot_threads, load_pull_request

COMMIT_PREFIX = "ai-fix:"
MAX_ROUNDS = 2  # fix commits per PR, prevents endless fix -> review -> fix loops
MAX_FIXES = 8  # fixes kept per run
SKIP_TOPICS = ("Secret scan", "HardcodedSecret", "Hardcoded")  # secrets must be rotated by a human
CONTEXT = 3
FIX_SCHEMA = {"type": "object", "properties": {"new": {"type": "string"}}, "required": ["new"]}
FIX_PROMPT = ("You fix ONE code review finding in Java code. You get the review comment and the numbered code around "
              "the flagged line. Reply with JSON {{\"new\": \"<replacement for the flagged line only>\"}} containing "
              "the corrected code for that single line, without line numbers or indentation. If the line cannot be "
              "fixed safely on its own, reply {{\"new\": \"\"}}.")


def git(*args, check=True):
    """Run a git command and return its stdout."""
    return subprocess.run(["git", *args], check=check, capture_output=True, text=True).stdout.strip()


def fix_rounds_used(pr):
    """Number of ai-fix commits already on this branch compared to the base."""
    log = git("log", f"{pr['base']['sha']}..HEAD", "--format=%s")
    return sum(1 for subject in log.splitlines() if subject.startswith(COMMIT_PREFIX))


def fixable_threads(pr, headers):
    """Only new findings published by this run, not the backlog of historical bot comments."""
    findings_path = os.environ["REVIEW_FINDINGS"]
    with open(findings_path) as findings:
        allowed = {(c["path"], c["line"]): marker.group() for c in json.load(findings)
                   if (marker := re.search(r"<!-- ai-finding:[a-f0-9]+ -->", c["body"]))}
    if not allowed:
        return []
    threads = []
    for t in fetch_bot_threads(pr, headers):
        comments = t["comments"]["nodes"]
        author = (comments[0]["author"] or {}).get("login") if comments else None
        body = comments[0]["body"] if comments else ""
        if (author in BOT_LOGINS and not t["isResolved"] and not t["isOutdated"] and t.get("line")
                and allowed.get((t["path"], t["line"]), "\0") in body
                and t["path"].endswith(".java") and not any(topic in body for topic in SKIP_TOPICS)):
            threads.append((t["path"], t["line"], body))
    unique = {(path, line): (path, line, body) for path, line, body in threads}  # one try per line
    return list(unique.values())


RULE_FIXES = {
    # "x.equals("a")" -> ""a".equals(x)" (null-safe)
    "LiteralsFirstInComparisons": (re.compile(r'(\b[\w.()]+?)\.(equals|equalsIgnoreCase)\(("[^"]*")\)'), r'\3.\2(\1)'),
    # unused catch parameter -> unnamed variable (Java 22+)
    "UnusedCatchParameter": (re.compile(r'catch \(([\w.| ]+?) \w+\)'), r'catch (\1 _)'),
}


def rule_fix(line_text, body):
    """Deterministic fix for well-known rules, which is faster and safer than asking the model; None if none applies."""
    for rule, (pattern, replacement) in RULE_FIXES.items():
        if f"`{rule}`" in body and pattern.search(line_text):
            return pattern.sub(replacement, line_text, count=1)
    return None


def propose_line(chain, lines, line, body):
    """Return a replacement for one line: a deterministic rule fix first, otherwise the model's proposal, or None."""
    fixed = rule_fix(lines[line - 1], body)
    if fixed and fixed != lines[line - 1]:
        return fixed
    start = max(1, line - CONTEXT)
    window = "\n".join(f"{n}: {lines[n - 1]}" for n in range(start, min(len(lines), line + CONTEXT) + 1))
    raw = chain.invoke({"comment": body[:800], "line": line, "code": window})
    try:
        new = parse_json(raw).get("new", "").rstrip()
    except AttributeError:
        return None
    return new if new.strip() and new.strip() != lines[line - 1].strip() and "\n" not in new else None


def compiles():
    """True if the project still compiles."""
    result = subprocess.run(["mvn", "-q", "-B", "-DskipTests", "compile"], capture_output=True, text=True)
    if result.returncode:
        print((result.stdout + result.stderr)[-8000:], flush=True)
    return result.returncode == 0


def build_succeeds():
    """Run the same Maven package/test build as CI against the unpushed fixes."""
    print("Running the full Maven build, including tests, before any commit or push.", flush=True)
    return subprocess.run(["mvn", "-B", "package", "--file", "pom.xml"]).returncode == 0


def apply_fixes(chain, threads, deadline):
    """Apply compile-checked proposals from bottom to top so locations remain valid."""
    kept, changed_paths = 0, set()
    for path, line, body in sorted(threads, key=lambda thread: (thread[0], -thread[1])):
        if kept >= MAX_FIXES or time.monotonic() > deadline:
            print("Time budget used up; remaining comments are left for a human.")
            break
        candidate = Path(path)
        if candidate.is_symlink() or not candidate.resolve().is_relative_to(Path.cwd()):
            raise ValueError(f"Refusing a fix outside the checked-out source tree: {path}")
        with open(candidate) as f:
            original = f.read()
        lines = original.split("\n")
        if line < 1 or line > len(lines):
            continue
        new = propose_line(chain, lines, line, body)
        if not new:
            print(f"{path}:{line}: no safe fix proposed.")
            continue
        indent = lines[line - 1][:len(lines[line - 1]) - len(lines[line - 1].lstrip())]
        lines[line - 1] = indent + new.strip()
        with open(path, "w") as f:
            f.write("\n".join(lines))
        if compiles():
            print(f"{path}:{line}: fixed.")
            kept += 1
            changed_paths.add(path)
        else:
            print(f"{path}:{line}: fix does not compile; reverted.")
            with open(path, "w") as f:
                f.write(original)
    return kept, sorted(changed_paths)


def main():
    """Push only new compile-checked fixes after the full build passes on the same PR revision."""
    token = os.getenv("GITHUB_TOKEN")
    pr = load_pull_request(token)
    if not pr:
        return
    if git("status", "--porcelain", "--untracked-files=no"):
        raise RuntimeError("The tracked worktree is dirty; refusing to auto-fix unrelated changes.")
    if git("rev-parse", "HEAD") != pr["head"]["sha"]:
        raise RuntimeError("Checkout does not match the reviewed PR revision.")
    if fix_rounds_used(pr) >= MAX_ROUNDS:
        print(f"Already {MAX_ROUNDS} fix rounds on this PR; leaving the rest to a human.")
        return
    headers = {"Authorization": f"Bearer {token}", "Accept": "application/vnd.github+json"}
    threads = fixable_threads(pr, headers)
    print(f"{len(threads)} open comment(s) to try.", flush=True)
    if not threads:
        print("No fixable review comments.")
        return

    chain = ChatPromptTemplate.from_messages([
        ("system", FIX_PROMPT),
        ("user", "Review comment:\n{comment}\n\nFlagged line: {line}\n{code}"),
    ]) | build_llm(available_providers()[0], schema=FIX_SCHEMA) | StrOutputParser()
    kept, changed_paths = apply_fixes(chain, threads, time.monotonic() + float(os.getenv("FIX_TIME_BUDGET", "90")))
    if not kept:
        print("No fixes kept.")
        return

    git("add", "--", *changed_paths)
    tested_tree = git("write-tree")
    if not build_succeeds():
        raise RuntimeError("Maven build failed; fixes were not committed or pushed.")
    latest = load_pull_request(token)
    if not latest or latest["head"]["sha"] != pr["head"]["sha"]:
        raise RuntimeError("The PR changed during the build; fixes were not committed or pushed.")
    # Do not publish a tree that differs from the one Maven tested.
    git("diff", "--exit-code")
    if git("write-tree") != tested_tree or git("rev-parse", "HEAD") != pr["head"]["sha"]:
        raise RuntimeError("The staged tree or HEAD changed during the build; fixes were not committed or pushed.")
    git("config", "user.name", "ai-review-bot[bot]")
    git("config", "user.email", "ai-review-bot[bot]@users.noreply.github.com")
    git("commit", "-m", f"{COMMIT_PREFIX} apply {kept} automatic fix(es) for review comments\n\n"
                        "Co-authored-by: Copilot <223556219+Copilot@users.noreply.github.com>")
    git("push", "origin", f"HEAD:{pr['head']['ref']}")
    print(f"Pushed {kept} build-tested fix(es); bot commits do not trigger another AI review.")


if __name__ == "__main__":
    main()
