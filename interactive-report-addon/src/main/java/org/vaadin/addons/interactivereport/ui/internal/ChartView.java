package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Paragraph;
import org.vaadin.addons.interactivereport.engine.ChartData;
import org.vaadin.addons.interactivereport.engine.ReportEngine;
import org.vaadin.addons.interactivereport.model.ChartSpec;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.ViewMode;
import org.vaadin.addons.interactivereport.ui.Feature;

/** The chart view. Clicking a point shows its rows in the report. */
public class ChartView extends Composite<Div> {

    public ChartView(ReportContext ctx) {
        getContent().addClassName("ir-chart-view");
        ChartSpec spec = ctx.state().chart();
        ChartData data = ctx.engine().chart(ctx.state(), ctx.messages().locale());
        if (data.points().isEmpty()) {
            getContent().add(new Paragraph(ctx.t("report.empty")));
            return;
        }
        getContent().add(new IrChart(ctx, spec, data, i -> {
            if (ctx.has(Feature.FILTER)) {
                ctx.tryChange(s -> s.addFilter(Filter.column(
                        ReportEngine.equalTo(spec.label(), data.points().get(i).key()))).withView(ViewMode.REPORT));
            }
        }));
        if (data.truncated()) {
            getContent().add(new Paragraph(ctx.t("table.truncated", data.points().size())));
        }
    }
}
