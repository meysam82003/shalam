from argparse import ArgumentParser
from hashlib import sha256
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile, ZipInfo

SOURCE_DIGEST = "4289c02ac87236969b08bcbb4ad7a91ebc03914d90f870270e875952b882d063"
OMIT = "downloads/Divan-5.6.16-Site.apk"
INSTALL_CODE_HASH = "8b73c3c34dfb2019e15bfc3bf2d12d0dbae42017631a3f75f97b3f55ff8ccbb7"


def regular_file(name):
    item = ZipInfo(name, (2026, 12, 8, 12, 0, 0))
    item.create_system = 3
    item.external_attr = 0o100644 << 16
    return item


def main():
    parser = ArgumentParser()
    parser.add_argument("original_payload", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    update = args.output / "Divan-5.6.16-Deploy-Lite.zip"
    installer = args.output / "divan-update-5.6.16-lite.php"
    package = args.output / "Divan-5.6.16-cPanel-Lite.zip"
    manifest = {}
    assert sha256(args.original_payload.read_bytes()).hexdigest() == SOURCE_DIGEST, "Expected the published 5.6.16 payload"
    with ZipFile(args.original_payload) as source, ZipFile(update, "w") as archive:
        assert set(name for name in source.namelist() if name not in {OMIT}) <= {
            name for name in source.namelist() if name.startswith(("divan/", "play/"))
        }
        assert len(source.namelist()) == 21 and OMIT in source.namelist()
        for path in source.namelist():
            if path == OMIT:
                continue
            content = source.read(path)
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
        .replace("@INSTALL_MARK@", "used-5.6.16-lite-" + INSTALL_CODE_HASH[:20]),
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
