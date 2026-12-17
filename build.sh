#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
export ANDROID_HOME=${ANDROID_HOME:-$HOME/Android/Sdk}
: "${HMGAPI_SDK:?Set HMGAPI_SDK to the Creta alpha.16 SDK directory}"
: "${MOD_KEY:?Set MOD_KEY to your own signing key}"
sh "$HMGAPI_SDK/bin/check-scripts.sh" projection-extras
python3 "$HMGAPI_SDK/bin/check-points.py" projection-extras
sh "$HMGAPI_SDK/bin/mkmodpkg.sh" projection-extras "$MOD_KEY"
(cd out/packages && sha256sum projection-extras-2.0.0-creta.3.zip >SHA256SUMS)
