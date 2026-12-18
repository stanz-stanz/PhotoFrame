"""Reads raw `adb exec-out screencap` dumps (no -p) for device checks.

A raw dump is a 12-byte header (width, height, format as little-endian
uint32; some versions add a 4-byte colour space) followed by RGBA pixels.

Usage:
  python3 scripts/device/pixels.py centre <dump>          prints R G B of the centre pixel
  python3 scripts/device/pixels.py diff <dump> <dump>     prints how many pixels differ
  python3 scripts/device/pixels.py off <dump> R G B       prints how many pixels are not R G B
                                                          (+-24), in the top third and in all
  python3 scripts/device/pixels.py bright <dump>          prints how many pixels are near white
                                                          (all channels over 200)
"""

import struct
import sys


def load(path):
    data = open(path, "rb").read()
    width, height, _ = struct.unpack("<III", data[:12])
    header = len(data) - width * height * 4
    return width, height, data[header:]


def centre(path):
    w, h, px = load(path)
    i = ((h // 2) * w + w // 2) * 4
    return px[i], px[i + 1], px[i + 2]


def diff(a, b):
    _, _, pa = load(a)
    _, _, pb = load(b)
    return sum(1 for i in range(0, min(len(pa), len(pb)), 16) if pa[i : i + 3] != pb[i : i + 3]) * 4


def off(path, rgb):
    w, h, px = load(path)
    top, total = 0, 0
    for i in range(0, len(px), 16):  # every 4th pixel is enough
        p = px[i : i + 3]
        if any(abs(p[k] - rgb[k]) > 24 for k in range(3)):
            total += 1
            if (i // 4) // w < h // 3:
                top += 1
    return top * 4, total * 4


def bright(path):
    _, _, px = load(path)
    return sum(1 for i in range(0, len(px), 16) if px[i] > 200 and px[i + 1] > 200 and px[i + 2] > 200) * 4


def main(argv):
    if argv[:1] == ["centre"] and len(argv) == 2:
        print(*centre(argv[1]))
    elif argv[:1] == ["diff"] and len(argv) == 3:
        print(diff(argv[1], argv[2]))
    elif argv[:1] == ["bright"] and len(argv) == 2:
        print(bright(argv[1]))
    elif argv[:1] == ["off"] and len(argv) == 5:
        print(*off(argv[1], [int(v) for v in argv[2:5]]))
    else:
        print(__doc__, file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
