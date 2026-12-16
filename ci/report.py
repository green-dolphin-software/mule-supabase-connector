"""Print pass/fail per test from surefire XML reports. Names only: no output, messages or values are printed."""
import glob, sys, xml.etree.ElementTree as ET
bad = total = 0
for pattern in sys.argv[1:]:
    for f in glob.glob(pattern, recursive=True):
        for case in ET.parse(f).getroot().iter("testcase"):
            kids = {k.tag for k in case}
            state = "FAIL" if kids & {"failure", "error"} else "SKIPPED" if "skipped" in kids else "PASS"
            bad += state != "PASS"
            total += 1
            print(f"{state:8} {case.get('name')}")
print(f"{total} tests, {bad} not passing")
sys.exit(1 if bad or not total else 0)
