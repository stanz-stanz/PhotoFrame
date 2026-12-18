"""Writes the export fixtures (task 2.4, decision D-020).

Real photos are not committed: their XMP carries camera serial numbers, the
creator's name and edit history. These fixtures copy the layout that real
exported photos use for the fields the frame reads, checked with dump_meta.py:
  - one rdf:Description with the namespaces declared on it;
  - xmp:CreateDate and photoshop:DateCreated as attributes, with an offset;
  - dc:subject as an rdf:Bag of person keywords;
  - EXIF DateTimeOriginal, and no Orientation tag.
Names are invented. Each fixture is a valid 16x16 JPEG made with ffmpeg.

Usage: python3 scripts/fixtures/make_export_fixtures.py
Writes core/src/test/resources/fixtures/exports/*.jpg.
"""

import os
import struct
import subprocess
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "core", "src", "test", "resources", "fixtures", "exports")
XMP_HEADER = b"http://ns.adobe.com/xap/1.0/\x00"

# name: (dc:subject keywords, lr:hierarchicalSubject, capture time or None)
FIXTURES = {
    "one-person": (["Sam"], [], "2026-11-27T18:04:28"),
    "two-people": (["Sam", "Alex"], [], "2026-11-29T19:57:21"),
    "accented-name": (["José", "Inês"], [], "2026-12-09T17:08:28"),
    "hierarchical": (["Sam", "Family"], ["Family|Sam"], "2026-12-09T17:08:59"),
    "no-keywords": ([], [], "2026-11-27T18:09:41"),
    "no-date": (["Alex"], [], None),
}


def xmp(subjects, hierarchical, when):
    dates = ""
    if when:
        dates = f'\n    xmp:CreateDate="{when}+01:00"\n    photoshop:DateCreated="{when}+01:00"'
    body = ""
    if subjects:
        items = "".join(f"\n      <rdf:li>{s}</rdf:li>" for s in subjects)
        body += f"\n   <dc:subject>\n    <rdf:Bag>{items}\n    </rdf:Bag>\n   </dc:subject>"
    if hierarchical:
        items = "".join(f"\n      <rdf:li>{s}</rdf:li>" for s in hierarchical)
        body += f"\n   <lr:hierarchicalSubject>\n    <rdf:Bag>{items}\n    </rdf:Bag>\n   </lr:hierarchicalSubject>"
    packet = f"""<?xpacket begin="﻿" id="W5M0MpCehiHzreSzNTczkc9d"?>
<x:xmpmeta xmlns:x="adobe:ns:meta/">
 <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
  <rdf:Description rdf:about=""
    xmlns:xmp="http://ns.adobe.com/xap/1.0/"
    xmlns:dc="http://purl.org/dc/elements/1.1/"
    xmlns:photoshop="http://ns.adobe.com/photoshop/1.0/"
    xmlns:lr="http://ns.adobe.com/lightroom/1.0/"{dates}>{body}
  </rdf:Description>
 </rdf:RDF>
</x:xmpmeta>
<?xpacket end="w"?>"""
    return XMP_HEADER + packet.encode("utf-8")


def exif(when):
    """Big-endian TIFF: IFD0 with an Exif pointer, Exif IFD with DateTimeOriginal."""
    if not when:
        return None
    date = when.replace("-", ":").replace("T", " ").encode("ascii") + b"\x00"  # 20 bytes
    ifd0 = 8
    exif_ifd = ifd0 + 2 + 12 + 4
    date_at = exif_ifd + 2 + 12 + 4
    tiff = b"MM\x00\x2a" + struct.pack(">I", ifd0)
    tiff += struct.pack(">H", 1) + struct.pack(">HHII", 0x8769, 4, 1, exif_ifd) + struct.pack(">I", 0)
    tiff += struct.pack(">H", 1) + struct.pack(">HHII", 0x9003, 2, len(date), date_at) + struct.pack(">I", 0)
    tiff += date
    return b"Exif\x00\x00" + tiff


def segment(payload):
    return b"\xff\xe1" + struct.pack(">H", len(payload) + 2) + payload


def tiny_jpeg(work):
    path = os.path.join(work, "base.jpg")
    subprocess.run(
        ["ffmpeg", "-loglevel", "error", "-y", "-f", "lavfi", "-i", "color=c=0x806040:s=16x16", "-frames:v", "1", path],
        check=True,
    )
    return open(path, "rb").read()


def main():
    os.makedirs(OUT, exist_ok=True)
    with tempfile.TemporaryDirectory() as work:
        base = tiny_jpeg(work)
    assert base[:2] == b"\xff\xd8"
    for name, (subjects, hierarchical, when) in FIXTURES.items():
        app1 = b""
        e = exif(when)
        if e:
            app1 += segment(e)
        if subjects or hierarchical or when:
            app1 += segment(xmp(subjects, hierarchical, when))
        with open(os.path.join(OUT, f"{name}.jpg"), "wb") as f:
            f.write(base[:2] + app1 + base[2:])
        print(f"wrote {name}.jpg")


if __name__ == "__main__":
    main()
