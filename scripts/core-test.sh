#!/usr/bin/env bash
# Sandbox harness: compiles :core (main + test) with kotlinc and runs the tests with a tiny
# reflection runner. It is a stand-in for `./gradlew :core:test`, which CI runs with real JUnit.
# Usage: scripts/core-test.sh [TestClassNameFilter]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export JAVA_HOME="${MOVORA_JDK17:-/usr/lib/jvm/java-17-openjdk-amd64}"
KOTLINC_HOME="${KOTLINC_HOME:-/opt/kotlinc}"
KVER="${KVER:-2.4.10}"

if [ ! -x "$JAVA_HOME/bin/javac" ]; then
  (apt-get install -y -q openjdk-17-jdk-headless unzip >/dev/null 2>&1 || (apt-get update -q >/dev/null 2>&1 && apt-get install -y -q openjdk-17-jdk-headless unzip >/dev/null 2>&1)) || true
fi
if [ ! -x "$KOTLINC_HOME/bin/kotlinc" ]; then
  mkdir -p /opt
  if curl -sSfL -m 180 -o /tmp/kotlinc.zip "https://github.com/JetBrains/kotlin/releases/download/v$KVER/kotlin-compiler-$KVER.zip" && unzip -q -o /tmp/kotlinc.zip -d /opt; then :; fi
fi
if [ ! -x "$JAVA_HOME/bin/javac" ] || [ ! -x "$KOTLINC_HOME/bin/kotlinc" ]; then
  echo "core tests NOT RUN: JDK 17 or the Kotlin compiler could not be installed in this environment" >&2
  exit 3
fi

OUT="$ROOT/build/sandbox"; rm -rf "$OUT"; mkdir -p "$OUT/shim" "$OUT/main" "$OUT/test"
KC="$KOTLINC_HOME/bin/kotlinc"
LIB="$KOTLINC_HOME/lib"
BASECP="$LIB/kotlin-stdlib.jar:$LIB/kotlin-test.jar"
# BouncyCastle is CI-only: the sandbox cannot reach Maven Central.
MAIN_SRC=$(find "$ROOT/core/src/main" -name '*.kt' ! -name 'BouncyCastle*' 2>/dev/null || true)
TEST_SRC=$(find "$ROOT/core/src/test" -name '*.kt' ! -name '*BouncyCastle*' 2>/dev/null || true)

"$KC" -nowarn -jvm-target 17 -d "$OUT/shim" $(find "$ROOT/scripts/shim" -name '*.kt') 2>&1 | grep -v '^warning' || true
CP="$BASECP:$OUT/shim"
if [ -n "$MAIN_SRC" ]; then
  "$KC" -nowarn -jvm-target 17 -cp "$CP" -d "$OUT/main" $MAIN_SRC
  CP="$CP:$OUT/main"
fi
if [ -z "$TEST_SRC" ]; then echo "no tests found" >&2; exit 2; fi
"$KC" -nowarn -jvm-target 17 -cp "$CP" -d "$OUT/test" $TEST_SRC
"$JAVA_HOME/bin/java" -cp "$CP:$OUT/test:$ROOT/core/src/test/resources" movora.shim.RunnerKt "$OUT/test" "${1:-}"
