package com.pptupdater.core.testsupport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Erzeugt die Beispieldaten der Demo: den markierten Teil von {@code examples/beispiel-datenbank.sql} und
 * {@code examples/beispiel-jahresrenditen.csv}. Aufruf: {@code ./gradlew :ppt-updater-core:exampleDatabase}.
 *
 * <p>Grundlage ist je Fonds eine tägliche Kursreihe seit Auflage (Zufallspfad mit festem Startwert, realistischer
 * Rendite und Schwankung, Abschwüngen 2022 und Frühjahr 2026). Alles andere wird daraus abgeleitet, damit die
 * Folien zusammenpassen: Kennzahlen, Monatsrenditen, Performanceübersicht je Anteilsklasse, Jahresrenditen, Vergleich,
 * Kursspanne. Bestand (Allokation, Sektoren, Anleihen nach Rating, Laufzeit und Währung, Top 10, Contribution,
 * Transaktionen) kommt aus einer festen Positionsliste. Risikoklassen und Stress-Szenarien stehen in
 * {@link ExampleWorkbook} (auch Excel-Quelle der Demo).
 *
 * <p>Alle Namen sind bekannte Emittenten; ISINs der Positionen sind erfunden ({@code …DEMO…}).
 * {@code ExampleDatabaseTest} prüft, dass die eingecheckten Dateien zum Generator passen.
 */
public final class ExampleDatabase {

    static final String BEGIN = "-- @generiert: ab hier erzeugt ExampleDatabase die Daten "
            + "(./gradlew :ppt-updater-core:exampleDatabase); nicht von Hand ändern";
    static final String END = "-- @generiert: Ende";
    static final LocalDate AS_OF = LocalDate.of(2026, 10, 31);
    private static final LocalDate YEAR_END = LocalDate.of(2025, 12, 31);
    private static final String[] MONTHS = {"Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt",
            "Nov", "Dez"};

    private ExampleDatabase() {
    }

    public static void main(String[] args) throws IOException {
        Path sql = Path.of(args.length > 0 ? args[0] : "examples/beispiel-datenbank.sql");
        Path csv = sql.resolveSibling("beispiel-jahresrenditen.csv");
        Files.writeString(sql, withSection(Files.readString(sql, StandardCharsets.UTF_8), sql()),
                StandardCharsets.UTF_8);
        Files.writeString(csv, csv(), StandardCharsets.UTF_8);
        System.out.println("Beispieldaten geschrieben: " + sql.toAbsolutePath() + ", " + csv.toAbsolutePath());
    }

    /** Ersetzt den markierten Teil (bis Dateiende) durch {@code section}. */
    static String withSection(String file, String section) {
        int start = file.indexOf(BEGIN);
        String head = start < 0 ? file.stripTrailing() + "\n\n" : file.substring(0, start);
        return head + section;
    }

    /** Markierter Teil der Datei, wie er eingecheckt sein muss. */
    static String section(String file) {
        int start = file.indexOf(BEGIN);
        return start < 0 ? "" : file.substring(start);
    }

    // --- Fonds und Anteilsklassen -------------------------------------------------------------------

    /** Ein Fonds der Demo mit Parametern der Kursreihe. */
    record Fund(String id, String name, LocalDate start, double volume, long seed, double drift, double vol,
                double benchDrift, double benchVol, double correlation, List<ShareClass> classes) {
    }

    /** Anteilsklasse: Aufschlag auf die Rendite der Klasse A (Kostenunterschied, Absicherung). */
    record ShareClass(String code, LocalDate start, double extraReturn, double noise) {
    }

    static final List<Fund> FUNDS = List.of(
            new Fund("F001", "Global Equity Fonds", LocalDate.of(2021, 1, 4), 480, 20292101L, 0.085, 0.145,
                    0.075, 0.13, 0.96, List.of(
                    new ShareClass("A", LocalDate.of(2021, 1, 4), 0, 0),
                    new ShareClass("I", LocalDate.of(2021, 1, 4), 0.008, 0),
                    new ShareClass("USD hedged", LocalDate.of(2023, 9, 1), 0.015, 0.0012))),
            new Fund("F002", "Euro Renten Fonds", LocalDate.of(2023, 6, 1), 210, 20264202L, 0.03, 0.045, 0.028,
                    0.04, 0.95, List.of(new ShareClass("A", LocalDate.of(2023, 6, 1), 0, 0))));

    /** Tägliche Reihe: Datum, Kurs Klasse A, Benchmark. */
    record Series(List<LocalDate> dates, double[] nav, double[] bench) {

        int indexOnOrBefore(LocalDate date) {
            int i = -1;
            for (int k = 0; k < dates.size() && !dates.get(k).isAfter(date); k++) {
                i = k;
            }
            return i;
        }

        double navAt(LocalDate date) {
            int i = indexOnOrBefore(date);
            return i < 0 ? Double.NaN : nav[i];
        }

        double benchAt(LocalDate date) {
            int i = indexOnOrBefore(date);
            return i < 0 ? Double.NaN : bench[i];
        }
    }

    private static final Map<String, Series> SERIES = new LinkedHashMap<>();

    static Series series(Fund f) {
        return SERIES.computeIfAbsent(f.id(), id -> generate(f));
    }

    private static Series generate(Fund f) {
        Random r = new Random(f.seed());
        List<LocalDate> dates = businessDays(f.start(), AS_OF);
        double[] nav = new double[dates.size()];
        double[] bench = new double[dates.size()];
        nav[0] = 100;
        bench[0] = 100;
        double other = Math.sqrt(1 - f.correlation() * f.correlation());
        for (int i = 1; i < dates.size(); i++) {
            double regime = regime(f, dates.get(i));
            double z = r.nextGaussian();
            double z2 = r.nextGaussian();
            double fundReturn = (f.drift() + regime) / 252 + f.vol() / Math.sqrt(252) * z;
            double benchReturn = (f.benchDrift() + regime) / 252
                    + f.benchVol() / Math.sqrt(252) * (f.correlation() * z + other * z2);
            nav[i] = round(nav[i - 1] * (1 + fundReturn), 4);
            bench[i] = round(bench[i - 1] * (1 + benchReturn), 4);
        }
        return new Series(dates, nav, bench);
    }

    /** Zusätzliche Rendite p. a. in Marktphasen: Abschwung 2022, Korrektur Frühjahr 2026, Erholung danach. */
    private static double regime(Fund f, LocalDate d) {
        boolean equity = f.id().equals("F001");
        if (d.getYear() == 2022) {
            return equity ? -0.30 : -0.16;
        }
        if (!d.isBefore(LocalDate.of(2026, 3, 2)) && d.isBefore(LocalDate.of(2026, 4, 17))) {
            return equity ? -0.45 : -0.10;
        }
        if (!d.isBefore(LocalDate.of(2026, 4, 17)) && d.isBefore(LocalDate.of(2026, 7, 1))) {
            return equity ? 0.20 : 0.03;
        }
        return 0;
    }

