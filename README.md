# Arbeitszeit

Schlanke Android-App zur Arbeitszeiterfassung für Lehrkräfte, mit Home-Screen-Widget.

- **Unterricht zählt automatisch** (laut Stundenplan aus WebUntis, per iCal-Link).
- **Sonstige Arbeitszeit** über Start/Stopp, in der App oder direkt im Widget.
- **Ferien und Feiertage in Bayern** kommen automatisch von openholidaysapi.org. Dann ist das Tagessoll 0.
- Wochenansicht mit Balken pro Tag: grün = Soll erreicht, rot = darunter, gelb = heute noch offen.
- Stundenplan der Woche: Stunden antippen schaltet, ob sie zählen. Präsenz zählt standardmäßig nicht, alles andere schon. Überlappende Termine (Präsenz und Vertretung) lassen sich einzeln schalten.
- Sonstige Arbeitszeit kann auch für vergangene Tage nachgetragen werden.
- Optional: Arbeitsort per Standort. Ankommen startet, Verlassen beendet die Zeiterfassung. Unterricht und Anwesenheit werden nie doppelt gezählt.
- Drei Widgets: frei skalierbar, transparent und ein 1x1-Knopf für Start/Ende.
- Widget „Mein Tag“: Uhr und Datum immer, morgens Wetterverlauf, Stundenplan und Termine, tagsüber die restlichen Stunden und Termine kurz vor Beginn. Dazu Start/Ende und an Arbeitstagen die Tages- und Wochensumme. Leere Bereiche sind durchsichtig, Antippen öffnet die passende App. Das Wetter kommt vom DWD über Bright Sky (Ersatz: Open-Meteo), für den aktuellen Standort oder den Arbeitsort. Unterwegs lässt sich zwischen beiden umschalten. Nach der Morgenansicht steht nur noch Text ohne Flächen auf dem Hintergrundbild, ähnlich wie „At a Glance“. Auf etwa zwei Zeilen verkleinert gilt das auch morgens.
- Alle Daten bleiben lokal auf dem Gerät.

## Installation

1. Auf GitHub unter **Releases** die Datei `Arbeitszeit.apk` herunterladen und installieren (Installation aus unbekannten Quellen erlauben).
2. App öffnen, unter **Einstellungen** den iCal-Link aus WebUntis einfügen und aktualisieren.
3. Widget hinzufügen: Startbildschirm lange drücken, Widgets, Arbeitszeit.

## Wichtig

Dieses Repository ist öffentlich. Den iCal-Link (enthält einen Token) **nie** in den Code oder in Issues schreiben, sondern nur in der App eingeben.

## Bauen

Jeder Push auf `main` startet den Workflow `APK bauen` und veröffentlicht die APK als Release `latest`.
