"""Write JUnit summaries without properties, output, failure text, or attachments."""

import argparse
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("output")
parser.add_argument("inputs", nargs="+")
args = parser.parse_args()

evidence = ET.Element("testsuites")
totals = dict.fromkeys(("tests", "failures", "errors", "skipped"), 0)
for filename in args.inputs:
    root = ET.parse(filename).getroot()
    suites = [root] if root.tag == "testsuite" else root.findall("testsuite")
    for suite in suites:
        clean = ET.SubElement(evidence, "testsuite", {
            name: suite.attrib[name]
            for name in ("name", "tests", "failures", "errors", "skipped", "time")
            if name in suite.attrib
        })
        for name in totals:
            totals[name] += int(suite.get(name, "0"))
        for case in suite.findall("testcase"):
            element = ET.SubElement(clean, "testcase", {
                name: case.attrib[name]
                for name in ("name", "classname", "time")
                if name in case.attrib
            })
            for status in ("failure", "error", "skipped"):
                if case.find(status) is not None:
                    ET.SubElement(element, status)

if not totals["tests"]:
    raise SystemExit("No tests found in JUnit evidence.")
evidence.attrib.update({name: str(value) for name, value in totals.items()})
ET.indent(evidence)
ET.ElementTree(evidence).write(args.output, encoding="utf-8", xml_declaration=True)
