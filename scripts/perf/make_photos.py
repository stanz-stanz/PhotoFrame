"""Writes copies of a base JPEG with EXIF and XMP metadata (task 11.1).

Each copy gets, right after SOI:
  - an EXIF APP1 segment with Orientation 1 in IFD0 and DateTimeOriginal in
    the Exif sub-IFD (the tags the indexer reads, design D4);
  - an XMP APP1 segment with zero to two person keywords in dc:subject.

Dates and keywords are pseudo-random with a fixed seed, so runs repeat.

Usage: python3 scripts/perf/make_photos.py <base.jpg> <out_dir> <count>
"""

import datetime
import os
import random
import struct
import sys

PEOPLE = ["Sam", "Ben", "José", "Marta", "Lucía", "Tom"]
XMP_HEADER = b"http://ns.adobe.com/xap/1.0/\x00"


def exif_segment(taken: datetime.datetime) -> bytes:
    """APP1 'Exif' segment, big-endian TIFF, IFD0 -> Exif IFD."""
    date = taken.strftime("%Y:%m:%d %H:%M:%S").encode("ascii") + b"\x00"  # 20 bytes
    # TIFF header (8) + IFD0: count (2) + 2 entries (24) + next (4) = 38.
    exif_ifd_offset = 8 + 2 + 2 * 12 + 4
    # Exif IFD: count (2) + 1 entry (12) + next (4) = 18; the date follows.
    date_offset = exif_ifd_offset + 2 + 12 + 4
    tiff = b"MM" + struct.pack(">HI", 42, 8)
    tiff += struct.pack(">H", 2)
    tiff += struct.pack(">HHIHH", 0x0112, 3, 1, 1, 0)  # Orientation = 1
    tiff += struct.pack(">HHII", 0x8769, 4, 1, exif_ifd_offset)
    tiff += struct.pack(">I", 0)
    tiff += struct.pack(">H", 1)
    tiff += struct.pack(">HHII", 0x9003, 2, len(date), date_offset)
    tiff += struct.pack(">I", 0)
    tiff += date
    payload = b"Exif\x00\x00" + tiff
    return b"\xff\xe1" + struct.pack(">H", len(payload) + 2) + payload


def xmp_segment(keywords: list) -> bytes:
    items = "".join(f"<rdf:li>{k}</rdf:li>" for k in keywords)
    packet = (
        '<x:xmpmeta xmlns:x="adobe:ns:meta/">'
        '<rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">'
        '<rdf:Description rdf:about="" xmlns:dc="http://purl.org/dc/elements/1.1/">'
        f"<dc:subject><rdf:Bag>{items}</rdf:Bag></dc:subject>"
        "</rdf:Description></rdf:RDF></x:xmpmeta>"
    )
    payload = XMP_HEADER + packet.encode("utf-8")
    return b"\xff\xe1" + struct.pack(">H", len(payload) + 2) + payload


def main() -> None:
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    base_path, out_dir, count = sys.argv[1], sys.argv[2], int(sys.argv[3])
    with open(base_path, "rb") as f:
        base = f.read()
    if base[:2] != b"\xff\xd8":
        sys.exit(f"{base_path} is not a JPEG")
    body = base[2:]
    rng = random.Random(11)
    start = datetime.datetime(2015, 1, 1)
    span = int((datetime.datetime(2026, 12, 1) - start).total_seconds())
    os.makedirs(out_dir, exist_ok=True)
    for i in range(count):
        taken = start + datetime.timedelta(seconds=rng.randrange(span))
        keywords = rng.sample(PEOPLE, rng.randrange(3))
        # 100 photos per folder, like a year/event layout.
        folder = os.path.join(out_dir, f"set{i // 100:03d}")
        os.makedirs(folder, exist_ok=True)
        with open(os.path.join(folder, f"photo{i:05d}.jpg"), "wb") as f:
            f.write(b"\xff\xd8" + exif_segment(taken) + xmp_segment(keywords) + body)
    print(f"wrote {count} photos to {out_dir}")


if __name__ == "__main__":
    main()
