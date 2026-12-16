"""Pack the actual TeaVM app for private, offline review. Do not deploy the preview."""
import argparse
import base64
import hashlib
import json
import mimetypes
from pathlib import Path
import re

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("output", type=Path)
parser.add_argument("--commit", required=True)
args = parser.parse_args()
if not re.fullmatch("[0-9a-f]{40}", args.commit):
    parser.error("Use a full Git commit")
root = Path(__file__).resolve().parents[1] / "webapp/build/play"
html = (root / "index.html").read_text()
if '5.6.21' not in html or args.output.resolve().is_relative_to(root):
    raise ValueError("Build 5.6.21 first and write outside the deployment tree")


def data(path):
    mime = mimetypes.guess_type(str(path))[0] or 'application/octet-stream'
    return 'data:' + mime + ';base64,' + base64.b64encode(path.read_bytes()).decode()


def inline(js):
    js = re.sub(r'</script', lambda _: r'<\/script', js, flags=re.I)
    digest = base64.b64encode(hashlib.sha256(js.encode()).digest()).decode()
    hashes.append("'sha256-" + digest + "'")
    return '<script>' + js + '</script>'


hashes = []
html = re.sub(r'<link [^>]+>', '', html)
html = html.replace('</head>', '<style>' + (root/'play.css').read_text() + '</style></head>')
html = html.replace('<title>', '<meta name="divan-commit" content="' + args.commit + '"><title>بازبینی آفلاین • ')
resources = {p.relative_to(root).as_posix(): data(p)
             for folder in ('assets', 'res', 'fonts') for p in sorted((root/folder).rglob('*')) if p.is_file()}
host = (root/'host.js').read_text()
for key in resources:
    if key.startswith('fonts/'):
        host = host.replace('url(' + key + ')', 'url(' + resources[key] + ')')
host = host.replace("fetch('assets/' + path)", "fetch(localFiles['assets/' + path])")
host = host.replace("fetchBytes('assets/' + p)", "fetchBytes(localFiles['assets/' + p])")
host = host.replace("a.src = u;", "a.src = localFiles[u] || u;")
host = host.replace("'divan-emtiaz'", "'divan-emtiaz-review-5621'")
host = host.replace("if ('serviceWorker' in navigator && window.isSecureContext)", 'if (false)')
start = host.index('  function loadRuntime()')
end = host.index('  function boot(example)', start)
host = host[:start] + '  function loadRuntime() { return Promise.resolve(); }\n' + host[end:]
files = {k:v for k,v in resources.items() if not k.startswith('fonts/')}
scripts = {'boot.js': inline((root/'boot.js').read_text()),
           'vendor/polygon-clipping.min.js': inline((root/'vendor/polygon-clipping.min.js').read_text()),
           'host.js': inline('const localFiles=' + json.dumps(files) + ';') +
                      inline((root/'divan.js').read_text()) + inline(host)}
html = re.sub(r'<script src="([^"?]+)[^"]*"></script>', lambda m: scripts[m[1]], html)
policy = ("default-src 'none'; script-src " + ' '.join(hashes) +
          "; style-src 'unsafe-inline'; font-src data:; img-src data: blob:; media-src data: blob:; "
          "connect-src data: blob:; base-uri 'none'; object-src 'none'; form-action 'none'")
html = re.sub(r'<meta http-equiv="Content-Security-Policy"[^>]+>', lambda _:
              '<meta http-equiv="Content-Security-Policy" content="' + policy + '">', html, count=1)
args.output.write_text(html)
print(args.output, len(files), 'local resources', args.commit)
