"""Restore the exact test APK from the five ZIP volumes. Does not install or launch it."""
from hashlib import sha256
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile

name = "Divan-Astra-50da0ac"
folder = Path(__file__).resolve().parent
archive = b"".join((folder / f"{name}.zip.{i:03d}").read_bytes() for i in range(1, 6))
filename = name + "-debug.apk"
with ZipFile(BytesIO(archive)) as package:
    apk = package.read(filename)
expected = "b8a44d47c13eedaf20f4d863fe1903a7dd1d71436cf86afce93583506366f856"
if sha256(apk).hexdigest() != expected:
    raise SystemExit("APK checksum mismatch")
target = Path.cwd() / filename
if target.exists():
    if sha256(target.read_bytes()).hexdigest() != expected:
        raise SystemExit("A different file already exists at the target path")
else:
    with target.open("xb") as stream:
        stream.write(apk)
print(target)
print(expected)
