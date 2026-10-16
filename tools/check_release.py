"""Checks a built release APK (or the .aab) for things Google Play rejects: native libraries that are not aligned for 16 KB memory pages.

usage:  python tools\\check_release.py app\\build\\outputs\\apk\\release\\app-release.apk

It reads only the file, so it needs nothing but Python. For the signature use apksigner (see docs/PUBLISHING.md).
"""
import struct
import sys
import zipfile

PAGE_16K = 0x4000


def alignments(data: bytes):
    is64 = data[4] == 2
    if is64:
        phoff, = struct.unpack_from("<Q", data, 0x20)
        phentsize, phnum = struct.unpack_from("<HH", data, 0x36)
    else:
        phoff, = struct.unpack_from("<I", data, 0x1C)
        phentsize, phnum = struct.unpack_from("<HH", data, 0x2A)
    found = []
    for i in range(phnum):
        off = phoff + i * phentsize
        p_type, = struct.unpack_from("<I", data, off)
        if p_type == 1:  # PT_LOAD: a part of the library that is mapped into memory
            found.append(struct.unpack_from("<Q", data, off + 0x30)[0] if is64 else struct.unpack_from("<I", data, off + 0x1C)[0])
    return found


def main(path: str) -> int:
    problems = 0
    count = 0
    with zipfile.ZipFile(path) as z:
        for info in z.infolist():
            if not info.filename.endswith(".so"):
                continue
            count += 1
            found = alignments(z.read(info))
            ok = bool(found) and min(found) >= PAGE_16K
            # only the 64-bit versions matter for 16 KB phones; the 32-bit ones always run with 4 KB pages
            must = "arm64" in info.filename or "x86_64" in info.filename
            status = "ok" if ok else ("NOT 16 KB ALIGNED" if must else "(32-bit, not needed)")
            print("%-22s %s  %s" % (status, info.filename, [hex(a) for a in found]))
            if must and not ok:
                problems += 1
    print("%d native librar%s checked, %d problem%s" % (count, "y" if count == 1 else "ies", problems, "" if problems == 1 else "s"))
    return 1 if problems else 0


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1]))
