package com.pptupdater.core.xlsx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.binding.Binder;
import com.pptupdater.core.binding.BindingData;
import com.pptupdater.core.binding.BindingException;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.binding.ChartBinder;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ChartXml;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.poi.xssf.usermodel.XSSFChart;

/**
 * Chart-Binding für Excel: wie in PowerPoint (gleiches {@code mapping}, gleiche Optionen), nur stehen die Daten nicht
 * in einer eingebetteten Arbeitsmappe, sondern in den Zellen, auf die die Reihen des Charts verweisen. Die Daten
 * werden dort geschrieben; Zellen unterhalb des bisherigen Datenbereichs werden bei mehr Kategorien überschrieben.
 */
final class XlsxChartBinder implements Binder<XlsxTarget> {

    private final ChartBinder charts = new ChartBinder();

    @Override
    public void apply(List<XlsxTarget> targets, BindingConfig binding, BindingData data, ValueFormatter formatter,
                      BindingReport report) throws BindingException {
        List<XSSFChart> list = new ArrayList<>();
        List<String> wheres = new ArrayList<>();
        for (XlsxTarget target : targets) {
            if (!(target instanceof XlsxTarget.Drawn d) || d.chart() == null) {
                throw new BindingException(tr("Ziel %s ist kein Chart, sondern %s", target.location(),
                        com.pptupdater.core.pptx.ShapeIndex.kindLabel(target.kind())));
            }
            Set<String> unsupported = new LinkedHashSet<>(ChartXml.groups(d.chart()));
            unsupported.removeAll(ChartXml.SUPPORTED_GROUPS);
            if (!unsupported.isEmpty()) {
                throw new BindingException(tr("Charttyp %s in %s wird nicht unterstützt", unsupported,
                        target.location()));
            }
            if (ChartXml.series(d.chart()).isEmpty()) {
                throw new BindingException(tr("Chart in %s hat keine Datenreihen", target.location()));
            }
            list.add(d.chart());
            wheres.add(targets.size() > 1 ? " (" + target.location() + ")" : "");
        }
        var workbook = targets.getFirst().sheet().getWorkbook();
        charts.write(list, wheres, (chart, r, where) -> workbook, binding, data, formatter, report,
                tr("%d Kategorien, %d Reihe(n) geschrieben in %d Charts"));
    }
}