    /** Tägliche Kurse einer Anteilsklasse ab ihrem Start (Basis 100), abgeleitet aus Klasse A. */
    static double[] classNav(Fund f, ShareClass c) {
        Series s = series(f);
        Random r = new Random(f.seed() + c.code().hashCode());
        double[] result = new double[s.dates().size()];
        java.util.Arrays.fill(result, Double.NaN);
        int first = s.dates().indexOf(firstBusinessDayFrom(c.start()));
        result[first] = 100;
        for (int i = first + 1; i < result.length; i++) {
            double a = s.nav()[i] / s.nav()[i - 1] - 1;
            result[i] = round(result[i - 1] * (1 + a + c.extraReturn() / 252 + c.noise() * r.nextGaussian()), 4);
        }
        return result;
    }

    // --- Kennzahlen aus der Reihe -------------------------------------------------------------------

    /** Rendite zwischen zwei Stichtagen (Kurs am letzten Handelstag davor). */
    static double periodReturn(List<LocalDate> dates, double[] values, LocalDate from, LocalDate to) {
        double start = valueAt(dates, values, from);
        double end = valueAt(dates, values, to);
        return Double.isNaN(start) ? Double.NaN : end / start - 1;
    }

    private static double valueAt(List<LocalDate> dates, double[] values, LocalDate date) {
        double v = Double.NaN;
        for (int k = 0; k < dates.size() && !dates.get(k).isAfter(date); k++) {
            v = values[k];
        }
        return v;
    }

    /** Tägliche Renditen im Zeitraum ({@code from} exklusiv). */
    private static List<Double> dailyReturns(List<LocalDate> dates, double[] values, LocalDate from, LocalDate to) {
        List<Double> result = new ArrayList<>();
        for (int i = 1; i < dates.size(); i++) {
            LocalDate d = dates.get(i);
            if (d.isAfter(from) && !d.isAfter(to) && !Double.isNaN(values[i - 1])) {
                result.add(values[i] / values[i - 1] - 1);
            }
        }
        return result;
    }

    static double volatility(List<Double> returns) {
        double mean = returns.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double var = returns.stream().mapToDouble(x -> (x - mean) * (x - mean)).sum() / (returns.size() - 1);
        return Math.sqrt(var * 252);
    }

    static double maxDrawdown(List<LocalDate> dates, double[] values, LocalDate from, LocalDate to) {
        double peak = valueAt(dates, values, from);
        double worst = 0;
        for (int i = 0; i < dates.size(); i++) {
            LocalDate d = dates.get(i);
            if (d.isAfter(from) && !d.isAfter(to)) {
                peak = Math.max(peak, values[i]);
                worst = Math.min(worst, values[i] / peak - 1);
            }
        }
        return worst;
    }

    private static double trackingError(Series s, LocalDate from, LocalDate to) {
        List<Double> f = dailyReturns(s.dates(), s.nav(), from, to);
        List<Double> b = dailyReturns(s.dates(), s.bench(), from, to);
        List<Double> diff = new ArrayList<>();
        for (int i = 0; i < f.size(); i++) {
            diff.add(f.get(i) - b.get(i));
        }
        return volatility(diff);
    }

    // --- Positionen ---------------------------------------------------------------------------------

    /** Eine Position des Bestands; bei Anleihen mit Rating, Fälligkeit, Kupon und Rendite. */
    record Position(String assetClass, String name, String sector, String region, String currency, double weight,
                    String esg, String rating, LocalDate maturity, double coupon, double yield) {

        static Position equity(String name, String sector, String region, String currency, double weight) {
            return new Position("Aktien", name, sector, region, currency, weight, "ja", null, null, 0, 0);
        }

        static Position bond(String name, String sector, String rating, int maturityYear, String currency,
                             double coupon, double yield, double weight) {
            return new Position("Anleihen", name, sector, "Europa", currency, weight, "ja", rating,
                    LocalDate.of(maturityYear, 6, 15), coupon, yield);
        }

        static Position other(String assetClass, String name, String currency, double weight) {
            return new Position(assetClass, name, assetClass, "Global", currency, weight, "ja", null, null, 0, 0);
        }

        Position withEsg(String value) {
            return new Position(assetClass, name, sector, region, currency, weight, value, rating, maturity, coupon,
                    yield);
        }

        /** Modifizierte Duration einer endfälligen Anleihe mit jährlichem Kupon. */
        double duration() {
            if (maturity == null) {
                return 0;
            }
            double years = ChronoUnit.DAYS.between(AS_OF, maturity) / 365.25;
            double pv = 0;
            double weighted = 0;
            for (double t = years - Math.floor(years); t <= years + 1e-9; t += 1) {
                double cash = (t > years - 1e-9 ? 100 : 0) + coupon * 100;
                double discounted = cash / Math.pow(1 + yield, Math.max(t, 0.01));
                pv += discounted;
                weighted += Math.max(t, 0.01) * discounted;
            }
            return weighted / pv / (1 + yield);
        }

        boolean bond() {
            return maturity != null;
        }
    }

