package com.pptupdater.core.pptx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.binding.Binder;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.binding.ChartBinder;
import com.pptupdater.core.binding.ImageBinder;
import com.pptupdater.core.binding.ShapeBinder;
import com.pptupdater.core.binding.SlideBinder;
import com.pptupdater.core.binding.TableBinder;
import com.pptupdater.core.binding.TextBinder;
import com.pptupdater.core.config.AppendConfig;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.config.BindingType;
import com.pptupdater.core.config.ConfigException;
import com.pptupdater.core.config.LoadedPresentation;
import com.pptupdater.core.config.SlideMode;
import com.pptupdater.core.data.QueryException;
import com.pptupdater.core.data.QueryResult;
import com.pptupdater.core.document.DocumentFormat;
import com.pptupdater.core.document.Preparation;
import com.pptupdater.core.document.TemplateDocument;
import com.pptupdater.core.library.ResolvedQuery;
import com.pptupdater.core.run.BindingResult;
import com.pptupdater.core.run.BindingStatus;
import com.pptupdater.core.run.RunException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.ooxml.POIXMLDocument;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFGraphicFrame;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.xmlbeans.XmlObject;

/**
 * PowerPoint template: targets are named shapes ({@link ShapeIndex}). Before filling, slides are repeated per row
 * ({@code mode: repeat}) and tables are distributed over following slides ({@code rowsPerSlide}); afterwards
 * slides are removed, moved and appended ({@code append}).
 */
public final class PptxDocument implements TemplateDocument<NamedShape> {

    public static final String POTX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.presentationml.template.main+xml";
    public static final String PPTX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml";

    private static final Map<BindingType, Binder<NamedShape>> BINDERS = Map.of(
            BindingType.TEXT, new TextBinder(),
            BindingType.TABLE, new TableBinder(),
            BindingType.CHART, new ChartBinder(),
            BindingType.SLIDE, new SlideBinder(),
            BindingType.IMAGE, new ImageBinder(),
            BindingType.SHAPE, new ShapeBinder());

    private final XMLSlideShow show;
    private final LoadedPresentation presentation;
    private ShapeIndex index;
    /** Parameters per repeated slide (columns of the row, or page/pages). */
    private final Map<XSLFSlide, Map<String, Object>> slideParameters = new IdentityHashMap<>();
    /** Row slice per following slide, per binding index. */
    private final Map<Integer, Map<XSLFSlide, QueryResult>> pages = new LinkedHashMap<>();
    private final List<XSLFSlide> removals = new ArrayList<>();
    private final List<BindingReport.SlideMove> moves = new ArrayList<>();

    private PptxDocument(XMLSlideShow show, LoadedPresentation presentation) {
        this.show = show;
        this.presentation = presentation;
        this.index = ShapeIndex.of(show);
    }

    /** Opens a template ({@code .pptx} or {@code .potx}; the latter is saved as a presentation). */
    public static PptxDocument open(byte[] template, LoadedPresentation presentation) throws IOException {
        XMLSlideShow show = new XMLSlideShow(new ByteArrayInputStream(template));
        show.getPackage().replaceContentType(POTX_CONTENT_TYPE, PPTX_CONTENT_TYPE);
        return new PptxDocument(show, presentation);
    }

    @Override
    public DocumentFormat format() {
        return DocumentFormat.PPTX;
    }

    @Override
    public ShapeIndex index() {
        return index;
    }

    @Override
    public Binder<NamedShape> binder(BindingType type) {
        return BINDERS.get(type);
    }

    @Override
    public POIXMLDocument document() {
        return show;
    }

    @Override
    public void close() throws IOException {
        show.close();
    }

    // --- before filling ------------------------------------------------------------------------

    @Override
    public Map<Integer, BindingResult> prepare(Preparation preparation) {
        Map<Integer, BindingResult> done = new LinkedHashMap<>(expandRepeats(preparation));
        if (!done.isEmpty()) {
            index = ShapeIndex.of(show);
        }
        Map<Integer, BindingResult> failed = expandPages(preparation);
        if (!pages.isEmpty()) {
            index = ShapeIndex.of(show);
        }
        done.putAll(failed);
        return done;
    }

