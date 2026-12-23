# WeatherPilot – Anleitung (Version 0.4.2)

## Bauen

Die Android-Werkzeuge sind von GridPilot schon eingerichtet (~/Android/Sdk, Java 21).
ZIP-Datei in den Nextcloud-Ordner WeatherPilot legen, dann ein Befehl im Terminal
(Handy per USB, USB-Debugging an):

    cd ~/Nextcloud@OMV/Claude/WeatherPilot && rm -rf WeatherPilot_2026-12-23c && unzip -q WeatherPilot_2026-12-23c.zip && cd WeatherPilot_2026-12-23c && chmod +x build.sh gradlew && WEATHERPILOT_COPY_DIR=~/Nextcloud@OMV/Claude/WeatherPilot ./build.sh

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

## Standort automatisch (ab 0.3.0)

In den Einstellungen unter „Ort“ → „Standort automatisch“:

* **Aus:** fester Ort (Suche oder Liste „Zuletzt verwendet“).
* **Im Hintergrund:** vor jeder Wetteraktualisierung wird zuerst der Standort bestimmt
  (ungefähr, über WLAN/Mobilfunk), dann das Wetter geladen. Braucht die Standort-Erlaubnis
  „Immer zulassen“ (App-Einstellungen → Berechtigungen → Standort).
* **Nur beim Öffnen:** der Standort wird nur beim Öffnen von WeatherPilot bestimmt.

Der Ort wechselt erst ab 3 km Entfernung; der Ortsname kommt von OpenStreetMap.
Wählst Du von Hand einen Ort, springt der Modus auf „Aus“.
Langer Druck auf den angezeigten Ort → „Speichern“ legt ihn in „Zuletzt verwendet“ ab.

## Größe

Wird das Widget niedriger gezogen, fallen von unten nach oben Fußzeile (mit Zahnrad),
Tagesvorschau, Stundenleiste und die vier Werte weg; bei schmalem Widget zeigt die
Stundenleiste 6 oder 4 statt 8 Zeitpunkte. Die Einstellungen erreichst Du immer über das
App-Symbol.

## App-Updates (ab 0.4.0)

In den Einstellungen unter „App-Updates“: Schalter für die automatische Suche (einmal täglich,
zusammen mit einer Wetteraktualisierung) und „Jetzt prüfen“. Gibt es eine neue Version, steht
in der Fußzeile des Widgets „Update x.y.z“; Antippen öffnet den Dialog mit der Download-Seite.
„Überspringen“ blendet den Hinweis für diese Version aus. Ist das Widget so niedrig, dass die
Fußzeile fehlt, erscheint der Dialog beim Öffnen von WeatherPilot.

## Koordinaten suchen (ab 0.4.1)

Im Suchfeld gehen auch Koordinaten, erst Breite, dann Länge: „49,62823, 10,90914“,
„49.62823, 10.90914“, „49.62823 N, 10.90914 O“ oder „49°37'41.6"N 10°54'32.9"E“.
Den Ortsnamen liefert OpenStreetMap, das Wetter wird für genau diesen Punkt geladen.

## Wenn das Wetter nicht geladen werden kann (ab 0.4.2)

Das alte Wetter bleibt stehen, bis das neue da ist. Nach einem Fehlschlag steht in der
Fußzeile „Antippen zum Wiederholen“; außerdem versucht es das Widget etwa alle 15 Minuten
selbst. Bremst HyperOS die App im Hintergrund, hilft in den App-Infos beim Energiesparmodus
die Einstellung „Keine Beschränkungen“.
