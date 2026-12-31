package org.vaadin.addons.interactivereport.ui.internal;

import java.util.List;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.model.Measure;
import org.vaadin.addons.interactivereport.model.Pivot;
import org.vaadin.addons.interactivereport.model.Sort;
import org.vaadin.addons.interactivereport.model.ViewMode;

/** Actions &gt; Pivot. */
public class PivotDialog extends ReportDialog {
    private final ColumnRows pivotColumns;
    private final ColumnRows rowColumns;
    private final MeasureRows measures;

    public PivotDialog(ReportContext ctx) {
        super(ctx, "dialog.pivot");
        Pivot p = ctx.state().pivot();
        pivotColumns = new ColumnRows(ctx, ctx.t("pivot.columns"), ctx.t("pivot.addColumn"),
                p == null ? List.of() : p.pivotColumns());
        rowColumns = new ColumnRows(ctx, ctx.t("pivot.rows"), ctx.t("pivot.addRow"),
                p == null ? List.of() : p.rowColumns());
        measures = new MeasureRows(ctx, p == null ? List.of() : p.measures());
        content(Ui.div("ir-form", pivotColumns, rowColumns, measures));
        if (p != null) {
            deleteButton(() -> ctx.change(s -> s.withPivot(null)));
        }
        setWidth("860px");
    }

    @Override
    protected void apply() {
        List<String> across = pivotColumns.read();
        List<String> down = rowColumns.read();
        if (across.stream().anyMatch(down::contains)) {
            throw new ReportException(ctx.t("error.pivotOverlap"));
        }
        List<Measure> list = measures.read();
        ctx.change(s -> {
            List<Sort> sorts = s.pivot() == null ? List.of()
                    : s.pivot().sorts().stream().filter(x -> down.contains(x.column())).toList();
            return s.withPivot(new Pivot(across, down, list, sorts)).withView(ViewMode.PIVOT);
        });
    }
}