    /**
     * Slide bindings with {@code mode: repeat}: one copy of the slide directly after it per result row. The first
     * row applies to the slide itself; without rows it is removed. Run parameters take precedence over
     * columns of the same name.
     *
     * @return report entry per executed binding (index in the binding list)
     */
    private Map<Integer, BindingResult> expandRepeats(Preparation preparation) {
        Map<String, Object> parameters = preparation.parameters();
        Map<Integer, BindingResult> results = new LinkedHashMap<>();
        List<BindingConfig> bindings = presentation.config().bindings();
        for (int i = 0; i < bindings.size(); i++) {
            BindingConfig b = bindings.get(i);
            if (b.type() != BindingType.SLIDE || b.effectiveMode() != SlideMode.REPEAT) {
                continue;
            }
            long start = System.nanoTime();
            List<NamedShape> targets = index.find(b.shape());
            List<Integer> numbers = locations(targets);
            if (b.manual()) {
                results.put(i, new BindingResult(b.shape(), b.type(), BindingStatus.SKIPPED, numbers, null, null,
                        null, 0, List.of(tr("Manuell gepflegt, nicht überschrieben"))));
                continue;
            }
            String query;
            ResolvedQuery resolved;
            try {
                resolved = preparation.resolve(b);
                query = resolved.sql();
            } catch (ConfigException e) {
                results.put(i, new BindingResult(b.shape(), b.type(), BindingStatus.ERROR, numbers, b.source(), null,
                        null, elapsed(start), e.problems()));
                continue;
            }
            List<XSLFSlide> slides = slidesOf(targets);
            if (slides.isEmpty()) {
                results.put(i, new BindingResult(b.shape(), b.type(), BindingStatus.ERROR, numbers, resolved.source(),
                        query, null, elapsed(start), List.of(targets.isEmpty() ? notFound(b.shape())
                        : tr("Shape liegt auf keiner Folie (sondern im Folienmaster, einem Layout oder den Notizen)"))));
                continue;
            }
            QueryResult result;
            try {
                result = preparation.run(resolved, parameters);
            } catch (QueryException e) {
                results.put(i, new BindingResult(b.shape(), b.type(), BindingStatus.ERROR, numbers, resolved.source(),
                        query, null, elapsed(start), List.of(tr("Abfrage fehlgeschlagen: %s", e.getMessage()))));
                continue;
            }
            List<String> messages = new ArrayList<>();
            for (var slide : slides) {
                int number = show.getSlides().indexOf(slide) + 1;
                if (result.isEmpty()) {
                    removals.add(slide);
                    messages.add(tr("Folie %d entfernt: Abfrage lieferte keine Zeilen", number));
                    continue;
                }
                slideParameters.put(slide, rowParameters(parameters, result, 0));
                int position = show.getSlides().indexOf(slide);
                for (int r = 1; r < result.rowCount(); r++) {
                    var copy = SlideCopies.copy(show, slide);
                    show.setSlideOrder(copy, position + r);
                    slideParameters.put(copy, rowParameters(parameters, result, r));
                }
                messages.add(result.rowCount() == 1 ? tr("Folie %d: 1 Zeile, keine Kopie", number)
                        : tr("Folie %d: %d Folien, eine je Zeile", number, result.rowCount()));
            }
            results.put(i, new BindingResult(b.shape(), b.type(), BindingStatus.OK, numbers, resolved.source(), query,
                    result.rowCount(), elapsed(start), messages, List.of(), result.sha256()));
        }
        return results;
    }

