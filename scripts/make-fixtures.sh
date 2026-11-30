#!/usr/bin/env bash
# Regenerates the TLS test fixtures (PKCS12, password "testtest", EC P-256) used by :core tests.
# certA / certB: valid keys. certOld: validity ended in 2001, to prove the pin check ignores dates.
set -euo pipefail
export JAVA_HOME="${MOVORA_JDK17:-/usr/lib/jvm/java-17-openjdk-amd64}"
K="$JAVA_HOME/bin/keytool"
OUT="$(cd "$(dirname "$0")/.." && pwd)/core/src/test/resources"
mkdir -p "$OUT"; rm -f "$OUT"/cert*.p12
gen() { # name dname extra...
  local name=$1 dn=$2; shift 2
  "$K" -genkeypair -alias mv -keyalg EC -keysize 256 -sigalg SHA256withECDSA -dname "$dn" \
    -keystore "$OUT/$name.p12" -storetype PKCS12 -storepass testtest -keypass testtest "$@" 2>/dev/null
}
gen certA "CN=MOVORA test A" -validity 3650
gen certB "CN=MOVORA test B" -validity 3650
gen certOld "CN=MOVORA test old" -startdate "2000/01/01 00:00:00" -validity 366
ls -l "$OUT"
