"""Check the inventory for this release. --release adds fail-closed acceptance checks."""
from pathlib import Path
import json
import argparse
import hashlib

root = Path(__file__).resolve().parents[1]
plan = json.loads((root / "docs/acceptance-5.6.21.json").read_text(encoding="utf-8"))
args = argparse.ArgumentParser(description=__doc__)
args.add_argument("--release", action="store_true")
args.add_argument("--inventory", action="store_true", help="List every implementation and acceptance gap")
args.add_argument("--scope", type=Path, help="Compare the clause texts to the original owner document")
options = args.parse_args()
release = options.release
counts = dict(BASE=1, CONN=1, CARD=10, BID=5, BOARD=9, PUZZLE=7, PARTY=19,
              TRAD=5, BUILDER=5, CUP=6, CLUB=5, TOOL=9, AI=4, UX=7, PRO=3, RELEASE=5)


def check(valid, error):
    if not valid:
        raise SystemExit(error)


check(plan["target"] == "5.6.21" and plan["base"] == "1a6992db6aba81555627411975c02fcffd522d9c", "Unexpected target or baseline")
rows, clauses = plan["requirements"], plan["clauses"]
ids = {f"{key}-{i:02}" for key, n in counts.items() for i in range(1, n+1)}
check(len(rows) == len(ids) and {r["id"] for r in rows} == ids, "Check missing or duplicate scope IDs")
actual = '\n'.join(c["id"]+' '+c["requirement"] for c in clauses)
check(hashlib.sha256(actual.encode()).hexdigest() == "10e3026e4d1a9e13bcb5900700a8b3eec9479f350138fea83cdf2322fef9b60d", "Owner scope changed. Review before updating the checksum.")
check(len({c["id"] for c in clauses}) == len(clauses), "Repeated clause ID")
if options.scope:
    lines = options.scope.read_text(encoding="utf-8").splitlines()
    for item in clauses:
        line = int(item["id"][1:])
        check(1 <= line <= len(lines) and lines[line - 1].strip() == item["requirement"],
              "Original scope differs at " + item["id"])
    print(len(clauses), "clauses match the original document")
checks = {r["id"]: r for r in plan["checks"]}
expected = {"baseline", "php", "database", "android", "pwa", "hardware", "signing", "windows", "bridge"}
check(len(checks) == len(plan["checks"]) and expected <= checks.keys(), "Missing or duplicate test record")
for row in rows:
    check(set(row["build"] or []) <= checks.keys(), "Unknown check for " + row["id"])
    check(row["modes"] and row["title"], row["id"])
    for filename in row["source"] + row["tests"]:
        path = (root / filename).resolve()
        check(root in path.parents and path.is_file(), filename)
    if row["status"] in ("PASS", "PARTIAL"):
        check(row["source"] and row["tests"] and row["build"], "Evidence missing for " + row["id"])
    if row["status"] != "PASS":
        check(row["limit"], "Missing limitation for " + row["id"])
for item in clauses + rows:
    check(item["status"] in ("PASS", "PARTIAL", "FAIL", "NOT RUN"), item["id"])
for item in clauses:
    check(set(item.get("areas", [])) <= ids, item["id"])
    if item["status"] in ("PASS", "PARTIAL"):
        check(item.get("areas") and item.get("evidence"), "Missing proof for " + item["id"])
    if "implementation" in item:
        check(item["implementation"] in ("in_progress", "no_dedicated_implementation_found", "unverified", "complete")
              and item.get("implementation_evidence"), "Missing implementation review for " + item["id"])
        if item["implementation"] == "complete":
            check(item["status"] == "PASS", "Unverified completion for " + item["id"])
blocked = sum(x["status"] != "PASS" for x in rows + clauses)
print(len(rows), "areas,", len(clauses), "clauses,", blocked, "awaiting full acceptance")
for group in (rows, clauses):
    print(", ".join(f"{status}: {sum(item['status'] == status for item in group)}" for status in ("PASS", "PARTIAL", "FAIL", "NOT RUN")))
if options.inventory:
    for label in ("in_progress", "no_dedicated_implementation_found", "unverified", "complete"):
        matching = [r for r in rows if r.get("implementation") == label]
        print(label, len(matching))
        for row in matching:
            print(row["id"], row["title"], row["status"], row.get("limit", ""))
    for item in clauses:
        print(item["id"], item["status"], item.get("implementation", "review_pending"),
              ",".join(item.get("areas", [])), item["requirement"], item.get("implementation_evidence", ""),
              item.get("evidence", ""))
if release or plan["release"]:
    check(not blocked and plan["release"] is True, "Release blocked")
    check(all(x["status"] == "PASS" for x in plan["checks"]), "Unverified test evidence")
