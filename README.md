# PPT Updater

**Fill recurring PowerPoint, Excel and Word reports with current figures automatically – no more copy and paste.**

Monthly reports, fund factsheets, KPI overviews: many presentations look the same every month, only the figures
change. Copying values, tables and chart data by hand takes time and is error-prone. PPT Updater does this work.
Once set up, one click produces a new, completely filled presentation for every reporting date – in the layout of
your own template.

**Manual:** <https://karlkauc.github.io/ppt-updater/> (English and German) ·
**Download:** [Releases](../../releases) · **License:** [Apache 2.0](LICENSE)

<p>
  <img src="docs/images/template-3.png" alt="Template: line chart with six months of sample data" width="49%">
  <img src="docs/images/result-3.png" alt="Result: line chart with twelve months of NAV and benchmark" width="49%">
</p>
<p align="center"><em>Left the template with sample data, right the result of a run: a real PowerPoint chart with
the current values, colors and legend from the template.</em></p>

## What it does

- **The layout stays in PowerPoint.** You design as usual in PowerPoint. The app only replaces content: texts, table
  cells, chart data and images. Fonts, colors and positions come from the template.
- **Real PowerPoint charts.** Charts stay editable; "Edit Data" shows the new values.
- **The template is never modified.** Every run writes a new file, optionally also as PDF.
- **Traceable.** Every presentation comes with a report: which value came from which source and query, how many rows
  were returned, what was noticeable.
- **Robust.** An error in a single element does not stop the run. The element stays as in the template and the
  report names the reason.
- **Excel and Word too.** Excel workbooks (tables, named ranges, charts) and Word documents (content controls,
  bookmarks, tables, charts) are filled the same way.

## Who it is for

| Role | Task | Prerequisite |
|---|---|---|
| **Business user** | Choose a presentation, set the reporting date, start the run, check result and report | no SQL knowledge |
| **Power user** | Prepare templates, set up data sources and bindings, test queries | SQL, knowledge of the data models |
| **IT and operations** | Distribution, read-only database accounts, scheduled runs | – |

## How it works

1. **Prepare the template.** In PowerPoint, the elements to be filled get a name (Selection Pane, e.g. `chart_nav`
   or `tbl_key_figures`). Texts may contain placeholders such as `{asOfDate}`.
2. **Link.** A power user defines in the app which element is filled by which query. *Test query* and the slide
   preview show the result immediately.
3. **Generate.** The business user chooses presentation and reporting date and starts the run. The result is the
   finished presentation and its report.

![Main window of PPT Updater](docs/images/ui-en-main.png)

## What can be filled

- **Texts** with placeholders on slides, in table cells, chart titles, masters and speaker notes, with number and
  date formats (e.g. `{return:0.00%}`, `{asOfDate:MMMM yyyy}`) and bullet lists per data row.
- **Tables** that grow or shrink with the data, optionally spread over several slides, with formatting rules
  (e.g. negative values in red).
- **Charts** – line, bar, pie, area, bubble and more – with any number of categories and series, fixed corporate
  colors per series or category and controllable axis scaling.
- **Images**, e.g. the logo of a fund or a chart rendered elsewhere.
- **Shapes** as traffic light, progress bar or link.
- **Slides** removed, hidden, moved or repeated per data row depending on the data (e.g. one slide per region).
- **Manually maintained content** such as comments stays untouched.

## More features

- **Run parameters** such as reporting date or fund, also relative: `endOfMonth(-1)` is always the last day of the
  previous month, so scheduled runs need no fixed date.
- **Series run:** one presentation per fund, region or client in a single pass.
- **Checks** secure the data before the run, e.g. "allocation adds up to 100 %" or "key figures for the reporting
  date are loaded". A finding can stop the run.