    static List<Position> positions(String fund) {
        List<Position> p = new ArrayList<>();
        if (fund.equals("F001")) {
            p.add(Position.equity("Microsoft", "IT", "Nordamerika", "USD", 0.060));
            p.add(Position.equity("Apple", "IT", "Nordamerika", "USD", 0.052));
            p.add(Position.equity("NVIDIA", "IT", "Nordamerika", "USD", 0.048));
            p.add(Position.equity("ASML", "IT", "Europa", "EUR", 0.041));
            p.add(Position.equity("Alphabet", "Kommunikation", "Nordamerika", "USD", 0.038));
            p.add(Position.equity("Amazon", "Konsum", "Nordamerika", "USD", 0.036));
            p.add(Position.equity("Taiwan Semiconductor", "IT", "Asien/Schwellenländer", "USD", 0.034));
            p.add(Position.equity("SAP", "IT", "Europa", "EUR", 0.033));
            p.add(Position.equity("JPMorgan Chase", "Finanzen", "Nordamerika", "USD", 0.031));
            p.add(Position.equity("Nestlé", "Basiskonsum", "Europa", "CHF", 0.030));
            p.add(Position.equity("Allianz", "Finanzen", "Europa", "EUR", 0.029));
            p.add(Position.equity("Siemens", "Industrie", "Europa", "EUR", 0.029));
            p.add(Position.equity("Novo Nordisk", "Gesundheit", "Europa", "DKK", 0.028));
            p.add(Position.equity("Roche", "Gesundheit", "Europa", "CHF", 0.027));
            p.add(Position.equity("Schneider Electric", "Industrie", "Europa", "EUR", 0.024));
            p.add(Position.equity("LVMH", "Konsum", "Europa", "EUR", 0.022));
            p.add(Position.equity("UnitedHealth", "Gesundheit", "Nordamerika", "USD", 0.022));
            p.add(Position.equity("Shell", "Energie", "Europa", "GBP", 0.021).withEsg("nein"));
            p.add(Position.equity("HSBC", "Finanzen", "Europa", "GBP", 0.020));
            p.add(Position.equity("Toyota", "Konsum", "Asien/Schwellenländer", "JPY", 0.020));
            p.add(Position.equity("Samsung Electronics", "IT", "Asien/Schwellenländer", "USD", 0.019));
            p.add(Position.equity("Caterpillar", "Industrie", "Nordamerika", "USD", 0.018));
            p.add(Position.equity("TotalEnergies", "Energie", "Europa", "EUR", 0.017).withEsg("nein"));
            p.add(Position.equity("Iberdrola", "Versorger", "Europa", "EUR", 0.015));
            p.add(Position.bond("Bund 2034", "Staatsanleihen", "AAA", 2034, "EUR", 0.022, 0.026, 0.030));
            p.add(Position.bond("US Treasury 2033", "Staatsanleihen", "AAA", 2033, "USD", 0.04, 0.041, 0.025));
            p.add(Position.bond("OAT 2033", "Staatsanleihen", "AA", 2033, "EUR", 0.03, 0.031, 0.015));
            p.add(Position.bond("BTP 2031", "Staatsanleihen", "BBB", 2031, "EUR", 0.035, 0.034, 0.012)
                    .withEsg("nein"));
            p.add(Position.bond("KfW 2030", "Supranationale", "AAA", 2030, "EUR", 0.025, 0.024, 0.010));
            p.add(Position.other("Rohstoffe", "Gold ETC", "USD", 0.030).withEsg("nein"));
            p.add(Position.other("Liquidität", "Tagesgeld USD", "USD", 0.015));
            p.add(Position.other("Liquidität", "Tagesgeld EUR", "EUR", 0.0));
        } else {
            p.add(Position.bond("Bund 2027", "Staatsanleihen", "AAA", 2027, "EUR", 0.005, 0.021, 0.055));
            p.add(Position.bond("Bund 2031", "Staatsanleihen", "AAA", 2031, "EUR", 0.0, 0.023, 0.060));
            p.add(Position.bond("Bund 2034", "Staatsanleihen", "AAA", 2034, "EUR", 0.022, 0.026, 0.070));
            p.add(Position.bond("Bund 2045", "Staatsanleihen", "AAA", 2045, "EUR", 0.025, 0.029, 0.030));
            p.add(Position.bond("OAT 2028", "Staatsanleihen", "AA", 2028, "EUR", 0.0075, 0.024, 0.050));
            p.add(Position.bond("OAT 2033", "Staatsanleihen", "AA", 2033, "EUR", 0.03, 0.031, 0.060));
            p.add(Position.bond("OAT 2040", "Staatsanleihen", "AA", 2040, "EUR", 0.005, 0.035, 0.025));
            p.add(Position.bond("BTP 2029", "Staatsanleihen", "BBB", 2029, "EUR", 0.028, 0.029, 0.045)
                    .withEsg("nein"));
            p.add(Position.bond("BTP 2031", "Staatsanleihen", "BBB", 2031, "EUR", 0.035, 0.034, 0.045)
                    .withEsg("nein"));
            p.add(Position.bond("Spanien 2030", "Staatsanleihen", "A", 2030, "EUR", 0.0125, 0.027, 0.045));
            p.add(Position.bond("Spanien 2035", "Staatsanleihen", "A", 2035, "EUR", 0.0315, 0.032, 0.035));
            p.add(Position.bond("Österreich 2029", "Staatsanleihen", "AA", 2029, "EUR", 0.005, 0.024, 0.040));
            p.add(Position.bond("Österreich 2034", "Staatsanleihen", "AA", 2034, "EUR", 0.029, 0.029, 0.035));
            p.add(Position.bond("Niederlande 2032", "Staatsanleihen", "AAA", 2032, "EUR", 0.025, 0.025, 0.030));
            p.add(Position.bond("KfW 2028", "Supranationale", "AAA", 2028, "EUR", 0.0125, 0.022, 0.035));
            p.add(Position.bond("EIB 2031", "Supranationale", "AAA", 2031, "EUR", 0.02, 0.024, 0.030));
            p.add(Position.bond("Erste Group Pfandbrief 2029", "Pfandbriefe", "AAA", 2029, "EUR", 0.0275, 0.026,
                    0.040));
            p.add(Position.bond("Deutsche Pfandbriefbank 2031", "Pfandbriefe", "AA", 2031, "EUR", 0.03, 0.029,
                    0.035));
            p.add(Position.bond("Siemens 2030", "Unternehmensanleihen", "A", 2030, "EUR", 0.03, 0.031, 0.030));
            p.add(Position.bond("Allianz 2032", "Unternehmensanleihen", "A", 2032, "EUR", 0.035, 0.034, 0.025));
            p.add(Position.bond("Iberdrola 2031", "Unternehmensanleihen", "BBB", 2031, "EUR", 0.032, 0.033,
                    0.025));
            p.add(Position.bond("Volkswagen 2029", "Unternehmensanleihen", "BBB", 2029, "EUR", 0.0375, 0.037,
                    0.025));
            p.add(Position.bond("Telefónica 2030", "Unternehmensanleihen", "BBB", 2030, "EUR", 0.035, 0.036,
                    0.020));
            p.add(Position.bond("Ford Credit 2028", "Unternehmensanleihen", "BB", 2028, "EUR", 0.045, 0.048,
                    0.015).withEsg("nein"));
            p.add(Position.bond("US Treasury 2030", "Staatsanleihen", "AAA", 2030, "USD", 0.04, 0.039, 0.020));
            p.add(Position.other("Liquidität", "Tagesgeld EUR", "EUR", 0.0));
        }
        if (fund.equals("F001")) {
            // Aktienquote rund 82 %
            p.replaceAll(x -> x.assetClass().equals("Aktien") ? new Position(x.assetClass(), x.name(), x.sector(),
                    x.region(), x.currency(), round(x.weight() * 1.15, 4), x.esg(), null, null, 0, 0) : x);
        }
        // Liquidität EUR gleicht auf 100 % aus
        double rest = 1 - p.stream().mapToDouble(Position::weight).sum();
        Position last = p.removeLast();
        p.add(new Position(last.assetClass(), last.name(), last.sector(), last.region(), last.currency(),
                round(rest, 4), last.esg(), null, null, 0, 0));
        if (rest < 0.01) {
            throw new IllegalStateException("Positionen von " + fund + " ergeben mehr als 99 %: " + (1 - rest));
        }
        return p;
    }

    private static final Map<String, Double> EQUITY_BENCHMARK = new LinkedHashMap<>();

    static {
        EQUITY_BENCHMARK.put("IT", 0.25);
        EQUITY_BENCHMARK.put("Finanzen", 0.16);
        EQUITY_BENCHMARK.put("Gesundheit", 0.11);
        EQUITY_BENCHMARK.put("Industrie", 0.11);
        EQUITY_BENCHMARK.put("Konsum", 0.10);
        EQUITY_BENCHMARK.put("Kommunikation", 0.08);
        EQUITY_BENCHMARK.put("Basiskonsum", 0.06);
        EQUITY_BENCHMARK.put("Energie", 0.04);
        EQUITY_BENCHMARK.put("Versorger", 0.03);
    }

