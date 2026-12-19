#!/bin/sh
# Compile and test in a fresh staging directory. Never write to MotiveWave Extensions.
set -eu
cd "$(dirname "$0")"
if [ -n "${JAVA_HOME:-}" ]; then
  PATH="$JAVA_HOME/bin:$PATH"
elif [ -x /opt/homebrew/opt/openjdk/bin/javac ]; then
  PATH="/opt/homebrew/opt/openjdk/bin:$PATH"
fi
export PATH
sdk=${MW_SDK:-/Applications/MotiveWave.app/Contents/Java/mwave_sdk.jar}
if [ ! -f "$sdk" ]; then
  echo "Set MW_SDK to your matching mwave_sdk.jar" >&2
  exit 1
fi
mkdir -p build dist
stage=$(mktemp -d "$PWD/build/run.XXXXXX")
javac -version
javac --release 25 -encoding UTF-8 -proc:none -Xlint:all -Werror -cp "$sdk" -d "$stage/classes" src/thezone/*.java
jar --create --file "$stage/TheZone.jar" --date 2025-01-01T00:00:00Z -C "$stage/classes" thezone
jar --validate --file "$stage/TheZone.jar"
javac --release 25 -encoding UTF-8 -proc:none -Xlint:all -Werror -cp "$stage/TheZone.jar" -d "$stage/test" test/thezone/ZoneEngineTest.java
java -ea -Djava.awt.headless=true -cp "$stage/TheZone.jar:$stage/test" thezone.ZoneEngineTest
mv "$stage/TheZone.jar" dist/TheZone.jar
echo "Built dist/TheZone.jar"
