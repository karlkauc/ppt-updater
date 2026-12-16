# Sicherheit / Security

## Sicherheitslücke melden

Bitte Sicherheitslücken **nicht** über öffentliche Issues melden, sondern vertraulich über GitHub:
*Security → Report a vulnerability* („Private vulnerability reporting“) in diesem Repository.

Hilfreich sind: betroffene Version, Beschreibung, Schritte zum Nachstellen und mögliche Auswirkungen. Bitte keine echten
Zugangsdaten oder Daten mitschicken. Du erhältst eine Rückmeldung, sobald die Meldung geprüft ist; nach der Behebung
wird die Lücke in den Release-Notes genannt.

## Unterstützte Versionen

Sicherheitskorrekturen gibt es für die jeweils neueste veröffentlichte Version.

## Hintergrund

PPT Updater greift nur lesend auf Datenquellen zu und speichert keine Passwörter in Konfigurationsdateien
(Umgebungsvariable oder Windows-Anmeldeinformationsverwaltung). Datenflüsse und Betrieb beschreibt das IT-Handbuch
(<https://karlkauc.github.io/ppt-updater/en/it-handbook.html>, German: `de/it-handbook.html`).

---

**English:** Please do **not** report security vulnerabilities through public issues. Use GitHub's private
vulnerability reporting instead (*Security → Report a vulnerability*). Include the affected version, a description,
steps to reproduce and the possible impact, but no real credentials or data. Fixes are provided for the latest
release.