    private static final Map<String, Double> BOND_BENCHMARK = Map.of("Staatsanleihen", 0.62, "Supranationale",
            0.10, "Pfandbriefe", 0.12, "Unternehmensanleihen", 0.16);

    // --- SQL ----------------------------------------------------------------------------------------

    static String sql() {
        StringBuilder b = new StringBuilder(BEGIN).append("\n");
        b.append("""
                -- Tägliche Kurse seit Auflage (Klasse A) und Benchmark; alle Kennzahlen unten sind daraus berechnet.
                """);
        performance(b);
        kpis(b);
        periodReturns(b);
        monthlyReturns(b);
        comparison(b);
        prices(b);
        peers(b);
        yearlyReturns(b);
        holdings(b);
        allocation(b);
        sectors(b);
        bondBreakdown(b);
        assetHistory(b);
        contribution(b);
        transactions(b);
        status(b);
        risk(b);
        return b.append(END).append("\n").toString();
    }

    private static void performance(StringBuilder b) {
        b.append("""
                CREATE TABLE fund_performance (
                    fund_id   VARCHAR(10),
                    nav_date  DATE,
                    nav       DECIMAL(12, 4),
                    benchmark DECIMAL(12, 4)
                );
                """);
        List<String> rows = new ArrayList<>();
        for (Fund f : FUNDS) {
            Series s = series(f);
            for (int i = 0; i < s.dates().size(); i++) {
                rows.add(row(str(f.id()), s.dates().get(i), dec(s.nav()[i], 4), dec(s.bench()[i], 4)));
            }
        }
        insert(b, "fund_performance", rows);
    }

    private static void kpis(StringBuilder b) {
        b.append("""
                -- Kennzahlen (Folie 2): Monat Oktober und seit Jahresbeginn
                CREATE TABLE fund_kpi (
                    fund_id     VARCHAR(10),
                    as_of       DATE,
                    label       VARCHAR(50),
                    value_month DECIMAL(10, 6),
                    value_ytd   DECIMAL(10, 6),
                    sort_order  INT
                );
                """);
        LocalDate monthStart = AS_OF.withDayOfMonth(1).minusDays(1);
        List<String> rows = new ArrayList<>();
        for (Fund f : FUNDS) {
            Series s = series(f);
            List<String[]> values = new ArrayList<>();
            values.add(new String[] {"Wertentwicklung",
                    dec(periodReturn(s.dates(), s.nav(), monthStart, AS_OF), 6),
                    dec(periodReturn(s.dates(), s.nav(), YEAR_END, AS_OF), 6)});
            values.add(new String[] {"Volatilität",
                    dec(volatility(dailyReturns(s.dates(), s.nav(), monthStart, AS_OF)), 6),
                    dec(volatility(dailyReturns(s.dates(), s.nav(), YEAR_END, AS_OF)), 6)});
            // F002 hat genau so viele Kennzahlen wie die Vorlage Datenzeilen (Lauf ohne Warnung)
            if (f.id().equals("F001")) {
                values.add(new String[] {"Tracking Error", dec(trackingError(s, monthStart, AS_OF), 6),
                        dec(trackingError(s, YEAR_END, AS_OF), 6)});
                double ddYtd = maxDrawdown(s.dates(), s.nav(), YEAR_END, AS_OF);
                if (ddYtd > -0.05 || ddYtd < -0.15) {
                    throw new IllegalStateException("Max. Drawdown seit Jahresbeginn unplausibel: " + ddYtd);
                }
                values.add(new String[] {"Max. Drawdown", dec(maxDrawdown(s.dates(), s.nav(), monthStart, AS_OF), 6),
                        dec(ddYtd, 6)});
            }
            for (int i = 0; i < values.size(); i++) {
                rows.add(row(str(f.id()), AS_OF, str(values.get(i)[0]), values.get(i)[1], values.get(i)[2],
                        String.valueOf(i + 1)));
            }
        }
        insert(b, "fund_kpi", rows);
    }

    private static void periodReturns(StringBuilder b) {
        b.append("""
                -- Performanceübersicht (Folien 3 und 4) je Anteilsklasse und Benchmark; p. a. ab Auflage der Klasse
                CREATE TABLE fund_period_return (
                    fund_id      VARCHAR(10),
                    as_of        DATE,
                    share_class  VARCHAR(20),
                    label        VARCHAR(40),
                    start_date   DATE,
                    from_1y      DATE,
                    r_1m         DECIMAL(10, 6),
                    r_3m         DECIMAL(10, 6),
                    r_ytd        DECIMAL(10, 6),
                    r_1y         DECIMAL(10, 6),
                    r_since      DECIMAL(10, 6),
                    r_since_pa   DECIMAL(10, 6),
                    vol_1y       DECIMAL(10, 6),
                    sort_order   INT
                );
                """);
        List<String> rows = new ArrayList<>();
        LocalDate from1y = AS_OF.minusYears(1);
        for (Fund f : FUNDS) {
            Series s = series(f);
            int order = 1;
            for (ShareClass c : f.classes()) {
                double[] v = classNav(f, c);
                rows.add(periodRow(f, s.dates(), v, c.code(), "Anteilsklasse " + c.code(), c.start(), from1y,
                        order++));
            }
            rows.add(periodRow(f, s.dates(), s.bench(), null, "Benchmark", f.start(), from1y, order));
        }
        insert(b, "fund_period_return", rows);
    }

    private static String periodRow(Fund f, List<LocalDate> dates, double[] v, String code, String label,
                                    LocalDate start, LocalDate from1y, int order) {
        LocalDate first = firstBusinessDayFrom(start);
        double since = periodReturn(dates, v, first, AS_OF);
        double years = ChronoUnit.DAYS.between(first, AS_OF) / 365.25;
        double sincePa = Math.pow(1 + since, 1 / years) - 1;
        boolean fullYear = !first.isAfter(from1y);
        return row(str(f.id()), AS_OF, code == null ? "NULL" : str(code), str(label), date(first), date(from1y),
                dec(periodReturn(dates, v, AS_OF.minusMonths(1), AS_OF), 6),
                dec(periodReturn(dates, v, AS_OF.minusMonths(3), AS_OF), 6),
                dec(periodReturn(dates, v, YEAR_END, AS_OF), 6),
                fullYear ? dec(periodReturn(dates, v, from1y, AS_OF), 6) : "NULL",
                dec(since, 6), dec(sincePa, 6),
                fullYear ? dec(volatility(dailyReturns(dates, v, from1y, AS_OF)), 6) : "NULL",
                String.valueOf(order));
    }

    private static List<LocalDate> monthEnds() {
        List<LocalDate> result = new ArrayList<>();
        for (LocalDate d = AS_OF.minusYears(1); !d.isAfter(AS_OF); d = d.plusMonths(1)
                .with(TemporalAdjusters.lastDayOfMonth())) {
            result.add(d.with(TemporalAdjusters.lastDayOfMonth()));
        }
        return result;
    }

