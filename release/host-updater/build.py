"""Build the signed Divan host update from an overlay or from the original 5.6.17 build."""
from argparse import ArgumentParser
from hashlib import sha256
from pathlib import Path
import json
import re
import subprocess
from tempfile import TemporaryDirectory
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile, ZipInfo

HERE = Path(__file__).resolve().parent
REPO = HERE.parent.parent
CONTEXT = b"DIVAN-HOST-UPDATE-v1\n"
ASSET_PATHS = (
    "app/admin/ad_panel.php", "app/admin/core.php", "app/admin/pages_config.php", "app/backup.php",
    "app/domain.php", "app/migrations.php", "app/native_panel.php", "app/paypages.php",
    "assets/css/admin-panel.css", "assets/js/admin.js",
)
PATCHED = ("app/admin/core.php", "admin/index.php", "app/host_update.php", "app/admin/host_update_page.php")


def zip_entry(name):
    entry = ZipInfo(name, (2026, 12, 10, 12, 0, 0))
    entry.create_system = 3
    entry.external_attr = 0o100644 << 16
    return entry


def write_output(dest, files, compression=ZIP_DEFLATED):
    with ZipFile(dest, "w") as archive:
        for name, contents in files.items():
            archive.writestr(zip_entry(name), contents, compress_type=compression)
    with ZipFile(dest) as archive:
        if archive.testzip() is not None or len(files) != len(archive.namelist()):
            raise ValueError(f"Unable to validate {dest.name}")


def initial_files(artifact):
    with ZipFile(artifact) as source:
        files = {
            "divan/" + path: source.read("server/public/" + path)
            for path in ASSET_PATHS if path not in PATCHED
        }
        files.update({"play/" + name: source.read("webapp/build/play/" + name)
                      for name in ("divan.js", "host.js", "index.html", "sw.js")})
        files.update({name: source.read("site/" + name)
                      for name in ("site-assets/css/site.css", "site-assets/js/site.js")})
    files.update({"divan/" + name: (REPO / "server/public" / name).read_bytes() for name in PATCHED})
    if b"const VERSION = '5.6.17-44'" not in files["play/sw.js"]:
        raise ValueError("The initial package requires the verified 5.6.17 web build")
    return files


def snapshot_files():
    roots = (("", REPO / "site"), ("divan/", REPO / "server/public"), ("play/", REPO / "webapp/build/play"))
    candidates = {}
    for prefix, root in roots:
        if not root.is_dir():
            raise ValueError(f"Missing release build directory: {root}")
        for path in sorted(root.rglob("*")):
            # The installed site-config holds the operator's business information and download overrides.
            if path == REPO / "site/site-assets/js/site-config.js":
                continue
            if path.is_file() and not path.is_symlink():
                candidates[prefix + path.relative_to(root).as_posix()] = path
    engine = REPO / "server/public/app/host_update.php"
    filtered = subprocess.run(
        ["php", "-r", """define('DIVAN', true); require $argv[1];
          $paths = json_decode(stream_get_contents(STDIN), true, 512, JSON_THROW_ON_ERROR);
          echo json_encode(array_values(array_filter($paths, ['HostUpdate', 'allowed'])), JSON_THROW_ON_ERROR);""",
         str(engine)], input=json.dumps(list(candidates)), text=True, capture_output=True, check=True,
    )
    return {path: candidates[path].read_bytes() for path in json.loads(filtered.stdout)}


def packaged_php(path, include_line=None):
    text = (REPO / "server/public/app" / path).read_text(encoding="utf-8")
    text = text.removeprefix("<?php\n").replace("declare(strict_types=1);\n", "", 1)
    if include_line is not None:
        text = text.replace(include_line + "\n", "", 1)
    return text


def main():
    parser = ArgumentParser()
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--initial-artifact", type=Path)
    source.add_argument("--snapshot", action="store_true", help="package the built website, panel, API and web app")
    source.add_argument("--overlay", type=Path, help="directory with paths relative to public_html")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--version", required=True)
    parser.add_argument("--base", type=int, required=True)
    parser.add_argument("--serial", type=int, required=True)
    args = parser.parse_args()
    if not re.fullmatch(r"\d{1,3}\.\d{1,3}\.\d{1,3}", args.version) or not 0 <= args.base < args.serial:
        parser.error("Provide a version and an increasing installation serial")
    if args.initial_artifact:
        if (args.version, args.base, args.serial) != ("5.6.17", 0, 44):
            parser.error("The initial packager is for 5.6.17, base 0, serial 44")
        files = initial_files(args.initial_artifact)
    else:
        if args.base < 1:
            parser.error("Panel updates require an installed base")
        files = snapshot_files() if args.snapshot else {
            path.relative_to(args.overlay).as_posix(): path.read_bytes()
            for path in sorted(args.overlay.rglob("*")) if path.is_file() and not path.is_symlink()
        }
    if not files or len(files) > 1500 or sum(map(len, files.values())) > 96 * 1024 * 1024:
        parser.error("The overlay exceeds the supported package size")
    if any(len(data) > 24 * 1024 * 1024 for data in files.values()):
        parser.error("A file exceeds the panel per-file limit")
    args.output.mkdir(parents=True, exist_ok=True)
    manifest = json.dumps({
        "format": 1, "version": args.version, "base": args.base, "serial": args.serial,
        "files": {name: {"size": len(data), "sha256": sha256(data).hexdigest()} for name, data in files.items()},
    }, separators=(",", ":"), ensure_ascii=True).encode()
    with TemporaryDirectory() as working:
        directory = Path(working)
        message = directory / "signature-input"
        message.write_bytes(CONTEXT + manifest)
        subprocess.run(["java", str(HERE / "SignHostUpdate.java"), str(message), working], check=True)
        members = {"manifest.json": manifest,
                   "signature.bin": (directory / "signature.bin").read_bytes(),
                   "signer.der": (directory / "signer.der").read_bytes()}
    members.update({"files/" + name: data for name, data in files.items()})
    bundle = args.output / f"Divan-{args.version}-Host-Update.zip"
    write_output(bundle, members)
    if bundle.stat().st_size > 48 * 1024 * 1024:
        parser.error("Package exceeds the panel upload limit")
    if args.initial_artifact:
        setup = args.output / "divan-setup-5.6.17.php"
        template = (HERE / "bootstrap.template.php").read_text(encoding="utf-8")
        setup.write_text(template
                         .replace("@HOST_UPDATE_ENGINE@", packaged_php("host_update.php"))
                         .replace("@HOST_UPDATE_PAGE@", packaged_php("admin/host_update_page.php",
                                                                     "require_once dirname(__DIR__) . '/host_update.php';"))
                         .replace("@INITIAL_BUNDLE_SHA256@", sha256(bundle.read_bytes()).hexdigest()),
                         encoding="utf-8")
        write_output(args.output / "Divan-5.6.17-cPanel-Installer.zip",
                     {setup.name: setup.read_bytes(), bundle.name: bundle.read_bytes()}, ZIP_STORED)


if __name__ == "__main__":
    main()
