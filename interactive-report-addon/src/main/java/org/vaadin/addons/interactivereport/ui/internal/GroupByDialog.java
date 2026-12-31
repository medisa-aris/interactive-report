package org.vaadin.addons.interactivereport.ui.internal;

import java.util.List;
import org.vaadin.addons.interactivereport.model.GroupBy;
import org.vaadin.addons.interactivereport.model.Measure;
import org.vaadin.addons.interactivereport.model.Sort;
import org.vaadin.addons.interactivereport.model.ViewMode;

/** Actions &gt; Group By. */
public class GroupByDialog extends ReportDialog {
    private final ColumnRows columns;
    private final MeasureRows measures;

    public GroupByDialog(ReportContext ctx) {
        super(ctx, "dialog.groupBy");
        GroupBy g = ctx.state().groupBy();
        columns = new ColumnRows(ctx, ctx.t("groupBy.column"), ctx.t("groupBy.add"), g == null ? List.of() : g.columns());
        measures = new MeasureRows(ctx, g == null ? List.of() : g.measures());
        content(Ui.div("ir-form", columns, measures));
        if (g != null) {
            deleteButton(() -> ctx.change(s -> s.withGroupBy(null)));
        }
        setWidth("860px");
    }

    @Override
    protected void apply() {
        List<String> keys = columns.read();
        List<Measure> list = measures.read();
        ctx.change(s -> {
            List<Sort> sorts = s.groupBy() == null ? List.of() : s.groupBy().sorts().stream()
                    .filter(x -> x.column().startsWith("#")
                            ? Integer.parseInt(x.column().substring(1)) < list.size() : keys.contains(x.column()))
                    .toList();
            return s.withGroupBy(new GroupBy(keys, list, sorts)).withView(ViewMode.GROUP_BY);
        });
    }
}