    private static void monthlyReturns(StringBuilder b) {
        b.append("""
                -- Monatsrenditen der letzten zwölf Monate (Folie 7, zweistufige Kategorien; Folie 8, Punktdiagramm)
                CREATE TABLE fund_monthly_return (
                    fund_id          VARCHAR(10),
                    month_end        DATE,
                    year_no          INT,
                    month_name       VARCHAR(10),
                    fund_return      DECIMAL(8, 6),
                    benchmark_return DECIMAL(8, 6)
                );
                """);
        List<String> rows = new ArrayList<>();
        List<LocalDate> ends = monthEnds();
        for (Fund f : FUNDS) {
            Series s = series(f);
            for (int i = 1; i < ends.size(); i++) {
                LocalDate d = ends.get(i);
                rows.add(row(str(f.id()), date(d), String.valueOf(d.getYear()), str(MONTHS[d.getMonthValue() - 1]),
                        dec(periodReturn(s.dates(), s.nav(), ends.get(i - 1), d), 6),
                        dec(periodReturn(s.dates(), s.bench(), ends.get(i - 1), d), 6)));
            }
        }
        insert(b, "fund_monthly_return", rows);
    }

    private static void comparison(StringBuilder b) {
        b.append("""
                -- Vergleich in langer Form (Folie 6): eine Zeile je Monat und Reihe, Basis 100 vor zwölf Monaten
                CREATE TABLE fund_comparison (
                    fund_id     VARCHAR(10),
                    value_date  DATE,
                    series_name VARCHAR(30),
                    index_value DECIMAL(12, 4)
                );
                """);
        List<String> rows = new ArrayList<>();
        List<LocalDate> ends = monthEnds();
        for (Fund f : FUNDS) {
            Series s = series(f);
            double peer = 100;
            for (int i = 0; i < ends.size(); i++) {
                LocalDate d = ends.get(i);
                if (i > 0) {
                    double fm = periodReturn(s.dates(), s.nav(), ends.get(i - 1), d);
                    double bm = periodReturn(s.dates(), s.bench(), ends.get(i - 1), d);
                    peer *= 1 + 0.5 * fm + 0.5 * bm - 0.0012;
                }
                rows.add(row(str(f.id()), d, str("Fonds"),
                        dec(s.navAt(d) / s.navAt(ends.getFirst()) * 100, 2)));
                rows.add(row(str(f.id()), d, str("Benchmark"),
                        dec(s.benchAt(d) / s.benchAt(ends.getFirst()) * 100, 2)));
                rows.add(row(str(f.id()), d, str("Peergroup"), dec(peer, 2)));
            }
        }
        insert(b, "fund_comparison", rows);
    }

    private static void prices(StringBuilder b) {
        b.append("""
                -- Kursspanne der letzten zehn Handelstage (Folie 8): Schluss = Rechenwert, Hoch/Tief im Tagesverlauf
                CREATE TABLE fund_price (
                    fund_id    VARCHAR(10),
                    price_date DATE,
                    high       DECIMAL(10, 2),
                    low        DECIMAL(10, 2),
                    close      DECIMAL(10, 2)
                );
                """);
        List<String> rows = new ArrayList<>();
        for (Fund f : FUNDS) {
            Series s = series(f);
            Random r = new Random(f.seed() + 7);
            int last = s.indexOnOrBefore(AS_OF);
            for (int i = last - 9; i <= last; i++) {
                double close = s.nav()[i];
                double range = f.vol() / Math.sqrt(252) * close;
                double high = Math.max(close, s.nav()[i - 1]) + range * (0.2 + 0.6 * r.nextDouble());
                double low = Math.min(close, s.nav()[i - 1]) - range * (0.2 + 0.6 * r.nextDouble());
                rows.add(row(str(f.id()), s.dates().get(i), dec(high, 2), dec(low, 2), dec(close, 2)));
            }
        }
        insert(b, "fund_price", rows);
    }

    private static void peers(StringBuilder b) {
        b.append("""
                -- Peergroup (Folie 15, Blasen): Volatilität und Rendite 1 Jahr, Volumen in Mio. EUR
                CREATE TABLE fund_peer (
                    fund_id    VARCHAR(10),
                    as_of      DATE,
                    peer_name  VARCHAR(40),
                    volatility DECIMAL(6, 4),
                    return_1y  DECIMAL(6, 4),
                    volume     DECIMAL(10, 2),
                    sort_order INT
                );
                """);
        List<String> rows = new ArrayList<>();
        for (Fund f : FUNDS) {
            Series s = series(f);
            LocalDate from1y = AS_OF.minusYears(1);
            double vol = volatility(dailyReturns(s.dates(), s.nav(), from1y, AS_OF));
            double ret = periodReturn(s.dates(), s.nav(), from1y, AS_OF);
            rows.add(row(str(f.id()), AS_OF, str(f.name()), dec(vol, 4), dec(ret, 4), dec(f.volume(), 2), "1"));
            Random r = new Random(f.seed() + 11);
            String[] names = f.id().equals("F001")
                    ? new String[] {"Wettbewerber A", "Wettbewerber B", "Wettbewerber C", "Wettbewerber D",
                            "Wettbewerber E", "Wettbewerber F"}
                    : new String[] {"Wettbewerber G", "Wettbewerber H", "Wettbewerber I", "Wettbewerber J"};
            for (int i = 0; i < names.length; i++) {
                double v = vol * (0.75 + 0.5 * r.nextDouble());
                double x = ret + (v - vol) * 0.4 + (r.nextDouble() - 0.5) * vol * 0.4;
                double size = f.volume() * (0.4 + 1.8 * r.nextDouble());
                rows.add(row(str(f.id()), AS_OF, str(names[i]), dec(v, 4), dec(x, 4), dec(size, 2),
                        String.valueOf(i + 2)));
            }
        }
        insert(b, "fund_peer", rows);
    }

    /** Kalenderjahresrenditen je Anteilsklasse; leer, wenn die Klasse im Jahr noch nicht bestand. */
    static Map<String, List<String>> yearlyTable() {
        Map<String, List<String>> result = new LinkedHashMap<>();
        for (Fund f : FUNDS) {
            Series s = series(f);
            for (ShareClass c : f.classes()) {
                double[] v = classNav(f, c);
                List<String> years = new ArrayList<>();
                for (int year = 2022; year <= 2025; year++) {
                    LocalDate from = LocalDate.of(year - 1, 12, 31);
                    boolean full = !firstBusinessDayFrom(c.start()).isAfter(from);
                    years.add(full ? dec(periodReturn(s.dates(), v, from, LocalDate.of(year, 12, 31)) * 100, 1)
                            : null);
                }
                result.put(f.id() + ";" + c.code(), years);
            }
        }
        return result;
    }

