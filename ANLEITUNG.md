# WeatherPilot – Anleitung (Version 0.2.1)

## Bauen

Die Android-Werkzeuge sind von GridPilot schon eingerichtet (~/Android/Sdk, Java 21).
ZIP-Datei in den Nextcloud-Ordner WeatherPilot legen, dann ein Befehl im Terminal
(Handy per USB, USB-Debugging an):

    cd ~/Nextcloud@OMV/Claude/WeatherPilot && rm -rf WeatherPilot_2026-12-21c && unzip -q WeatherPilot_2026-12-21c.zip && cd WeatherPilot_2026-12-21c && chmod +x build.sh gradlew && WEATHERPILOT_COPY_DIR=~/Nextcloud@OMV/Claude/WeatherPilot ./build.sh

Beim ersten Bauen lädt Gradle einige Bausteine nach (WorkManager), das dauert etwas.
Die fertige APK liegt danach auch im Nextcloud-Ordner WeatherPilot.

## Einrichten

1. App „WeatherPilot“ öffnen.
2. Unter „Ort“ z. B. „Talisay“ eingeben, „Suchen“, den richtigen Eintrag (Cebu, Philippinen) antippen.
3. Einheiten, die vier Werte, Abstand der Stundenleiste, Transparenz und Intervall nach Wunsch einstellen.
4. In GridPilot das Widget „WeatherPilot“ auf den Desktop ziehen (am besten 5 × 4 Felder).

## Bedienung

* Antippen des Widgets öffnet yr.no für den Ort im Browser.
* Antippen der Uhr öffnet die Uhr-App. Neben der Uhr zeigt ein Wecker-Symbol, in wie vielen
  Stunden der nächste Wecker klingelt („<1h“, „7h“, ab einem Tag „24h+“). Berücksichtigt werden
  nur Wecker der Uhr-App, keine Kalender-Erinnerungen. Hinweis: Android meldet immer nur den
  nächsten „Wecker“ aller Apps – liegt eine Kalender-Erinnerung davor, bleibt die Anzeige leer,
  bis die Erinnerung vorbei ist.
* In den Einstellungen stehen unter „Zuletzt verwendet“ die letzten 5 Orte; Antippen wechselt
  den Ort, „✕“ entfernt ihn aus der Liste.
* Das kleine Zahnrad unten rechts öffnet die Einstellungen.
* Unten links steht, wann die Daten zuletzt geladen wurden.
* Die Uhr zeigt die Ortszeit des gewählten Orts.

## Noch nicht enthalten (Etappe 2)

* Standort per GPS
* Anpassung, wenn das Widget kleiner gezogen wird
* Feinschliff nach Deinem Test
