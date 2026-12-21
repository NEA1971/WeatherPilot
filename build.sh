#!/usr/bin/env bash
# WeatherPilot – APK bauen und (falls ein Handy per USB verbunden ist) installieren
set -euo pipefail

cd "$(dirname "$(readlink -f "$0")")"
PROJ="$(basename "$PWD")"                      # z. B. WeatherPilot_2026-12-21a
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"

if [ ! -d "$ANDROID_HOME/platforms" ]; then
    echo "Android-SDK nicht gefunden unter $ANDROID_HOME – bitte zuerst ./setup_debian.sh ausführen."
    exit 1
fi

# Gradle 8.11 braucht Java 17–23; das System-Java (z. B. Java 25) wird deshalb nicht verwendet
J21=""
for d in /usr/lib/jvm/java-21-openjdk-amd64 /usr/lib/jvm/java-21-openjdk /usr/lib/jvm/java-17-openjdk-amd64; do
    if [ -x "$d/bin/java" ]; then J21="$d"; break; fi
done
if [ -z "$J21" ]; then
    echo "Java 21 nicht gefunden – bitte zuerst ./setup_debian.sh ausführen."
    exit 1
fi
export JAVA_HOME="$J21"
echo "Verwende Java aus $JAVA_HOME"

echo "sdk.dir=$ANDROID_HOME" > local.properties

# gradle-wrapper.jar liegt (wegen der Übertragung) eine Ebene höher im WeatherPilot-Ordner
if [ ! -f gradle/wrapper/gradle-wrapper.jar ] && [ -f ../gradle-wrapper.jar ]; then
    cp ../gradle-wrapper.jar gradle/wrapper/gradle-wrapper.jar
fi
chmod +x gradlew

echo "== APK bauen =="
./gradlew --no-daemon assembleDebug

APK="app/build/outputs/apk/debug/app-debug.apk"
OUT="$PROJ.apk"
cp "$APK" "$OUT"
echo "APK fertig: $PWD/$OUT"

# Optional: Kopie der APK in einen Ordner (z. B. den synchronisierten Nextcloud-Ordner)
#   WEATHERPILOT_COPY_DIR=/pfad/zum/ordner ./build.sh
if [ -n "${WEATHERPILOT_COPY_DIR:-}" ] && [ -d "$WEATHERPILOT_COPY_DIR" ]; then
    if [ -e "$WEATHERPILOT_COPY_DIR/$OUT" ]; then
        echo "In $WEATHERPILOT_COPY_DIR liegt schon $OUT – nicht überschrieben."
    else
        cp "$OUT" "$WEATHERPILOT_COPY_DIR/$OUT"
        echo "Kopie abgelegt: $WEATHERPILOT_COPY_DIR/$OUT"
    fi
fi

ADB="$ANDROID_HOME/platform-tools/adb"
STATE="$("$ADB" get-state 2>/dev/null || true)"
if [ "$STATE" = "device" ]; then
    echo "== Handy gefunden – installiere =="
    "$ADB" install -r "$APK"
    echo "Installiert."
else
    echo "Kein freigegebenes Handy per USB gefunden – nichts installiert."
    echo "Handy anschließen, USB-Debugging-Abfrage bestätigen und dann installieren mit:"
    echo "  $ADB wait-for-device && $ADB install -r $PWD/$OUT"
fi
