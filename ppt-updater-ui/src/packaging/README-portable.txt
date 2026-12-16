PPT Updater – portable version / portable Version
=================================================

English
  Runs without installation, Java is included. Manual: https://karlkauc.github.io/ppt-updater/

  Windows
  - User interface:  start "PPT Updater.exe"
  - Command line:    ppt-updater.exe --help   (e.g. for the Task Scheduler)
  - Documentation:   Help (F1) in the user interface or app\docs\en\index.html
  - The folder can be placed anywhere, also on a network drive.

  macOS
  - Move "PPT Updater.app" to "Applications" and start it.
  - The app of the releases is signed and notarized by Apple. A package built without a certificate is
    unsigned: then allow it under System Settings → Privacy & Security → "Open Anyway", or in the Terminal:
    xattr -dr com.apple.quarantine "/Applications/PPT Updater.app"
  - Command line:    "/Applications/PPT Updater.app/Contents/MacOS/ppt-updater" --help

  Linux
  - User interface:  "PPT Updater/bin/PPT Updater"
  - Command line:    "PPT Updater/bin/ppt-updater" --help   (e.g. for cron or systemd timers)
  - Documentation:   Help (F1) in the user interface or "PPT Updater/lib/docs/en/index.html"

  Settings (recently used workspaces etc.) are stored per user by the operating system.

Deutsch
  Ohne Installation lauffähig, Java ist eingebaut. Handbuch: https://karlkauc.github.io/ppt-updater/de/

  Windows
  - Oberfläche:      "PPT Updater.exe" starten
  - Kommandozeile:   ppt-updater.exe --help   (z. B. für die Aufgabenplanung)
  - Dokumentation:   Hilfe (F1) in der Oberfläche oder app\docs\de\index.html
  - Der Ordner kann an beliebiger Stelle liegen, auch auf einem Netzlaufwerk.

  macOS
  - "PPT Updater.app" nach "Programme" ziehen und starten.
  - Die App der Releases ist von Apple signiert und notarisiert. Ein ohne Zertifikat gebautes Paket ist
    unsigniert: dann unter Systemeinstellungen → Datenschutz & Sicherheit → "Dennoch öffnen" freigeben oder im
    Terminal:  xattr -dr com.apple.quarantine "/Applications/PPT Updater.app"
  - Kommandozeile:   "/Applications/PPT Updater.app/Contents/MacOS/ppt-updater" --help

  Linux
  - Oberfläche:      "PPT Updater/bin/PPT Updater"
  - Kommandozeile:   "PPT Updater/bin/ppt-updater" --help   (z. B. für cron oder systemd-Timer)
  - Dokumentation:   Hilfe (F1) in der Oberfläche oder "PPT Updater/lib/docs/de/index.html"

  Einstellungen (zuletzt verwendete Arbeitsverzeichnisse usw.) speichert das Betriebssystem je Benutzer.
