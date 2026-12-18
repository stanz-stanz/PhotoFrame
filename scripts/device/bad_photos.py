"""Writes two broken photos for scripts/device/check-acceptance.sh:
  bad-xmp.jpg    a valid image whose XMP block is malformed XML;
  garbage.jpg    bytes that are not an image, which can't be decoded (a JPEG
                 cut short after its header still decodes on Android, in grey).

Usage: python3 scripts/device/bad_photos.py <good.jpg> <out dir>
"""

import os
import struct
import sys

XMP_HEADER = b"http://ns.adobe.com/xap/1.0/\x00"


def main(argv):
    if len(argv) != 2:
        print(__doc__, file=sys.stderr)
        return 2
    good = open(argv[0], "rb").read()
    payload = XMP_HEADER + b'<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF><dc:subject>broken'
    app1 = b"\xff\xe1" + struct.pack(">H", len(payload) + 2) + payload
    with open(os.path.join(argv[1], "bad-xmp.jpg"), "wb") as f:
        f.write(good[:2] + app1 + good[2:])
    with open(os.path.join(argv[1], "garbage.jpg"), "wb") as f:
        f.write(b"not an image " * 100)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
