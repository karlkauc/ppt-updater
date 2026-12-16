package com.pptupdater.core.docx;

import static com.pptupdater.core.i18n.I18n.tr;

import com.pptupdater.core.binding.Binder;
import com.pptupdater.core.binding.BindingData;
import com.pptupdater.core.binding.BindingException;
import com.pptupdater.core.binding.BindingReport;
import com.pptupdater.core.binding.ChartBinder;
import com.pptupdater.core.config.BindingConfig;
import com.pptupdater.core.format.ValueFormatter;
import com.pptupdater.core.pptx.ChartXml;
import com.pptupdater.core.pptx.ShapeIndex;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.poi.xwpf.usermodel.XWPFChart;

/**
 * Chart-Binding für Word: wie in PowerPoint (gleiches {@code mapping}, gleiche Optionen); die Daten stehen in der
 * eingebetteten Arbeitsmappe des Charts.
 */
final class DocxChartBinder implements Binder<DocxTarget> {

    private final ChartBinder charts = new ChartBinder();

    @Override
    public void apply(List<DocxTarget> targets, BindingConfig binding, BindingData data, ValueFormatter formatter,
                      BindingReport report) throws BindingException {
        List<XWPFChart> list = new ArrayList<>();
        List<String> wheres = new ArrayList<>();
        for (DocxTarget target : targets) {
            if (!(target instanceof DocxTarget.Drawn d) || d.chart() == null) {
                throw new BindingException(tr("Ziel %s ist kein Chart, sondern %s", target.location(),
                        ShapeIndex.kindLabel(target.kind())));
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
        charts.write(list, wheres, ChartBinder::workbook, binding, data, formatter, report,
                tr("%d Kategorien, %d Reihe(n) geschrieben in %d Charts"));
    }
}