    private static void yearlyReturns(StringBuilder b) {
        b.append("""
                -- Gleiche Werte wie beispiel-jahresrenditen.csv (Datenquelle „renditen“) in Prozent; für Tests und
                -- PostgreSQL, die alle Quellen aus diesem Skript bedienen
                CREATE TABLE jahresrenditen (
                    fonds         VARCHAR(10),
                    anteilsklasse VARCHAR(20),
                    jahr_2022     DECIMAL(5, 1),
                    jahr_2023     DECIMAL(5, 1),
                    jahr_2024     DECIMAL(5, 1),
                    jahr_2025     DECIMAL(5, 1)
                );
                """);
        List<String> rows = new ArrayList<>();
        yearlyTable().forEach((key, years) -> {
            String[] k = key.split(";");
            List<String> values = new ArrayList<>(List.of(str(k[0]), str(k[1])));
            years.forEach(y -> values.add(y == null ? "NULL" : y));
            rows.add(row(values.toArray()));
        });
        insert(b, "jahresrenditen", rows);
    }

    /** Inhalt von {@code beispiel-jahresrenditen.csv} (Semikolon, Dezimalkomma). */
    static String csv() {
        StringBuilder b = new StringBuilder("Fonds;Anteilsklasse;Jahr 2022;Jahr 2023;Jahr 2024;Jahr 2025\n");
        yearlyTable().forEach((key, years) -> {
            b.append(key);
            years.forEach(y -> b.append(';').append(y == null ? "" : y.replace('.', ',')));
            b.append('\n');
        });
        return b.toString();
    }

    private static void holdings(StringBuilder b) {
        b.append("""
                -- Vollständiger Bestand (Folie 13, Folgefolien) und die zehn größten Positionen daraus (Folie 12)
                CREATE TABLE fund_position (
                    fund_id      VARCHAR(10),
                    as_of        DATE,
                    asset_class  VARCHAR(30),
                    position     VARCHAR(60),
                    isin         VARCHAR(12),
                    currency     CHAR(3),
                    weight       DECIMAL(6, 4),
                    market_value DECIMAL(10, 2),
                    esg          VARCHAR(4),
                    sort_order   INT
                );
                """);
        List<String> rows = new ArrayList<>();
        List<String> top = new ArrayList<>();
        for (Fund f : FUNDS) {
            List<Position> all = positions(f.id());
            int order = 1;
            for (String assetClass : List.of("Aktien", "Anleihen", "Rohstoffe", "Liquidität")) {
                for (Position p : all.stream().filter(p -> p.assetClass().equals(assetClass))
                        .sorted(Comparator.comparingDouble(Position::weight).reversed()).toList()) {
                    rows.add(row(str(f.id()), AS_OF, str(p.assetClass()), str(p.name()), str(isin(p)), str(p.currency()),
                            dec(p.weight(), 4), dec(p.weight() * f.volume(), 2), str(p.esg()),
                            String.valueOf(order++)));
                }
            }
            List<Position> largest = all.stream().filter(p -> !p.assetClass().equals("Liquidität"))
                    .sorted(Comparator.comparingDouble(Position::weight).reversed()).limit(10).toList();
            for (int i = 0; i < largest.size(); i++) {
                Position p = largest.get(i);
                top.add(row(str(f.id()), AS_OF, str(p.name()), dec(p.weight(), 4),
                        str("https://example.com/positionen/" + slug(p.name())), String.valueOf(i + 1)));
            }
        }
        insert(b, "fund_position", rows);
        b.append("""
                CREATE TABLE fund_holding (
                    fund_id    VARCHAR(10),
                    as_of      DATE,
                    position   VARCHAR(100),
                    weight     DECIMAL(5, 4),
                    info_url   VARCHAR(200),
                    sort_order INT
                );
                """);
        insert(b, "fund_holding", top);
    }

    private static void allocation(StringBuilder b) {
        b.append("""
                -- Anlageklassen (Folie 9, Ring) als Summe des Bestands
                CREATE TABLE fund_allocation (
                    fund_id     VARCHAR(10),
                    as_of       DATE,
                    asset_class VARCHAR(30),
                    share       DECIMAL(5, 4),
                    sort_order  INT
                );
                """);
        List<String> rows = new ArrayList<>();
        for (Fund f : FUNDS) {
            Map<String, Double> sums = sum(positions(f.id()), Position::assetClass);
            int order = 1;
            for (var e : sums.entrySet()) {
                rows.add(row(str(f.id()), AS_OF, str(e.getKey()), dec(e.getValue(), 4), String.valueOf(order++)));
            }
        }
        insert(b, "fund_allocation", rows);
    }

    private static void sectors(StringBuilder b) {
        b.append("""
                -- Sektoren gegen Benchmark (Folie 9, Balken): Aktien nach Branche bzw. Anleihen nach Art, Anteil am
                -- Aktien- bzw. Anleihenvermögen
                CREATE TABLE fund_sector (
                    fund_id          VARCHAR(10),
                    as_of            DATE,
                    sector           VARCHAR(40),
                    fund_weight      DECIMAL(5, 4),
                    benchmark_weight DECIMAL(5, 4),
                    sort_order       INT
                );
                """);
        List<String> rows = new ArrayList<>();
        for (Fund f : FUNDS) {
            String main = f.id().equals("F001") ? "Aktien" : "Anleihen";
            List<Position> part = positions(f.id()).stream().filter(p -> p.assetClass().equals(main)).toList();
            double total = part.stream().mapToDouble(Position::weight).sum();
            Map<String, Double> sums = sum(part, Position::sector);
            Map<String, Double> bench = main.equals("Aktien") ? EQUITY_BENCHMARK : BOND_BENCHMARK;
            List<Map.Entry<String, Double>> sorted = sums.entrySet().stream()
                    .sorted(Map.Entry.<String, Double>comparingByValue().reversed()).toList();
            int order = 1;
            for (var e : sorted) {
                rows.add(row(str(f.id()), AS_OF, str(e.getKey()), dec(e.getValue() / total, 4),
                        dec(bench.getOrDefault(e.getKey(), 0.0), 4), String.valueOf(order++)));
            }
        }
        insert(b, "fund_sector", rows);
    }

