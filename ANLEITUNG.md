# WeatherPilot – Anleitung (Etappe 1)

## Bauen

Die Android-Werkzeuge sind von GridPilot schon eingerichtet (~/Android/Sdk, Java 21).
ZIP-Datei in den Nextcloud-Ordner WeatherPilot legen, dann ein Befehl im Terminal
(Handy per USB, USB-Debugging an):

    cd ~/Nextcloud@OMV/Claude/WeatherPilot && rm -rf WeatherPilot_2026-12-21a && unzip -q WeatherPilot_2026-12-21a.zip && cd WeatherPilot_2026-12-21a && chmod +x build.sh gradlew && WEATHERPILOT_COPY_DIR=~/Nextcloud@OMV/Claude/WeatherPilot ./build.sh

Beim ersten Bauen lädt Gradle einige Bausteine nach (WorkManager), das dauert etwas.
Die fertige APK liegt danach auch im Nextcloud-Ordner WeatherPilot.

## Einrichten

1. App „WeatherPilot“ öffnen.
2. Unter „Ort“ z. B. „Talisay“ eingeben, „Suchen“, den richtigen Eintrag (Cebu, Philippinen) antippen.
3. Einheiten, die vier Werte, Abstand der Stundenleiste, Transparenz und Intervall nach Wunsch einstellen.
4. In GridPilot das Widget „WeatherPilot“ auf den Desktop ziehen (am besten 5 × 4 Felder).

## Bedienung

* Antippen des Widgets öffnet yr.no für den Ort im Browser.
* Das kleine Zahnrad unten rechts öffnet die Einstellungen.
* Unten links steht, wann die Daten zuletzt geladen wurden.
* Die Uhr zeigt die Ortszeit des gewählten Orts.

## Noch nicht enthalten (Etappe 2)

* Standort per GPS
* Anpassung, wenn das Widget kleiner gezogen wird
* Feinschliff nach Deinem Test
