#!/usr/bin/env bash
# Arma FrancoFlix-hosting.zip: la web + el panel + la API en PHP, listo para subir a public_html / htdocs.
set -euo pipefail
cd "$(dirname "$0")/.."
npm run build
OUT=build-hosting/francoflix
rm -rf build-hosting && mkdir -p "$OUT"
cp -r dist/. "$OUT/"
cp -r php/api "$OUT/api"
rm -f "$OUT/api/data/db.php" "$OUT/api/data/.lock"
cp docs/repo-ejemplo.json "$OUT/repo-ejemplo.json"
cp docs/lista-ejemplo.m3u "$OUT/lista-ejemplo.m3u"
cp php/LEEME.txt "$OUT/LEEME.txt"
cp php/htaccess-root "$OUT/.htaccess"
(cd build-hosting && rm -f ../FrancoFlix-hosting.zip && zip -qr ../FrancoFlix-hosting.zip francoflix)
echo "Listo: $(pwd)/FrancoFlix-hosting.zip"
