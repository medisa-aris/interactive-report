package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.TextField;
import java.util.ArrayList;
import java.util.List;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.engine.ValueFormatter;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.Measure;

/** The functions of a group by or pivot: function, column, label, format and total. */
class MeasureRows extends Composite<Div> {
    private static final int MAX = 12;
    private final transient ReportContext ctx;
    private final Div list = Ui.div("ir-rows");
    private final transient List<Row> rows = new ArrayList<>();

    private record Row(Div layout, Select<AggregateFunction> function, ComboBox<ColumnInfo> column, TextField label,
            FormatField format, Checkbox total) {
    }

    MeasureRows(ReportContext ctx, List<Measure> measures) {
        this.ctx = ctx;
        Button add = new Button(ctx.t("function.add"), e -> addRow(null));
        getContent().add(list, add);
        measures.forEach(this::addRow);
        if (measures.isEmpty()) {
            addRow(null);
        }
    }

    private void addRow(Measure m) {
        if (rows.size() == MAX) {
            return;
        }
        Select<AggregateFunction> function = Ui.select(ctx.t("function"), List.of(AggregateFunction.values()),
                ctx.messages()::function);
        ComboBox<ColumnInfo> column = Ui.columnBox(ctx.t("column"), ctx.columns());
        column.setClearButtonVisible(true);
        TextField label = new TextField(ctx.t("label"));
        FormatField format = new FormatField(ctx);
        Checkbox total = new Checkbox(ctx.t("function.total"));
        function.addValueChangeListener(e -> {
            String before = Ui.id(column);
            column.setItems(ctx.columns().stream().filter(c -> function.getValue().supports(c.type())).toList());
            Ui.select(column, before);
        });
        function.setValue(m == null ? AggregateFunction.SUM : m.function());
        Ui.select(column, m == null ? null : m.column());
        label.setValue(m == null ? "" : m.label());
        format.setValue(m == null ? null : m.format());
        total.setValue(m != null && m.total());
        column.addValueChangeListener(e -> suggest(label, function, column));
        function.addValueChangeListener(e -> suggest(label, function, column));
        Div layout = Ui.div("ir-measure", function, column, label, format, total);
        Row row = new Row(layout, function, column, label, format, total);
        layout.add(Ui.iconButton(VaadinIcon.TRASH, ctx.t("delete"), () -> {
            rows.remove(row);
            list.remove(layout);
        }));
        rows.add(row);
        list.add(layout);
    }

    private void suggest(TextField label, Select<AggregateFunction> function, ComboBox<ColumnInfo> column) {
        label.setPlaceholder(column.getValue() == null ? ""
                : ctx.messages().measure(function.getValue(), column.getValue().label()));
    }

    List<Measure> read() {
        List<Measure> result = new ArrayList<>();
        for (Row r : rows) {
            AggregateFunction f = r.function().getValue();
            ColumnInfo c = r.column().getValue();
            if (c == null && f.base() != AggregateFunction.COUNT) {
                if (rows.size() > 1) {
                    continue;
                }
                throw new ReportException(ctx.t("error.function"));
            }
            String label = Ui.blankToNull(r.label().getValue());
            String mask = Ui.blankToNull(r.format().getValue());
            if (mask != null) {
                ValueFormatter.check(f.resultType(c == null ? null : c.type()), mask);
            }
            result.add(new Measure(f, c == null ? null : c.id(),
                    label != null ? label : ctx.messages().measure(f, c == null ? null : c.label()), mask,
                    r.total().getValue()));
        }
        if (result.isEmpty()) {
            throw new ReportException(ctx.t("error.function"));
        }
        return result;
    }
}