    /**
     * Table bindings with {@code rowsPerSlide}: the query runs once; if the result does not fit on one slide,
     * the slide is copied directly after it as often as pages are needed. Every slide gets the parameters
     * {@code page} and {@code pages} and its row slice (in {@link #pages}).
     *
     * @return report entry for bindings whose query already failed here (index in the binding list)
     */
    private Map<Integer, BindingResult> expandPages(Preparation preparation) {
        Map<String, Object> parameters = preparation.parameters();
        Map<Integer, BindingResult> failed = new LinkedHashMap<>();
        List<BindingConfig> bindings = presentation.config().bindings();
        for (int i = 0; i < bindings.size(); i++) {
            BindingConfig b = bindings.get(i);
            if (b.type() != BindingType.TABLE || b.rowsPerSlide() == null || b.rowsPerSlide() < 1 || b.manual()
                    || !b.hasQuery()) {
                continue;
            }
            long start = System.nanoTime();
            List<XSLFSlide> slides = slidesOf(index.find(b.shape()));
            if (slides.isEmpty()) {
                continue; // error message as for any other binding in the normal run
            }
            String query;
            QueryResult result;
            ResolvedQuery resolved;
            try {
                resolved = preparation.resolve(b);
                query = resolved.sql();
            } catch (ConfigException e) {
                failed.put(i, new BindingResult(b.shape(), b.type(), BindingStatus.ERROR, List.of(), b.source(), null,
                        null, elapsed(start), e.problems()));
                continue;
            }
            Map<XSLFSlide, QueryResult> perSlide = new IdentityHashMap<>();
            for (var slide : slides) {
                Map<String, Object> base = slideParameters.getOrDefault(slide, parameters);
                try {
                    result = preparation.run(resolved, base);
                } catch (QueryException e) {
                    failed.put(i, new BindingResult(b.shape(), b.type(), BindingStatus.ERROR,
                            List.of(show.getSlides().indexOf(slide) + 1), resolved.source(), query, null,
                            elapsed(start), List.of(tr("Abfrage fehlgeschlagen: %s", e.getMessage()))));
                    break;
                }
                int size = b.rowsPerSlide();
                int count = Math.max(1, (result.rowCount() + size - 1) / size);
                int position = show.getSlides().indexOf(slide);
                List<XSLFSlide> pageSlides = new ArrayList<>(List.of(slide));
                for (int p = 1; p < count; p++) {
                    var copy = SlideCopies.copy(show, slide);
                    show.setSlideOrder(copy, position + p);
                    pageSlides.add(copy);
                }
                for (int p = 0; p < count; p++) {
                    Map<String, Object> pageParameters = new LinkedHashMap<>(base);
                    pageParameters.put("seite", p + 1);
                    pageParameters.put("seiten", count);
                    pageParameters.put("page", p + 1);
                    pageParameters.put("pages", count);
                    slideParameters.put(pageSlides.get(p), pageParameters);
                    perSlide.put(pageSlides.get(p), new QueryResult(result.columns(), result.rows()
                            .subList(Math.min(p * size, result.rowCount()),
                                    Math.min((p + 1) * size, result.rowCount()))));
                }
            }
            if (!failed.containsKey(i)) {
                pages.put(i, perSlide);
            }
        }
        return failed;
    }

    private static List<XSLFSlide> slidesOf(List<NamedShape> targets) {
        List<XSLFSlide> slides = new ArrayList<>();
        for (NamedShape t : targets) {
            if (t.shape().getSheet() instanceof XSLFSlide s && !slides.contains(s)) {
                slides.add(s);
            }
        }
        return slides;
    }

    /** Run parameters plus the columns of a row (name as in the query and in lower case). */
    private static Map<String, Object> rowParameters(Map<String, Object> parameters, QueryResult result, int row) {
        Map<String, Object> merged = new LinkedHashMap<>();
        for (int c = 0; c < result.columns().size(); c++) {
            Object value = result.rows().get(row).get(c);
            String column = result.columns().get(c);
            merged.put(column, value);
            merged.put(column.toLowerCase(Locale.ROOT), value);
        }
        merged.putAll(parameters);
        return merged;
    }

    // --- per binding ---------------------------------------------------------------------------

    @Override
    public Map<String, Object> parameters(NamedShape target, Map<String, Object> base) {
        return target.shape().getSheet() instanceof XSLFSlide s ? slideParameters.getOrDefault(s, base) : base;
    }

