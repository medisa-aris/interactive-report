package org.vaadin.addons.interactivereport.ui.internal;

import java.util.List;

/** Actions &gt; Columns. */
public class ColumnsDialog extends ReportDialog {
    private final ColumnShuttle shuttle;

    public ColumnsDialog(ReportContext ctx) {
        super(ctx, "dialog.columns");
        shuttle = new ColumnShuttle(ctx);
        content(shuttle);
        setWidth("640px");
    }

    @Override
    protected void apply() {
        List<String> columns = shuttle.getValue();
        if (columns.isEmpty()) {
            throw new org.vaadin.addons.interactivereport.engine.ReportException(ctx.t("error.noColumns"));
        }
        ctx.change(s -> s.withColumns(columns));
    }
}