    private static void bondBreakdown(StringBuilder b) {
        b.append("""
                -- Positionierung Anleihen (Folie 11): Rating und Laufzeit als Anteil am Anleihenvermögen, Währungen
                -- als Anteil am gesamten Fondsvermögen
                CREATE TABLE fund_bond_breakdown (
                    fund_id    VARCHAR(10),
                    as_of      DATE,
                    dimension  VARCHAR(20),
                    bucket     VARCHAR(30),
                    share      DECIMAL(6, 4),
                    sort_order INT
                );
                """);
        List<String> rows = new ArrayList<>();
        List<String> kpis = new ArrayList<>();
        for (Fund f : FUNDS) {
            List<Position> all = positions(f.id());
            List<Position> bonds = all.stream().filter(Position::bond).toList();
            double total = bonds.stream().mapToDouble(Position::weight).sum();
            List<String> ratings = List.of("AAA", "AA", "A", "BBB", "BB");
            int order = 1;
            for (String rating : ratings) {
                double share = bonds.stream().filter(p -> p.rating().equals(rating)).mapToDouble(Position::weight)
                        .sum() / total;
                if (share > 0) {
                    rows.add(row(str(f.id()), AS_OF, str("rating"), str(rating.equals("BB") ? "BB und darunter" : rating),
                            dec(share, 4), String.valueOf(order++)));
                }
            }
            String[] buckets = {"bis 1 Jahr", "1–3 Jahre", "3–5 Jahre", "5–7 Jahre", "7–10 Jahre", "über 10 Jahre"};
            double[] limits = {1, 3, 5, 7, 10, Double.MAX_VALUE};
            order = 1;
            for (int i = 0; i < buckets.length; i++) {
                double low = i == 0 ? 0 : limits[i - 1];
                double high = limits[i];
                double share = bonds.stream().filter(p -> {
                    double years = ChronoUnit.DAYS.between(AS_OF, p.maturity()) / 365.25;
                    return years > low && years <= high;
                }).mapToDouble(Position::weight).sum() / total;
                rows.add(row(str(f.id()), AS_OF, str("laufzeit"), str(buckets[i]), dec(share, 4),
                        String.valueOf(order++)));
            }
            Map<String, Double> currencies = sum(all, Position::currency);
            List<Map.Entry<String, Double>> sorted = currencies.entrySet().stream()
                    .sorted(Map.Entry.<String, Double>comparingByValue().reversed()).toList();
            order = 1;
            double others = 0;
            for (int i = 0; i < sorted.size(); i++) {
                if (i < 5) {
                    rows.add(row(str(f.id()), AS_OF, str("waehrung"), str(sorted.get(i).getKey()),
                            dec(sorted.get(i).getValue(), 4), String.valueOf(order++)));
                } else {
                    others += sorted.get(i).getValue();
                }
            }
            if (others > 0) {
                rows.add(row(str(f.id()), AS_OF, str("waehrung"), str("Sonstige"), dec(others, 4),
                        String.valueOf(order)));
            }
            double duration = bonds.stream().mapToDouble(p -> p.weight() * p.duration()).sum() / total;
            double yield = bonds.stream().mapToDouble(p -> p.weight() * p.yield()).sum() / total;
            double coupon = bonds.stream().mapToDouble(p -> p.weight() * p.coupon()).sum() / total;
            String rating = averageRating(bonds, total);
            kpis.add(row(str(f.id()), AS_OF, str("Anleihenanteil"), str(percent(total)), "1"));
            kpis.add(row(str(f.id()), AS_OF, str("Modified Duration"), str(german(duration, 1) + " Jahre"), "2"));
            kpis.add(row(str(f.id()), AS_OF, str("Rendite bis Fälligkeit"), str(percent(yield)), "3"));
            kpis.add(row(str(f.id()), AS_OF, str("Durchschnittlicher Kupon"), str(percent(coupon)), "4"));
            kpis.add(row(str(f.id()), AS_OF, str("Durchschnittsrating"), str(rating), "5"));
        }
        insert(b, "fund_bond_breakdown", rows);
        b.append("""
                CREATE TABLE fund_bond_kpi (
                    fund_id    VARCHAR(10),
                    as_of      DATE,
                    label      VARCHAR(40),
                    value_text VARCHAR(20),
                    sort_order INT
                );
                """);
        insert(b, "fund_bond_kpi", kpis);
    }

    private static String averageRating(List<Position> bonds, double total) {
        List<String> scale = List.of("AAA", "AA", "A", "BBB", "BB");
        double score = bonds.stream().mapToDouble(p -> p.weight() * scale.indexOf(p.rating())).sum() / total;
        String[] notches = {"AAA", "AA+", "AA", "AA-", "A+", "A", "A-", "BBB+", "BBB", "BBB-", "BB+", "BB"};
        return notches[(int) Math.round(score * 3)];
    }

    private static void assetHistory(StringBuilder b) {
        b.append("""
                -- Anlageklassen im Zeitablauf (Folie 10, gestapelt auf 100 %): Monatsende, lange Form
                CREATE TABLE fund_asset_history (
                    fund_id     VARCHAR(10),
                    month_end   DATE,
                    asset_class VARCHAR(40),
                    share       DECIMAL(6, 4),
                    sort_order  INT
                );
                """);
        List<String> rows = new ArrayList<>();
        List<LocalDate> ends = monthEnds().subList(1, 13);
        for (Fund f : FUNDS) {
            List<Position> all = positions(f.id());
            Map<String, Double> now = f.id().equals("F001")
                    ? sum(all, p -> p.assetClass().equals("Aktien") ? "Aktien " + p.region() : p.assetClass())
                    : sum(all, p -> p.bond() ? p.sector() : p.assetClass());
            List<String> classes = new ArrayList<>(now.keySet());
            Random r = new Random(f.seed() + 13);
            double[] drift = classes.stream().mapToDouble(c -> (r.nextDouble() - 0.5) * 0.08).toArray();
            for (int m = 0; m < ends.size(); m++) {
                double back = (ends.size() - 1 - m) / (double) (ends.size() - 1);
                double[] raw = new double[classes.size()];
                double sum = 0;
                for (int c = 0; c < classes.size(); c++) {
                    raw[c] = Math.max(0.002, now.get(classes.get(c)) + drift[c] * back
                            + (r.nextDouble() - 0.5) * 0.01 * back);
                    sum += raw[c];
                }
                for (int c = 0; c < classes.size(); c++) {
                    rows.add(row(str(f.id()), ends.get(m), str(classes.get(c)), dec(raw[c] / sum, 4),
                            String.valueOf(c + 1)));
                }
            }
        }
        insert(b, "fund_asset_history", rows);
    }

    private static void contribution(StringBuilder b) {
        b.append("""
                -- Performance-Contribution seit Jahresbeginn (Folie 5): Beitrag = Ø Gewicht × Rendite der Position
                CREATE TABLE fund_contribution (
                    fund_id       VARCHAR(10),
                    as_of         DATE,
                    position      VARCHAR(60),
                    asset_class   VARCHAR(30),
                    avg_weight    DECIMAL(6, 4),
                    position_ytd  DECIMAL(8, 6),
                    contribution  DECIMAL(8, 6)
                );
                """);
        List<String> rows = new ArrayList<>();
        for (Fund f : FUNDS) {
            Series s = series(f);
            double fundYtd = periodReturn(s.dates(), s.nav(), YEAR_END, AS_OF);
            Random r = new Random(f.seed() + 17);
            for (Position p : positions(f.id())) {
                if (p.assetClass().equals("Liquidität")) {
                    continue;
                }
                double ret = switch (p.assetClass()) {
                    case "Aktien" -> fundYtd + r.nextGaussian() * 0.16;
                    case "Rohstoffe" -> 0.18 + r.nextGaussian() * 0.05;
                    default -> p.coupon() * 0.83 + (p.yield() - 0.03) * -p.duration() * 0.3
                            + r.nextGaussian() * 0.012;
                };
                double avg = p.weight() * (0.85 + 0.3 * r.nextDouble());
                rows.add(row(str(f.id()), AS_OF, str(p.name()), str(p.assetClass()), dec(avg, 4), dec(ret, 6),
                        dec(avg * ret, 6)));
            }
        }
        insert(b, "fund_contribution", rows);
    }

