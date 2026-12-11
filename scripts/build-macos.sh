#!/usr/bin/env bash
set -euo pipefail
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [[ "$(uname -s)" != Darwin ]]; then
  echo "Build the macOS application on a Mac with Xcode command line tools." >&2
  exit 1
fi
cd "${ROOT_DIR}"
(cd frontend && npm ci && npm run build)
export CGO_CFLAGS="${CGO_CFLAGS:-} -mmacosx-version-min=13.0"
export CGO_LDFLAGS="${CGO_LDFLAGS:-} -mmacosx-version-min=13.0"
wails build -clean -platform darwin/universal -skipbindings -m -s
APP="${ROOT_DIR}/build/bin/RSSsplat.app"
python3 scripts/copy-languages.py --destination "${APP}/Contents/Resources/languages" --languages "${RSSSPLAT_LANGUAGES-es,vi,ar,zh,hi,ur}"
for name in LICENSE README.md THIRD_PARTY_NOTICES.md; do cp "${name}" "${APP}/Contents/Resources/${name}"; done
# An ad hoc signature preserves bundle integrity; it is not Developer ID trust
# or Apple notarization. Never include a developer's private signing material.
codesign --force --sign - "${APP}"
codesign --verify --deep --strict --verbose=2 "${APP}"
lipo "${APP}/Contents/MacOS/rsssplat" -verify_arch arm64 x86_64
mkdir -p dist/macos
rm -f dist/macos/RSSSplat-macOS-universal.zip
ditto -c -k --sequesterRsrc --keepParent "${APP}" dist/macos/RSSSplat-macOS-universal.zip
(cd dist/macos && shasum -a 256 RSSSplat-macOS-universal.zip > SHA256SUMS-macOS.txt)
python3 - <<'PY'
import hashlib,json,os,platform,subprocess
from pathlib import Path
p=Path('dist/macos/RSSSplat-macOS-universal.zip')
report={'artifact':p.name,'version':json.loads(Path('frontend/package.json').read_text())['version']+'-preview','bytes':p.stat().st_size,'sha256':hashlib.sha256(p.read_bytes()).hexdigest(),'source_revision':subprocess.check_output(['git','rev-parse','HEAD'],text=True).strip(),'toolchain':subprocess.check_output(['go','version'],text=True).strip(),'build_host':platform.mac_ver()[0],'minimum_macos':'13.0','architectures':['arm64','x86_64'],'signing':'ad hoc integrity signature; no Developer ID or notarization','not_checked':['minimum macOS 13 runtime','downloaded quarantine/Gatekeeper acceptance','physical-device audio and VoiceOver']}
Path('dist/macos/macOS-build.json').write_text(json.dumps(report,indent=2)+'\n')
PY
