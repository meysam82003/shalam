#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p ../work ../samples
bash build.sh
node_modules/.bin/esbuild tests/entry.js --bundle --global-name=E --outfile=www/engine.js
cp tests/core.html www/core.html
python3 -m http.server 8411 --bind 127.0.0.1 --directory www >../work/local-test.log 2>&1 &
server=$!
trap 'kill "$server" 2>/dev/null || true; rm -f www/engine.js www/core.html' EXIT
node tests/connect.mjs
python3 tests/render.py posters gif 30 90
python3 tests/ui.py
python3 tests/files.py
python3 tests/stress.py
python3 tests/verify.py
python3 tests/qr.py
python3 tests/projects.py
