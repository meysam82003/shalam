from argparse import ArgumentParser
from hashlib import sha256
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile, ZipInfo

SOURCE_DIGEST = "b01ccc569c41e981ba74d9a33f1bdf2a80baa93856be7c8b04e6255eabbef159"
PANEL_ENTRY = "divan/app/native_panel.php"
INSTALL_CODE_HASH = "8b73c3c34dfb2019e15bfc3bf2d12d0dbae42017631a3f75f97b3f55ff8ccbb7"


def regular_file(name):
    item = ZipInfo(name, (2026, 12, 8, 12, 0, 0))
    item.create_system = 3
    item.external_attr = 0o100644 << 16
    return item


def main():
    parser = ArgumentParser()
    parser.add_argument("original_payload", type=Path)
    parser.add_argument("repaired_panel", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    update = args.output / "Divan-5.6.16-Deploy-Repair.zip"
    installer = args.output / "divan-update-5.6.16-repair.php"
    package = args.output / "Divan-5.6.16-cPanel-Repair.zip"
    manifest = {}
    assert sha256(args.original_payload.read_bytes()).hexdigest() == SOURCE_DIGEST, "Expected the published 5.6.16 payload"
    with ZipFile(args.original_payload) as source, ZipFile(update, "w") as archive:
        entries = source.namelist()
        assert len(entries) == len(set(entries)) == 20 and PANEL_ENTRY in entries
        assert all(name.startswith(("divan/", "play/")) for name in entries)
        for path in entries:
            content = args.repaired_panel.read_bytes() if path == PANEL_ENTRY else source.read(path)
            manifest[path] = (len(content), sha256(content).hexdigest())
            archive.writestr(regular_file(path), content, compress_type=ZIP_DEFLATED, compresslevel=6)

    definition = "[\n" + "".join(
        f"    '{name}' => [{size}, '{digest}'],\n"
        for name, (size, digest) in manifest.items()
    ) + "]"
    template = Path(__file__).with_name("installer.template.php").read_text(encoding="utf-8")
    installer.write_text(
        template.replace("@RELEASE_FILES@", definition)
        .replace("@PAYLOAD_SHA256@", sha256(update.read_bytes()).hexdigest())
        .replace("@INSTALL_CODE_SHA256@", INSTALL_CODE_HASH)
        .replace("@INSTALL_MARK@", "used-5.6.16-repair-" + INSTALL_CODE_HASH[:20]),
        encoding="utf-8",
    )
    with ZipFile(package, "w") as archive:
        for path in (installer, update):
            archive.writestr(regular_file(path.name), path.read_bytes(), compress_type=ZIP_STORED)
    with ZipFile(update) as inner:
        assert inner.testzip() is None
        assert len(inner.namelist()) == 20
        assert not any(name.endswith(".apk") for name in inner.namelist())
        assert update.stat().st_size < 1_300_000
    with ZipFile(package) as outer:
        assert outer.testzip() is None
        assert outer.namelist() == [installer.name, update.name]


if __name__ == "__main__":
    main()
