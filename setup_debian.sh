#!/usr/bin/env bash
# WeatherPilot – einmalige Einrichtung der Android-Build-Umgebung auf Debian 13
# (identisch mit GridPilot – wer GridPilot schon baut, braucht das nicht noch einmal)
# Installiert: Java 21, Android-Kommandozeilentools, Android-SDK 35, platform-tools (adb)
# Ziel: ~/Android/Sdk   (außerhalb synchronisierter Cloud-Ordner)
set -euo pipefail

SDK="$HOME/Android/Sdk"
CLT_URL="https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"

echo "== 1/4  Debian-Pakete installieren (sudo-Passwort wird abgefragt) =="
sudo apt-get update
sudo apt-get install -y openjdk-21-jdk-headless unzip wget
sudo apt-get install -y android-sdk-platform-tools-common || true

echo "== 2/4  Android-Kommandozeilentools nach $SDK =="
mkdir -p "$SDK/cmdline-tools"
if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
    TMP="$(mktemp -d)"
    wget -q --show-progress -O "$TMP/clt.zip" "$CLT_URL"
    unzip -q "$TMP/clt.zip" -d "$TMP"
    rm -rf "$SDK/cmdline-tools/latest"
    mv "$TMP/cmdline-tools" "$SDK/cmdline-tools/latest"
    rm -rf "$TMP"
else
    echo "   schon vorhanden – übersprungen"
fi

echo "== 3/4  SDK-Pakete laden (Lizenzen werden automatisch akzeptiert) =="
export ANDROID_HOME="$SDK"
SDKM="$SDK/cmdline-tools/latest/bin/sdkmanager"
yes | "$SDKM" --sdk_root="$SDK" --licenses >/dev/null || true
"$SDKM" --sdk_root="$SDK" "platform-tools" "platforms;android-35" "build-tools;35.0.0"

echo "== 4/4  Umgebungsvariablen in ~/.bashrc eintragen =="
if ! grep -q 'ANDROID_HOME=' "$HOME/.bashrc"; then
    {
        echo ''
        echo '# Android-SDK'
        echo 'export ANDROID_HOME="$HOME/Android/Sdk"'
        echo 'export PATH="$PATH:$ANDROID_HOME/platform-tools"'
    } >> "$HOME/.bashrc"
    echo "   eingetragen"
else
    echo "   schon vorhanden – übersprungen"
fi

echo
echo "Fertig. Jetzt im Projektordner ./build.sh ausführen."