    private static void transactions(StringBuilder b) {
        b.append("""
                -- Transaktionen der letzten drei Monate (Folie 19, Anhang über mehrere Folien)
                CREATE TABLE fund_transaction (
                    fund_id    VARCHAR(10),
                    trade_date DATE,
                    side       VARCHAR(10),
                    position   VARCHAR(60),
                    isin       VARCHAR(12),
                    nominal    DECIMAL(14, 0),
                    price      DECIMAL(10, 2),
                    amount     DECIMAL(14, 2)
                );
                """);
        List<String> rows = new ArrayList<>();
        for (Fund f : FUNDS) {
            Random r = new Random(f.seed() + 19);
            List<Position> tradable = positions(f.id()).stream().filter(p -> !p.assetClass().equals("Liquidität"))
                    .toList();
            List<LocalDate> days = businessDays(AS_OF.minusMonths(3).plusDays(1), AS_OF);
            int count = f.id().equals("F001") ? 26 : 14;
            List<String[]> trades = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                LocalDate day = days.get(r.nextInt(days.size()));
                Position p = tradable.get(r.nextInt(tradable.size()));
                boolean buy = r.nextDouble() < 0.55;
                double amount = f.volume() * 1_000_000 * (0.002 + 0.008 * r.nextDouble());
                double price = p.bond() ? 95 + 10 * r.nextDouble() : 40 + 600 * r.nextDouble();
                double nominal = p.bond() ? Math.round(amount / price * 100 / 1000) * 1000
                        : Math.round(amount / price / 10) * 10;
                double value = p.bond() ? nominal * price / 100 : nominal * price;
                trades.add(new String[] {day.toString(), buy ? "Kauf" : "Verkauf", p.name(), isin(p),
                        dec(nominal, 0), dec(price, 2), dec(buy ? value : -value, 2)});
            }
            trades.sort(Comparator.comparing((String[] t) -> t[0]).thenComparing(t -> t[2]));
            for (String[] t : trades) {
                rows.add(row(str(f.id()), date(LocalDate.parse(t[0])), str(t[1]), str(t[2]), str(t[3]), t[4], t[5],
                        t[6]));
            }
        }
        insert(b, "fund_transaction", rows);
    }

    private static void status(StringBuilder b) {
        b.append("""
                -- Ampel und Investitionsgrad (Folie 12): investiert = alles außer Liquidität
                CREATE TABLE fund_status (
                    fund_id    VARCHAR(10),
                    as_of      DATE,
                    status     VARCHAR(10),
                    invested   DECIMAL(5, 4)
                );
                """);
        List<String> rows = new ArrayList<>();
        for (Fund f : FUNDS) {
            double cash = positions(f.id()).stream().filter(p -> p.assetClass().equals("Liquidität"))
                    .mapToDouble(Position::weight).sum();
            rows.add(row(str(f.id()), AS_OF, str(f.id().equals("F001") ? "grün" : "gelb"), dec(1 - cash, 4)));
        }
        insert(b, "fund_status", rows);
    }

    private static void risk(StringBuilder b) {
        b.append("""
                -- Dieselben Werte stehen in beispiel-risiko.xlsx (Datenquelle „risiko“ der Demo; ExampleWorkbookTest
                -- prüft das)
                CREATE TABLE risk_allocation (
                    fund_id    VARCHAR(10),
                    as_of      DATE,
                    risk_class VARCHAR(20),
                    share      DECIMAL(5, 4)
                );
                """);
        insert(b, "risk_allocation", ExampleWorkbook.ROWS.stream()
                .map(v -> row(str((String) v[0]), date((LocalDate) v[1]), str((String) v[2]),
                        ((java.math.BigDecimal) v[3]).toPlainString()))
                .toList());
        b.append("""
                CREATE TABLE stress_scenario (
                    fund_id    VARCHAR(10),
                    as_of      DATE,
                    scenario   VARCHAR(60),
                    period     VARCHAR(40),
                    pnl        DECIMAL(6, 4),
                    sort_order INT
                );
                """);
        insert(b, "stress_scenario", ExampleWorkbook.STRESS.stream()
                .map(v -> row(str((String) v[0]), date((LocalDate) v[1]), str((String) v[2]), str((String) v[3]),
                        ((java.math.BigDecimal) v[4]).toPlainString(), String.valueOf(v[5])))
                .toList());
    }

    // --- Hilfen -------------------------------------------------------------------------------------

    static List<LocalDate> businessDays(LocalDate from, LocalDate to) {
        List<LocalDate> result = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY
                    && !(d.getMonthValue() == 12 && (d.getDayOfMonth() == 25 || d.getDayOfMonth() == 26))
                    && !(d.getMonthValue() == 1 && d.getDayOfMonth() == 1)) {
                result.add(d);
            }
        }
        return result;
    }

    private static LocalDate firstBusinessDayFrom(LocalDate d) {
        return businessDays(d, d.plusDays(7)).getFirst();
    }

    private static Map<String, Double> sum(List<Position> positions, Function<Position, String> key) {
        return positions.stream().collect(Collectors.groupingBy(key, LinkedHashMap::new,
                Collectors.summingDouble(Position::weight)));
    }

    /** Erfundene, als Demo erkennbare ISIN: Länderkürzel nach Währung, „DEMO“, laufende Nummer. */
    private static String isin(Position p) {
        String country = switch (p.currency()) {
            case "USD" -> "US";
            case "GBP" -> "GB";
            case "CHF" -> "CH";
            case "JPY" -> "JP";
            case "DKK" -> "DK";
            default -> "EU";
        };
        return country + "DEMO" + String.format(Locale.ROOT, "%06d", Math.abs(p.name().hashCode()) % 1_000_000);
    }

    private static String slug(String name) {
        return java.text.Normalizer.normalize(name.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    private static void insert(StringBuilder b, String table, List<String> rows) {
        b.append("INSERT INTO ").append(table).append(" VALUES\n");
        b.append(rows.stream().map(r -> "    " + r).collect(Collectors.joining(",\n"))).append(";\n\n");
    }

    private static String row(Object... values) {
        return java.util.Arrays.stream(values).map(v -> v instanceof LocalDate d ? date(d) : String.valueOf(v))
                .collect(Collectors.joining(", ", "(", ")"));
    }

    private static String str(String s) {
        return "'" + s.replace("'", "''") + "'";
    }

    private static String date(LocalDate d) {
        return "DATE '" + d + "'";
    }

    static String dec(double v, int scale) {
        return java.math.BigDecimal.valueOf(v).setScale(scale, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static double round(double v, int scale) {
        return java.math.BigDecimal.valueOf(v).setScale(scale, java.math.RoundingMode.HALF_UP).doubleValue();
    }

    private static String percent(double v) {
        return german(v * 100, 1) + " %";
    }

    private static String german(double v, int scale) {
        return dec(v, scale).replace('.', ',');
    }
}
