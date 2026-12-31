package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.select.Select;
import java.util.ArrayList;
import java.util.List;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.model.ControlBreak;

/** Actions &gt; Format &gt; Control Break. */
public class BreakDialog extends ReportDialog {
    private static final int ROWS = 6;
    private final transient List<ComboBox<ColumnInfo>> columns = new ArrayList<>();
    private final transient List<Select<Boolean>> enabled = new ArrayList<>();

    public BreakDialog(ReportContext ctx) {
        super(ctx, "dialog.break");
        List<ControlBreak> current = ctx.state().breaks();
        Div list = Ui.div("ir-rows");
        for (int i = 0; i < ROWS; i++) {
            ComboBox<ColumnInfo> column = Ui.columnBox(null, ctx.columns());
            column.setAriaLabel(ctx.t("column") + " " + (i + 1));
            column.setPlaceholder(ctx.t("select.column"));
            column.setClearButtonVisible(true);
            Select<Boolean> status = Ui.select(null, List.of(true, false), e -> ctx.t(e ? "enabled" : "disabled"));
            status.setAriaLabel(ctx.t("status"));
            status.setValue(i >= current.size() || current.get(i).enabled());
            if (i < current.size()) {
                Ui.select(column, current.get(i).column());
            }
            columns.add(column);
            enabled.add(status);
            list.add(Ui.div("ir-row", new Span(String.valueOf(i + 1)), column, status));
        }
        content(list);
        setWidth("480px");
    }

    @Override
    protected void apply() {
        List<ControlBreak> breaks = new ArrayList<>();
        for (int i = 0; i < ROWS; i++) {
            String id = Ui.id(columns.get(i));
            if (id != null && breaks.stream().noneMatch(b -> b.column().equals(id))) {
                breaks.add(new ControlBreak(id, enabled.get(i).getValue()));
            }
        }
        ctx.change(s -> s.withBreaks(breaks));
    }
}
