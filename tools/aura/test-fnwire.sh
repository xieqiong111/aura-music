#!/usr/bin/env bash
# JVM portability harness; no Android device required. Set GRADLE_DIST to unzipped Gradle 9.3.1.
# A real org.json is needed for JVM tests (the SDK android.jar is a set of stubs).
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd); G="${GRADLE_DIST:?set GRADLE_DIST to a Gradle 9.3.1 distribution}/lib"
M="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"; D=$(mktemp -d);trap 'rm -rf "$D"' EXIT
JSON_JAR="${JSON_JAR:-$D/json.jar}"
if [[ ! -f "$JSON_JAR" ]]; then curl --fail --location https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar --output "$JSON_JAR"; fi
python3 - "$JSON_JAR" <<'PY'
import hashlib,sys
assert hashlib.sha256(open(sys.argv[1],'rb').read()).hexdigest()=='3ea61b2a06e31edf1c91134fe9106b0ebb16628be169f3db75bc7a2b06b45796'
PY
CP="$G/kotlin-stdlib-2.2.21.jar:$JSON_JAR:$(find "$M/com.squareup.okio/okio-jvm" -name '*.jar' | head -1):$(find "$M/com.squareup.okhttp3/okhttp" -name 'okhttp-4.12.0.jar' | head -1)"
mkdir -p "$D/classes"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$G/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -cp "$CP" -d "$D/classes" "$ROOT"/app/src/main/java/tv/prism/fn/{FnWire,FnSign}.kt "$ROOT/tools/aura/FnWireVectors.kt"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$D/classes:$CP" tv.prism.fn.FnWireVectorsKt
