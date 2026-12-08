from argparse import ArgumentParser
from hashlib import sha256
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile, ZipInfo

FILES = (
    "divan/app/ad_display.php",
    "divan/app/admin/ad_panel.php",
    "divan/app/admin/core.php",
    "divan/app/admin/iran_ads.php",
    "divan/app/admin/pages_config.php",
    "divan/app/admin/pages_sales.php",
    "divan/app/admin_mobile.php",
    "divan/app/api.php",
    "divan/app/engagement.php",
    "divan/app/migrations.php",
    "divan/app/monetization.php",
    "divan/app/native_panel.php",
    "divan/app/push.php",
    "divan/assets/css/admin-panel.css",
    "divan/assets/js/admin.js",
    "play/divan.js",
    "play/host.js",
    "divan/admin/index.php",
    "play/index.html",
    "play/sw.js",
)
INSTALL_CODE_HASH = "8b73c3c34dfb2019e15bfc3bf2d12d0dbae42017631a3f75f97b3f55ff8ccbb7"
SITE_APK_HASH = "362ceba5d9cb78edde46fcebfcfec2c5c5fcef34f4815fd2da7c6308cad1e2cd"


def entry(path):
    item = ZipInfo(path, (2026, 12, 8, 12, 0, 0))
    item.create_system = 3
    item.external_attr = 0o100644 << 16
    return item


def main():
    parser = ArgumentParser()
    parser.add_argument("web_server", type=Path)
    parser.add_argument("site_apk", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    update = args.output / "Divan-5.6.16-Deploy-Payload.zip"
    installer = args.output / "divan-update-5.6.16.php"
    package = args.output / "Divan-5.6.16-cPanel-Installer.zip"
    manifest = {}
    with ZipFile(args.web_server) as web, ZipFile(args.site_apk) as android:
        assets = {}
        for path in FILES:
            upstream = "server/public/" + path.removeprefix("divan/") if path.startswith("divan/") else "webapp/build/" + path
            assets[path] = web.read(upstream)
        apk = android.read("app-direct-release.apk")
        assert sha256(apk).hexdigest() == SITE_APK_HASH, "The site APK does not match the verified signed binary"
        assert b"const VERSION = '5.6.16-43';" in assets["play/sw.js"], "Unexpected PWA version"
        assets["downloads/Divan-5.6.16-Site.apk"] = apk
        with ZipFile(update, "w") as archive:
            for path, data in assets.items():
                manifest[path] = (len(data), sha256(data).hexdigest())
                archive.writestr(entry(path), data, compress_type=ZIP_DEFLATED, compresslevel=6)

    definition = "[\n" + "".join(
        f"    '{name}' => [{size}, '{digest}'],\n"
        for name, (size, digest) in manifest.items()
    ) + "]"
    template = Path(__file__).with_name("installer.template.php").read_text(encoding="utf-8")
    installer.write_text(
        template.replace("@RELEASE_FILES@", definition)
        .replace("@PAYLOAD_SHA256@", sha256(update.read_bytes()).hexdigest())
        .replace("@INSTALL_CODE_SHA256@", INSTALL_CODE_HASH)
        .replace("@INSTALL_MARK@", "used-5.6.16-" + INSTALL_CODE_HASH[:20]),
        encoding="utf-8",
    )
    with ZipFile(package, "w") as archive:
        for path in (installer, update):
            archive.writestr(entry(path.name), path.read_bytes(), compress_type=ZIP_STORED)
    with ZipFile(package) as archive:
        assert archive.testzip() is None
        assert archive.namelist() == [installer.name, update.name]
    with ZipFile(update) as archive:
        assert archive.testzip() is None and len(archive.namelist()) == 21


if __name__ == "__main__":
    main()
