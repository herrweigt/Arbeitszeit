# Arbeitszeit

Schlanke Android-App zur Arbeitszeiterfassung für Lehrkräfte, mit Home-Screen-Widget.

- **Unterricht zählt automatisch** (laut Stundenplan aus WebUntis, per iCal-Link).
- **Sonstige Arbeitszeit** über Start/Stopp, in der App oder direkt im Widget.
- **Ferien und Feiertage in Bayern** kommen automatisch von openholidaysapi.org. Dann ist das Tagessoll 0.
- Wochenübersicht mit Soll, Ist und Saldo. Einzelne Stunden lassen sich als entfallen abhaken.
- Alle Daten bleiben lokal auf dem Gerät.

## Installation

1. Auf GitHub unter **Releases** die Datei `Arbeitszeit.apk` herunterladen und installieren (Installation aus unbekannten Quellen erlauben).
2. App öffnen, unter **Einstellungen** den iCal-Link aus WebUntis einfügen und aktualisieren.
3. Widget hinzufügen: Startbildschirm lange drücken, Widgets, Arbeitszeit.

## Wichtig

Dieses Repository ist öffentlich. Den iCal-Link (enthält einen Token) **nie** in den Code oder in Issues schreiben, sondern nur in der App eingeben.

## Bauen

Jeder Push auf `main` startet den Workflow `APK bauen` und veröffentlicht die APK als Release `latest`.
