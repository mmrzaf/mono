"""Markdown summaries of a CI run, written to the job summary."""

import glob
import os
import sys
import xml.etree.ElementTree as ET


def tests(directory):
    total = failed = skipped = 0
    seconds = 0.0
    rows = []
    for path in sorted(glob.glob(f"{directory}/*.xml")):
        suite = ET.parse(path).getroot()
        n, f, k = (int(suite.get(a, 0)) for a in ("tests", "failures", "skipped"))
        f += int(suite.get("errors", 0))
        t = float(suite.get("time", 0))
        total, failed, skipped, seconds = total + n, failed + f, skipped + k, seconds + t
        rows.append(f"| {suite.get('name', path).rsplit('.', 1)[-1]} | {n} | {f} | {t:.2f} s |")
    print("### Unit tests\n")
    print(f"{total} run, {failed} failed, {skipped} skipped in {seconds:.1f} s\n")
    print("| Suite | Tests | Failed | Time |\n|---|---|---|---|")
    print("\n".join(rows))


def lint(report):
    issues = ET.parse(report).getroot().findall("issue")
    counts = {}
    for issue in issues:
        counts[issue.get("severity")] = counts.get(issue.get("severity"), 0) + 1
    print("### Lint\n")
    print(", ".join(f"{n} {s.lower()}" for s, n in sorted(counts.items())) or "No findings")
    for issue in issues:
        where = issue.find("location")
        print(f"- {issue.get('severity')}: {issue.get('id')} at {where.get('file')}:{where.get('line')}")


def build(directory):
    print("### APK sizes\n")
    print("| File | Size |\n|---|---|")
    for path in sorted(glob.glob(f"{directory}/*/*.apk")):
        print(f"| {os.path.relpath(path, directory)} | {os.path.getsize(path) / 1e6:.2f} MB |")


if __name__ == "__main__":
    kind, path = sys.argv[1:3]
    # A failed build leaves nothing to summarise, and the failure itself is already reported.
    if glob.glob(path):
        {"tests": tests, "lint": lint, "build": build}[kind](path)