- **Query library:** maintain shared SQL queries once and use them in all presentations.
- **Corporate colors** maintained centrally and used by name in charts and formatting rules.
- **Output:** file name with placeholders (e.g. `MonthlyReport_{fundId}_{asOfDate}.pptx`), PDF export, document
  properties, password protection, marking as final.
- **English and German** in the user interface, messages and report.

## Data sources

- **Databases** via JDBC: drivers for PostgreSQL, Oracle, SQL Server and MariaDB/MySQL are included, more can be
  added – e.g. DuckDB to query CSV and Parquet files directly with SQL.
- **Excel and CSV files**, e.g. planning workbooks or exports from other systems: sheets and Excel tables are queried
  like database tables.
- **REST interfaces** with JSON responses, e.g. internal KPI services; reporting date or fund are inserted into the
  address.
- **Fixed values** directly in the configuration, e.g. targets, thresholds or comments that are in no database.

Access is read-only. Passwords are never stored in configuration files, but encrypted in the Windows Credential
Manager or in environment variables.

## User interface and automation

The user interface follows Microsoft Office (ribbon, File view, keyboard shortcuts, light and dark theme). For batch
operation and the Windows Task Scheduler the same runs are available on the command line.

<p>
  <img src="docs/images/ui-en-presentations-bindings.png" alt="Binding of a chart with query and data preview" width="49%">
  <img src="docs/images/ui-en-run-result.png" alt="Result of a run with report per element" width="49%">
</p>

## Installation

Under [Releases](../../releases) there are packages with bundled Java (no Java installation needed):

| System | Installer | Portable |
|---|---|---|
| Windows 10/11 (x64) | `.msi` (no administrator rights needed) | `-portable.zip` |
| macOS (Apple Silicon, Intel) | `.dmg` | `-portable.zip` |
| Linux (x64, arm64) | `.deb`, `.rpm` | `-portable.tar.gz` |

The macOS app is not signed by Apple: on the first start, allow it under *System Settings → Privacy & Security →
Open Anyway*. A demo with sample template, sample database and Excel workbook starts directly in the app
(*Try the demo*).

## Documentation

- **User manual:** <https://karlkauc.github.io/ppt-updater/> – [English](https://karlkauc.github.io/ppt-updater/en/) ·
  [Deutsch](https://karlkauc.github.io/ppt-updater/de/): user interface, configuration, all binding types, formats,
  command line, messages and FAQ. The same pages are installed with the app (*Help*, <kbd>F1</kbd>).
- **IT handbook:** [data flows, security concept, operation, test evidence](https://karlkauc.github.io/ppt-updater/en/it-handbook.html).
- **For developers:** [DEVELOPMENT.md](DEVELOPMENT.md) – architecture, build and test, packages, release.

## Contributing

Bug reports, ideas and pull requests are welcome. Building, testing and conventions are described in
[CONTRIBUTING.md](CONTRIBUTING.md); please report security issues privately, see [SECURITY.md](SECURITY.md).

## License

PPT Updater is licensed under the [Apache License 2.0](LICENSE), see also [NOTICE](NOTICE). Bundled libraries keep
their own licenses; the app shows the complete list with a software bill of materials (SBOM) under *File → About*,
and it is in the `licenses` folder of the program directory. The included Oracle JDBC driver is licensed under the
*Oracle Free Use Terms and Conditions*: it may be used and redistributed freely but is not open source itself.

## Deutsch

PPT Updater befüllt wiederkehrende PowerPoint-, Excel- und Word-Berichte automatisch mit aktuellen Zahlen aus
Datenbanken (JDBC), Excel-/CSV-Dateien und REST-Schnittstellen – Texte, Tabellen, echte Diagramme und Bilder im
Layout der eigenen Vorlage. Desktop-App für Windows, macOS und Linux mit Kommandozeile; Oberfläche, Meldungen und Handbuch auf Deutsch und
Englisch. Das vollständige Handbuch auf Deutsch: <https://karlkauc.github.io/ppt-updater/de/>.
