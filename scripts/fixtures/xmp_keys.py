"""Lists the XMP property names (not values) in JPEG files, to check what a
fixture would carry before it is committed (task 2.4).

Usage: python3 scripts/fixtures/xmp_keys.py <file.jpg>...
"""

import sys
import xml.etree.ElementTree as ET

from dump_meta import XMP_HEADER, segments


def keys(path):
    data = open(path, "rb").read()
    names = set()
    for marker, payload in segments(data):
        if marker == 0xE1 and payload.startswith(XMP_HEADER):
            root = ET.fromstring(payload[len(XMP_HEADER) :])
            for elem in root.iter():
                names.add(elem.tag)
                names.update(elem.attrib)
    return sorted(names)


if __name__ == "__main__":
    for p in sys.argv[1:]:
        print(f"== {p}")
        for k in keys(p):
            print(k)
