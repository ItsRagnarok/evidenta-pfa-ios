#!/bin/bash
# Face aplicația din browser: ./construieste.sh <folderul site-ului>. Cere GOOGLE_CLIENT, GRADLE, ESBUILD și BIBLIOTECI (node_modules cu pdfjs-dist, tesseract.js și datele de limbă).
set -euo pipefail
cd "$(dirname "$0")"; D="$1/app"; B="$BIBLIOTECI"
(cd .. && "${GRADLE:-./gradlew}" :web:compileProductionExecutableKotlinJs -q --console=plain 2>&1 | grep -E '^e:' && exit 1 || true)
mkdir -p "$D/pdf" "$D/ocr"
K="$PWD/build/compileSync/js/main/productionExecutable/kotlin/EvidentaPFA-web.mjs"
printf 'import "%s/pagina/citeste.js";\nimport "%s";\n' "$PWD" "$K" > build/intrare.js
"$ESBUILD" build/intrare.js --bundle --minify --format=esm --charset=utf8 --target=es2022 --external:/app/* --outfile="$D/app.js" --log-level=warning
sed "s|GOOGLE_CLIENT|$GOOGLE_CLIENT|" pagina/index.html > "$D/index.html"; cp pagina/app.css pagina/pc.css pagina/tel.css pagina/tema.js "$D/"
cp -r pagina/modele pagina/font "$D/"
cp "$B"/pdfjs-dist/build/pdf{,.worker}.min.mjs "$B"/pdfjs-dist/standard_fonts/*.{pfb,ttf} "$D/pdf/"
cp "$B"/tesseract.js/dist/{tesseract,worker}.min.js "$B"/tesseract.js-core/tesseract-core{,-simd,-relaxedsimd}-lstm.wasm.js "$B"/@tesseract.js-data/{ron,eng}/4.0.0_best_int/*.gz "$D/ocr/"
