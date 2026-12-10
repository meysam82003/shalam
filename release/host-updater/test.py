"""Filesystem integration checks for signed updates. Uses disposable files and signing keys."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
from zipfile import ZipFile

from build import CONTEXT, zip_entry

REPO = Path(__file__).resolve().parents[2]


def openssl(*args):
    subprocess.run(["openssl", *map(str, args)], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def main():
    with TemporaryDirectory() as working:
        home = Path(working)
        key = home / "key.pem"
        cert = home / "cert.pem"
        cert_der = home / "signer.der"
        openssl("req", "-newkey", "rsa:2048", "-nodes", "-x509", "-subj", "/CN=Divan update fixture",
                "-days", "1", "-keyout", key, "-out", cert)
        openssl("x509", "-in", cert, "-outform", "DER", "-out", cert_der)
        fingerprint = hashlib.sha256(cert_der.read_bytes()).hexdigest()

        def bundle(name, base, serial, entries, *, change=None):
            data = {"format": 1, "version": "5.6.17", "base": base, "serial": serial,
                    "files": {p: {"size": len(b), "sha256": hashlib.sha256(b).hexdigest()} for p, b in entries.items()}}
            manifest = json.dumps(data).encode()
            (home / "input").write_bytes(CONTEXT + manifest)
            openssl("dgst", "-sha256", "-sign", key, "-out", home / "sig", home / "input")
            archive = home / (name + ".zip")
            with ZipFile(archive, "w") as out:
                out.writestr(zip_entry("manifest.json"), manifest)
                out.writestr(zip_entry("signer.der"), cert_der.read_bytes())
                out.writestr(zip_entry("signature.bin"), (home / "sig").read_bytes())
                for path, data in entries.items():
                    out.writestr(zip_entry("files/" + path), data if path != change else b"changed")
            return archive

        paths = {"play/index.html": b"initial", "site-assets/css/site.css": b"initial", "divan/app/domain.php": b"initial"}
        bundle("first", 0, 1, paths)
        next_paths = {p: b"updated" for p in paths}
        bundle("second", 1, 2, next_paths)
        bundle("bad_hash", 1, 2, next_paths, change="play/index.html")
        bundle("bad_path", 1, 2, {"divan/storage/config.php": b"unsafe"})
        bundle("symlink", 1, 2, {"play/icons/test.png": b"unsafe"})
        runner = home / "runner.php"
        runner.write_text("""<?php
declare(strict_types=1);
define('DIVAN', true);
require $argv[1];
$home = $argv[2]; $pin = $argv[3]; $root = $home . '/public_html';
foreach (['play','site-assets/css','divan/app','divan/storage','divan/media'] as $dir) mkdir($root . '/' . $dir, 0755, true);
foreach (['play/index.html','site-assets/css/site.css','divan/app/domain.php','divan/storage/config.php','divan/media/image.jpg','.htaccess'] as $path) {
    file_put_contents($root . '/' . $path, 'old');
}
$count = 0;
$backup = function () use (&$count) { $count++; return 'fixture-database-backup'; };
function yes($x, $label) { if (!$x) throw new Exception($label); }
$apply = function ($name, $first = false, $backupFn = null, $fingerprint = null) use ($home, $root, $pin, $backup) {
    $file = $home . '/' . $name . '.zip';
    $pinned = $first || !class_exists('ZipArchive') ? hash_file('sha256', $file) : null;
    return HostUpdate::apply($root, $file, $pinned, $fingerprint ?? $pin, $backupFn ?? $backup);
};
function rejects($fn, $label) {
    try { $fn(); } catch (RuntimeException $error) { return; }
    throw new Exception('Expected rejection: ' . $label);
}
yes(!HostUpdate::allowed('../index.html') && !HostUpdate::allowed('play/.htaccess') && !HostUpdate::allowed('divan/media/x.php'), 'protected paths');
if (class_exists('ZipArchive')) rejects(fn() => $apply('first'), 'regular upload cannot bootstrap');
rejects(fn() => $apply('first', true, null, str_repeat('0',64)), 'untrusted signer');
$result = $apply('first', true);
yes($result['serial'] === 1 && $result['files'] === 3 && $count === 1, 'initial signed deployment');
yes(file_get_contents($root . '/play/index.html') === 'initial', 'initial content');
rejects(fn() => $apply('first', true), 'replay');
rejects(fn() => $apply('bad_path'), 'disallowed file, even when signed');
rejects(fn() => $apply('bad_hash'), 'changed content');
yes($count === 1, 'rejected packages do not back up or write live files');
symlink($root . '/divan/storage', $root . '/play/icons');
rejects(fn() => $apply('symlink'), 'existing destination directory symlink');
yes(!file_exists($root . '/divan/storage/test.png'), 'linked private folder untouched');
$fail = function () use ($home) {
    $dirs = glob($home . '/.divan-deploy/host-update-*', GLOB_ONLYDIR);
    foreach ($dirs as $dir) if (is_file($dir . '/new-1')) unlink($dir . '/new-1');
    return 'failpoint-backup';
};
rejects(fn() => $apply('second', false, $fail), 'failure after first swap');
yes(file_get_contents($root . '/play/index.html') === 'initial', 'first swap was rolled back');
$held = fopen($home . '/.divan-deploy/deploy.lock', 'rb');
flock($held, LOCK_EX);
rejects(fn() => $apply('second'), 'concurrent install');
fclose($held);
$result = $apply('second');
yes($result['serial'] === 2 && $count === 2, 'successful update after retry');
foreach (['divan/storage/config.php','divan/media/image.jpg','.htaccess'] as $path) {
    yes(file_get_contents($root . '/' . $path) === 'old', 'unchanged ' . $path);
}
echo "PASS: certificate, integrity, path restrictions, one-time bootstrap, replay rejection, lock, rollback, private backup and next update.\n";
""", encoding="utf-8")
        subprocess.run(["php", str(runner), str(REPO / "server/public/app/host_update.php"),
                        str(home), fingerprint], check=True, env=os.environ)


if __name__ == "__main__":
    main()