    @Override
    public QueryResult preset(int bindingIndex, NamedShape target) {
        Map<XSLFSlide, QueryResult> perSlide = pages.get(bindingIndex);
        return perSlide != null && target.shape().getSheet() instanceof XSLFSlide s ? perSlide.get(s) : null;
    }

    /** Slide numbers; shapes in slide masters and layouts have number 0 and appear without a slide. */
    @Override
    public List<Integer> locations(List<NamedShape> targets) {
        return targets.stream().map(NamedShape::slideNumber).filter(n -> n > 0).distinct().toList();
    }

    /** Backs up the XML of the shapes and, for charts, the chart part. */
    @Override
    public List<Runnable> snapshot(List<NamedShape> targets) {
        List<Runnable> restore = new ArrayList<>();
        for (NamedShape target : targets) {
            XmlObject xml = target.shape().getXmlObject();
            XmlObject copy = xml.copy();
            restore.add(() -> xml.set(copy));
            if (target.shape() instanceof XSLFGraphicFrame frame && frame.hasChart()) {
                XmlObject chartXml = frame.getChart().getCTChartSpace();
                XmlObject chartCopy = chartXml.copy();
                restore.add(() -> chartXml.set(chartCopy));
            }
        }
        return restore;
    }

    @Override
    public boolean altText(NamedShape target, String text) {
        var props = TextXml.cNvPr(target.shape());
        if (props == null) {
            return false;
        }
        props.setDescr(text);
        return true;
    }

    @Override
    public String notFound(String shape) {
        String hint = index.all().keySet().stream()
                .filter(n -> n.equalsIgnoreCase(shape) || n.strip().equals(shape.strip()))
                .findFirst()
                .map(n -> tr("; gemeint ist vielleicht '%s'", n))
                .orElse("");
        return tr("Shape '%s' nicht in der Vorlage gefunden", shape) + hint;
    }

    @Override
    public void collect(BindingReport report) {
        removals.addAll(report.removedSlides());
        moves.addAll(report.moves());
    }

    // --- after filling -------------------------------------------------------------------------

    @Override
    public void finish() throws RunException {
        if (!removals.isEmpty() && removals.stream().distinct().count() >= show.getSlides().size()) {
            throw new RunException(List.of(tr("Folien-Bindings würden alle Folien entfernen; es wurde nichts"
                    + " geschrieben (liegt das Shape eines slide-Bindings auf jeder Folie?)")));
        }
        removeSlides();
        moveSlides();
        appendSlides();
        SlideCopies.refreshSlideNumbers(show);
    }

    /** Removes the slides marked by slide bindings (from the end, so the positions stay right). */
    private void removeSlides() {
        List<Integer> positions = new ArrayList<>();
        for (var slide : removals) {
            int position = show.getSlides().indexOf(slide);
            if (position >= 0 && !positions.contains(position)) {
                positions.add(position);
            }
        }
        positions.sort(Comparator.reverseOrder());
        positions.forEach(show::removeSlide);
    }

    /** Moves slides to the desired position (slide binding {@code move}), in binding order. */
    private void moveSlides() {
        for (BindingReport.SlideMove move : moves) {
            if (show.getSlides().contains(move.slide())) {
                show.setSlideOrder(move.slide(), Math.min(move.position(), show.getSlides().size()) - 1);
            }
        }
    }

    /** Appends slides from other files ({@code append}). */
    private void appendSlides() throws RunException {
        for (AppendConfig a : presentation.config().append()) {
            Path file = presentation.baseDir().resolve(a.file().strip()).normalize();
            try (XMLSlideShow other = new XMLSlideShow(Files.newInputStream(file))) {
                List<Integer> selection;
                try {
                    selection = a.selection(other.getSlides().size());
                } catch (IllegalArgumentException e) {
                    throw new RunException(List.of("'append' " + a.file() + ": " + e.getMessage()));
                }
                for (int number : selection) {
                    SlideCopies.append(show, other.getSlides().get(number - 1));
                }
            } catch (IOException | RuntimeException e) {
                throw new RunException(List.of(tr("Folien aus %s nicht angehängt: %s", file, e.getMessage())));
            }
        }
    }

    private static long elapsed(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }
}
