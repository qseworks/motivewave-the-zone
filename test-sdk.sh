#!/bin/sh
# Headless integration check for a Mac with MotiveWave installed. No desktop startup.
set -eu
cd "$(dirname "$0")"
if [ -n "${JAVA_HOME:-}" ]; then
  PATH="$JAVA_HOME/bin:$PATH"
elif [ -x /opt/homebrew/opt/openjdk/bin/javac ]; then
  PATH="/opt/homebrew/opt/openjdk/bin:$PATH"
fi
export PATH
app=${MW_CONTENTS:-/Applications/MotiveWave.app/Contents}
sdk="$app/Java/mwave_sdk.jar"
test -f "$app/Java/MotiveWave.jar" && test -f "$sdk" || { echo "Set MW_CONTENTS to MotiveWave.app/Contents" >&2; exit 1; }
test -f dist/TheZone.jar || { echo "Run ./build.sh first" >&2; exit 1; }
mkdir -p build
stage=$(mktemp -d "$PWD/build/sdk.XXXXXX")
mkdir "$stage/home" "$stage/work"
javac --release 25 -encoding UTF-8 -proc:none -Xlint:all -Werror -cp "dist/TheZone.jar:$sdk" -d "$stage/test" test/thezone/*.java
# The SDK needs its desktop libraries for constructors, even without a GUI.
# Block networking, reads of personal files outside this project and writes outside test outputs.
cat > "$stage/check.sb" <<'PROFILE'
(version 1)
(allow default)
(deny network*)
(deny file-read-data (subpath (param "USERDIR")))
(allow file-read-data (subpath (param "PROJECT")))
(deny file-write*)
(allow file-write* (subpath (param "STAGE")) (literal (param "PREVIEW")) (literal (param "PINS")) (literal "/dev/null"))
PROFILE
userdir="$HOME"
HOME="$stage/home" TMPDIR="$stage/work" /usr/bin/sandbox-exec -D "USERDIR=$userdir" -D "PROJECT=$PWD" \
  -D "STAGE=$stage" -D "PREVIEW=$PWD/dist/TheZone-synthetic.png" -D "PINS=$PWD/dist/TheZone-pins.png" -f "$stage/check.sb" \
  "$(command -v java)" -XX:-UsePerfData -Djava.awt.headless=true -Duser.home="$stage/home" \
  -Djava.io.tmpdir="$stage/work" -ea -cp "$PWD/dist/TheZone.jar:$stage/test:$sdk:$app/Java/MotiveWave.jar:$app/javafx/*:$app/Java/*" thezone.StudyTest
