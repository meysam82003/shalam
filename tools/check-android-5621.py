"""Report Android test counts, manifest versions and signer fingerprints for internal builds."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
build = root / "app/build"
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--tests-only", action="store_true", help="Do not pair new results with an older APK")
parser.add_argument("--minimum", type=int, default=145, help="Minimum executed tests per flavor")
parser.add_argument("--tools", type=Path, default=Path(os.getenv("ANDROID_HOME", "")) / "build-tools/35.0.0")
args = parser.parse_args()


def check(value, message):
    if not value:
        raise SystemExit(message)


def report(flavor):
    results = build / "test-results" / f"test{flavor.title()}ReleaseUnitTest"
    suites = [ET.parse(f).getroot() for f in results.glob("TEST-*.xml")]
    totals = {key: sum(int(s.attrib[key]) for s in suites)
              for key in ("tests", "failures", "errors", "skipped")}
    check(totals["tests"] >= max(args.minimum, 1) and not any(
        totals[k] for k in ("failures", "errors", "skipped")), f"{flavor}: {totals}")
    if args.tests_only:
        return dict(flavor=flavor, unit=totals)

    folder = build / "outputs/apk" / flavor / "release"
    metadata = json.loads((folder / "output-metadata.json").read_text())
    entry, = metadata["elements"]
    apk = (folder / entry["outputFile"]).resolve()
    check(apk.parent == folder.resolve() and apk.suffix == ".apk", "Unexpected APK output path")
    package = "com.meysam.divanemtiaz" + (".site" if flavor == "direct" else "")
    badging = subprocess.check_output([args.tools / "aapt", "dump", "badging", apk], text=True)
    header = dict(re.findall(r"(\w+)='([^']*)'", badging.splitlines()[0]))
    check(header["name"] == metadata["applicationId"] == package and
          header["versionName"] == entry["versionName"] == "5.6.21" and
          int(header["versionCode"]) == entry["versionCode"] == 48, f"{flavor}: unexpected manifest")
    cert = subprocess.check_output([args.tools / "apksigner", "verify", "--print-certs", apk], text=True)
    digests = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})", cert)
    check(len(digests) == 1, f"{flavor}: expected a single signer")
    label = "Android Debug" if "CN=Android Debug" in cert else "identity not verified"
    return dict(file=apk.name, version=entry["versionName"], code=entry["versionCode"], package=package,
                bytes=apk.stat().st_size, sha256=hashlib.sha256(apk.read_bytes()).hexdigest(),
                signature=label, certificate_sha256=digests[0].lower(), unit=totals)


reports = [report(f) for f in ("bazaar", "direct", "myket")]
if not args.tests_only:
    check(len({r["certificate_sha256"] for r in reports}) == 1, "Different signers across flavors")
print(json.dumps(reports, indent=2))
