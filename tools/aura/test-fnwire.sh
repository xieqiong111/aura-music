#!/usr/bin/env bash
# JVM portability harness; no Android device required. Uses GRADLE_DIST or auto-discovers Gradle 9.3.1 in GRADLE_USER_HOME.
# A real org.json is needed for JVM tests (the SDK android.jar is a set of stubs).
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
M="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
if [[ -z "${GRADLE_DIST:-}" ]]; then
  GRADLE_DIST=$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/wrapper/dists" -maxdepth 4 -type d -name "gradle-9.3.1" 2>/dev/null | head -n 1 || true)
fi
G="${GRADLE_DIST:?set GRADLE_DIST to a Gradle 9.3.1 distribution}/lib"
D=$(mktemp -d); trap 'rm -rf "$D"' EXIT
JSON_JAR="${JSON_JAR:-$D/json.jar}"
if [[ ! -f "$JSON_JAR" ]]; then curl --fail --location https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar --output "$JSON_JAR"; fi
python3 - "$JSON_JAR" <<'PY'
import hashlib,sys
assert hashlib.sha256(open(sys.argv[1],'rb').read()).hexdigest()=='3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796'
PY
KOTLIN_STDLIB=$(find "$G" -maxdepth 1 -name 'kotlin-stdlib-*.jar' | sort | head -n 1)
OKIO_JAR=$(find "$M/com.squareup.okio/okio-jvm" -name 'okio-jvm-*.jar' ! -name '*-sources.jar' | sort | head -n 1)
OKHTTP_JAR=$(find "$M/com.squareup.okhttp3/okhttp" -name 'okhttp-4.12.0.jar' | head -n 1)
CP="$KOTLIN_STDLIB:$JSON_JAR:$OKIO_JAR:$OKHTTP_JAR"
mkdir -p "$D/classes"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$G/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -cp "$CP" -d "$D/classes" "$ROOT"/app/src/main/java/tv/prism/fn/{FnWire,FnSign,FnAddress}.kt "$ROOT/tools/aura/FnWireVectors.kt"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$D/classes:$CP" tv.prism.fn.FnWireVectorsKt
