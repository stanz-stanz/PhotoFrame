"""Dumps the metadata the frame reads from JPEG files (task 2.4, design D4).

For each file: the XMP dc:subject keywords, lr:hierarchicalSubject, the XMP
dates, and the EXIF DateTimeOriginal and Orientation. Standard library only.

Usage: python3 -I scripts/fixtures/dump_meta.py <file.jpg>...
"""

import struct
import sys
import xml.etree.ElementTree as ET

NS = {
    "x": "adobe:ns:meta/",
    "rdf": "http://www.w3.org/1999/02/22-rdf-syntax-ns#",
    "dc": "http://purl.org/dc/elements/1.1/",
    "lr": "http://ns.adobe.com/lightroom/1.0/",
    "xmp": "http://ns.adobe.com/xap/1.0/",
    "photoshop": "http://ns.adobe.com/photoshop/1.0/",
}
XMP_HEADER = b"http://ns.adobe.com/xap/1.0/\x00"


def segments(data):
    """Yields (marker, payload) for the JPEG header segments up to SOS."""
    if data[:2] != b"\xff\xd8":
        raise ValueError("not a JPEG")
    pos = 2
    while pos + 4 <= len(data):
        if data[pos] != 0xFF:
            raise ValueError(f"no marker at {pos}")
        marker = data[pos + 1]
        if marker == 0xDA:
            return
        length = struct.unpack(">H", data[pos + 2 : pos + 4])[0]
        yield marker, data[pos + 4 : pos + 2 + length]
        pos += 2 + length


def exif_fields(tiff):
    """Returns (DateTimeOriginal, Orientation) from a TIFF block."""
    order = "<" if tiff[:2] == b"II" else ">"

    def ifd(offset):
        count = struct.unpack(order + "H", tiff[offset : offset + 2])[0]
        for i in range(count):
            entry = tiff[offset + 2 + 12 * i : offset + 14 + 12 * i]
            tag, typ, n = struct.unpack(order + "HHI", entry[:8])
            yield tag, typ, n, entry[8:12]

    ifd0 = struct.unpack(order + "I", tiff[4:8])[0]
    orientation, date, exif_ifd = None, None, None
    for tag, typ, n, value in ifd(ifd0):
        if tag == 0x0112:
            orientation = struct.unpack(order + "H", value[:2])[0]
        elif tag == 0x8769:
            exif_ifd = struct.unpack(order + "I", value)[0]
    if exif_ifd is not None:
        for tag, typ, n, value in ifd(exif_ifd):
            if tag == 0x9003:
                start = struct.unpack(order + "I", value)[0]
                date = tiff[start : start + n].rstrip(b"\x00").decode("ascii", "replace")
    return date, orientation


def xmp_fields(packet):
    root = ET.fromstring(packet)
    subject = [li.text or "" for li in root.iterfind(".//dc:subject//rdf:li", NS)]
    hierarchical = [li.text or "" for li in root.iterfind(".//lr:hierarchicalSubject//rdf:li", NS)]
    dates = {}
    for desc in root.iterfind(".//rdf:Description", NS):
        for key in ("xmp:CreateDate", "photoshop:DateCreated"):
            prefix, local = key.split(":")
            attr = desc.get("{%s}%s" % (NS[prefix], local))
            elem = desc.find(key, NS)
            value = attr if attr is not None else (elem.text if elem is not None else None)
            if value:
                dates[key] = value
    return subject, hierarchical, dates


def dump(path):
    data = open(path, "rb").read()
    print(f"== {path}")
    found_xmp = False
    for marker, payload in segments(data):
        if marker == 0xE1 and payload.startswith(b"Exif\x00\x00"):
            date, orientation = exif_fields(payload[6:])
            print(f"EXIF DateTimeOriginal: {date}")
            print(f"EXIF Orientation: {orientation}")
        elif marker == 0xE1 and payload.startswith(XMP_HEADER):
            found_xmp = True
            subject, hierarchical, dates = xmp_fields(payload[len(XMP_HEADER) :])
            print(f"XMP dc:subject: {subject}")
            print(f"XMP lr:hierarchicalSubject: {hierarchical}")
            print(f"XMP dates: {dates}")
    if not found_xmp:
        print("XMP: none")


def main(argv):
    if not argv:
        print(__doc__.strip().splitlines()[-1], file=sys.stderr)
        return 2
    for path in argv:
        dump(path)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
