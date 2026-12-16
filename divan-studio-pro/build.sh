#!/bin/bash
set -eu
node_modules/.bin/esbuild main.js --bundle --target=chrome100 --minify --outfile=www/studio.js
node sw.mjs
node native-data.mjs
