#!/bin/sh
set -eu
BASE="$(CDPATH='' cd -- "$(dirname -- "$0")/../.." && pwd)"
P="$BASE/app/src/main/java/tv/prism/audio/dsp"
TMP="$(mktemp -d)"
trap 'rm -r "$TMP"' EXIT
if command -v javac >/dev/null 2>&1; then JC=javac; else JC='java -m jdk.compiler/com.sun.tools.javac.Main'; fi
$JC --release 17 -d "$TMP" "$P/DspPreset.java" "$P/Biquad.java" "$P/WavImpulse.java" "$P/ReplayGainTags.java" "$P/DspEffects.java" "$P/Convolver.java" "$P/PcmChain.java" "$P/SpectrumTap.java" "$BASE/tools/aura-dsp/DspSelfTest.java"
java -cp "$TMP" tv.prism.audio.dsp.DspSelfTest
