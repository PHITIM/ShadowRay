"""Extract complete GeoSite/GeoIP protobuf entries from the pinned release."""
from pathlib import Path
import hashlib
import urllib.request

version = "202612112204"
root = Path(__file__).resolve().parents[1]
assets = root / "app/src/main/assets"


def varint(data, pos):
    value = 0
    for shift in range(0, 64, 7):
        byte = data[pos]
        pos += 1
        value |= (byte & 127) << shift
        if byte < 128:
            return value, pos
    raise ValueError("invalid protobuf varint")


def pack(file, digest, codes):
    src = root / "work" / file
    if not src.exists():
        src.parent.mkdir(exist_ok=True)
        urllib.request.urlretrieve(f"https://github.com/Loyalsoldier/v2ray-rules-dat/releases/download/{version}/{file}", src)
    data = src.read_bytes()
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError("wrong release or digest: " + file)
    i = 0
    entries = {}
    while i < len(data):
        start = i
        if data[i] != 10:
            raise ValueError("invalid list tag")
        length, pos = varint(data, i + 1)
        i = pos + length
        if data[pos] != 10 or i > len(data):
            raise ValueError("invalid code tag")
        size, pos = varint(data, pos + 1)
        code = data[pos:pos + size].decode().upper()
        if code in codes:
            entries[code] = data[start:i]
    if entries.keys() != set(codes):
        raise ValueError(entries.keys())
    output = b"".join(entries.values())
    (assets / file).write_bytes(output)
    print(file, len(output), hashlib.sha256(output).hexdigest())


pack("geoip.dat", "51f2d65dc6427334235b09e1477963c087241d25f0c16bbf9da744d1f4b51013", ["CN", "PRIVATE"])
pack("geosite.dat", "593c8b7bc379ca8eebf068fb5b2abebe18a5e5e5283ab118e1a077e77d05f6b0", ["CN"])
