"""Report and enforce Workbench coverage from the existing Maven JaCoCo XML reports."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

MODULES = {
    "pacos-base": "org/pacos/base/component/workbench",
    "pacos-common": "org/pacos/common/view/workbench",
    "pacos-core": "org/pacos/core/component/workbench",
}
MINIMUM = 80.0


def read_coverage(root, module, package):
    report = root / "modules" / module / "target/site/jacoco/jacoco.xml"
    packages = ET.parse(report).getroot().findall("package")
    classes = [
        cls
        for pkg in packages
        if pkg.attrib["name"] == package or pkg.attrib["name"].startswith(package + "/")
        for cls in pkg.findall("class")
    ]
    if not classes:
        raise ValueError(f"No Workbench classes in {report}")
    counters = {"LINE": [0, 0], "BRANCH": [0, 0]}
    for cls in classes:
        for counter in cls.findall("counter"):
            kind = counter.attrib["type"]
            if kind in counters:
                counters[kind][0] += int(counter.attrib["covered"])
                counters[kind][1] += int(counter.attrib["missed"])
        line = cls.find("counter[@type='LINE']")
        if line is not None and int(line.attrib["missed"]) > 0:
            print(f"  {cls.attrib['name']}: {line.attrib['missed']} uncovered lines")
    return counters


def percentage(counts):
    covered, missed = counts
    return 100 * covered / (covered + missed) if covered + missed else None


def main():
    root = Path(__file__).resolve().parents[1]
    failed = False
    rows = ["| Module | Line coverage | Branch coverage |", "|---|---:|---:|"]
    for module, package in MODULES.items():
        try:
            counters = read_coverage(root, module, package)
            line = percentage(counters["LINE"])
            branch = percentage(counters["BRANCH"])
            if line is None:
                raise ValueError("No executable lines in Workbench coverage")
            branch_text = "n/a" if branch is None else f"{branch:.2f}%"
            rows.append(f"| {module} | {line:.2f}% | {branch_text} |")
            failed |= line < MINIMUM
        except (OSError, ET.ParseError, ValueError) as error:
            print(f"{module}: {error}", file=sys.stderr)
            rows.append(f"| {module} | unavailable | unavailable |")
            failed = True
    summary = "\n".join(rows) + "\n\nMinimum line coverage per Workbench module: 80%.\n"
    print(summary)
    output = root / "target/workbench-coverage-summary.md"
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(summary, encoding="utf-8")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
