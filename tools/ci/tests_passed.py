#!/usr/bin/env python3
"""Did every test run and pass? Read from Gradle's own results, for the release (build.yml, "release").

    tests_passed.py <results folder> <outcome of the step that ran them> <the [only …] filter, or empty>

Prints one line saying what it found. Exit code 0: all ran and passed. 1: a release must be held back.
"""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def verdict(folder, outcome, only=""):
    """(passed, what to say)"""
    total = skipped = 0
    bad = []
    files = sorted(Path(folder).rglob("TEST-*.xml")) if Path(folder).is_dir() else []
    for f in files:
        try:
            suite = ET.parse(f).getroot()
            total += int(suite.get("tests", 0))
            skipped += int(suite.get("skipped", 0))
        except (ET.ParseError, ValueError):
            bad.append(f"{f.name} (cut off)")
            continue
        named = [
            f"{(c.get('classname') or '').rsplit('.', 1)[-1]}.{c.get('name')}"
            for c in suite.iter("testcase")
            if c.find("failure") is not None or c.find("error") is not None
        ]
        # A class that fails before its first test has a count and no test case.
        if not named and int(suite.get("failures", 0)) + int(suite.get("errors", 0)) > 0:
            named = [suite.get("name", f.name)]
        bad += named
    ran = f"{total - skipped} tests ran, {skipped} skipped"
    if bad:
        more = f" and {len(bad) - 10} more" if len(bad) > 10 else ""
        return False, f"{len(bad)} failed: {', '.join(bad[:10])}{more} ({ran})"
    if total - skipped <= 0:
        return False, "no test has run (the tests didn't compile, or the run was cut off)"
    if outcome != "success":
        return False, f"the run didn't finish: {outcome or 'unknown'} ({ran} before that)"
    if only.strip():
        return False, f"only some of the tests were asked for: {only.strip()} ({ran})"
    return True, f"all passed ({ran})"


if __name__ == "__main__":
    passed, words = verdict(*(sys.argv[1:4] + [""] * 3)[:3])
    print(words)
    sys.exit(0 if passed else 1)
