#!/usr/bin/env python3
"""Deletes old test results from GitHub (the owner, Dec 2026: 197 of them had piled up).

Every test run leaves its pictures and logs on a branch of its own (screenshots-…, lint-…, device-…, and others made by hand). Such a
branch holds only results. It goes once it is DAYS old. Never deleted: a branch with code in it, whatever its name; the ones in
KEEP; anything of the iPhone version. When something can't be read, the branch stays.

  old_results.py --dry-run     says what would go
  old_results.py               deletes
"""
import datetime
import json
import os
import subprocess
import sys
import urllib.parse

REPO = os.environ.get("GITHUB_REPOSITORY", "to0olate2-wq/Project")
DAYS = 7

# The last results of main and of the emulators, and what the pages about the app are made from.
KEEP = {"main", "dev", "screenshots", "lint-main", "device-phone", "device-tv", "screenshots-readme-light", "lint-readme-light"}

# Any of these at the top of a branch: it holds code.
CODE = {".github", ".gitignore", "app", "ios", "stats", "tools", "gradle", "gradlew", "settings.gradle.kts", "build.gradle.kts", "CLAUDE.md", "README.md"}


def api(path, *more):
    out = subprocess.run(["gh", "api", f"repos/{REPO}/{path}", *more], check=True, capture_output=True, text=True).stdout
    return json.loads(out) if out.strip() else None


def branches():
    found, page = [], 1
    while True:
        part = api(f"branches?per_page=100&page={page}")
        found += [b["name"] for b in part]
        if len(part) < 100:
            return found
        page += 1


def only_results(files):
    """True for a branch whose top level ([files]: names) has no code. An empty answer is no answer."""
    return bool(files) and not any(f in CODE or f.endswith((".xcodeproj", ".kt", ".swift")) for f in files)


def goes(name, files, age_days):
    return name not in KEEP and "ios" not in name.lower() and age_days >= DAYS and only_results(files)


def main():
    dry = "--dry-run" in sys.argv
    now = datetime.datetime.now(datetime.timezone.utc)
    gone = 0
    for name in branches():
        if name in KEEP or "ios" in name.lower():
            continue
        try:
            commit = api("branches/" + urllib.parse.quote(name, safe=""))["commit"]["commit"]
            when = datetime.datetime.fromisoformat(commit["committer"]["date"].replace("Z", "+00:00"))
            age = (now - when).total_seconds() / 86400
            if age < DAYS:
                continue
            files = [f["path"] for f in api("git/trees/" + commit["tree"]["sha"])["tree"]]
            if not goes(name, files, age):
                continue
            if not dry:
                api("git/refs/heads/" + urllib.parse.quote(name), "-X", "DELETE")
            gone += 1
            print(("would delete " if dry else "deleted ") + f"{name} ({age:.0f} days old)")
        except (subprocess.CalledProcessError, KeyError, ValueError, TypeError) as e:
            print(f"left {name}: {e}")
    print(f"{gone} old results " + ("would go" if dry else "deleted"))


if __name__ == "__main__":
    main()
