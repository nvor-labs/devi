#!/usr/bin/env python3
"""Prints a Markdown table of line and branch coverage, a row for each Kover XML report given."""

import sys
import xml.etree.ElementTree as ElementTree


def share(counters, kind):
    missed, covered = counters.get(kind, (0, 0))
    total = missed + covered
    return f"{100 * covered / total:.1f}% ({covered}/{total})" if total else "–"


print("| Module | Lines | Branches |")
print("| --- | --- | --- |")
for path in sys.argv[1:]:
    # The report's own counters, for everything in it, are the root's direct children.
    counters = {
        counter.get("type"): (int(counter.get("missed")), int(counter.get("covered")))
        for counter in ElementTree.parse(path).getroot().findall("counter")
    }
    module = path.split("/build/")[0]
    print(f"| `{module}` | {share(counters, 'LINE')} | {share(counters, 'BRANCH')} |")
