#!/usr/bin/env python3
"""Prints the centre "x y" of the first node in a uiautomator dump that matches.

Usage: ui_find.py <dump.xml> <text|desc|class|text-contains> <value>
text-contains ignores case (buttons show their text in capitals). Exits 1 when
no node matches. Used by device scripts to tap views by label.
"""
import re
import sys
import xml.etree.ElementTree as ET

ATTRIBUTES = {"text": "text", "desc": "content-desc", "class": "class", "text-contains": "text"}


def main() -> int:
    if len(sys.argv) != 4 or sys.argv[2] not in ATTRIBUTES:
        print(__doc__, file=sys.stderr)
        return 2
    path, kind, value = sys.argv[1:]
    attribute = ATTRIBUTES[kind]
    for node in ET.parse(path).iter("node"):
        actual = node.get(attribute, "")
        if actual == value or (kind == "text-contains" and value.casefold() in actual.casefold()):
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds", "")))
            print((x1 + x2) // 2, (y1 + y2) // 2)
            return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
