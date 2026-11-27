#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="${ROOT_DIR}/dist/RSSsplat"

echo "==> Building frontend bundle..."
(cd "${ROOT_DIR}/frontend" && npm run build)

mkdir -p "${OUT_DIR}/data"
python3 "${ROOT_DIR}/scripts/copy-languages.py" --destination "${OUT_DIR}/languages" --languages "${RSSSPLAT_LANGUAGES-es,vi,ar,zh,hi,ur}"
cp "${ROOT_DIR}/README.md" "${OUT_DIR}/README.md"
cp "${ROOT_DIR}/THIRD_PARTY_NOTICES.md" "${OUT_DIR}/THIRD_PARTY_NOTICES.md"

echo "==> Cross-compiling Windows amd64 portable binary..."
(cd "${ROOT_DIR}" && GOOS=windows GOARCH=amd64 CGO_ENABLED=0 \
  go build -buildvcs=false -tags desktop,production -ldflags="-s -w -H=windowsgui" \
  -o "${OUT_DIR}/rsssplat-windows-amd64.exe" .)

echo "==> Cross-compiling Windows arm64 portable binary..."
(cd "${ROOT_DIR}" && GOOS=windows GOARCH=arm64 CGO_ENABLED=0 \
  go build -buildvcs=false -tags desktop,production -ldflags="-s -w -H=windowsgui" \
  -o "${OUT_DIR}/rsssplat-windows-arm64.exe" .)

if command -v pkg-config >/dev/null 2>&1 && pkg-config --exists gtk+-3.0 webkit2gtk-4.1; then
  ARCH="$(uname -m)"
  if [ "${ARCH}" = "aarch64" ] || [ "${ARCH}" = "arm64" ]; then
    LINUX_BIN="rsssplat-linux-arm64"
  else
    LINUX_BIN="rsssplat-linux-amd64"
  fi
  echo "==> Building Linux ${LINUX_BIN} portable binary (GTK3 + WebKit2GTK 4.1)..."
  (cd "${ROOT_DIR}" && CGO_ENABLED=1 \
    go build -buildvcs=false -tags desktop,production,webkit2_41 -ldflags="-s -w" \
    -o "${OUT_DIR}/${LINUX_BIN}" .)
else
  echo "WARNING: Skipping Linux binary (install: sudo apt install -y pkg-config libgtk-3-dev libwebkit2gtk-4.1-dev)"
fi

echo "==> Generating SHA-256 checksums..."
(cd "${OUT_DIR}" && sha256sum rsssplat-* > SHA256SUMS.txt 2>/dev/null || true)
ls -lh "${OUT_DIR}"
cat "${OUT_DIR}/SHA256SUMS.txt" 2>/dev/null || true
