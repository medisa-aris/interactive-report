package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.select.Select;
import java.util.ArrayList;
import java.util.List;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.model.Aggregate;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.ColumnType;

/** Actions &gt; Data &gt; Aggregate. */
public class AggregateDialog extends ReportDialog {
    private final Select<Aggregate> existing;
    private final Select<AggregateFunction> function;
    private final ComboBox<ColumnInfo> column;

    public AggregateDialog(ReportContext ctx) {
        super(ctx, "dialog.aggregate");
        existing = Ui.select(ctx.t("aggregation"), ctx.state().aggregates(),
                a -> ctx.messages().measure(a.function(), ctx.label(a.column())));
        existing.setEmptySelectionAllowed(true);
        existing.setEmptySelectionCaption(ctx.t("aggregation.new"));
        existing.setItemLabelGenerator(a -> a == null ? ctx.t("aggregation.new")
                : ctx.messages().measure(a.function(), ctx.label(a.column())));
        function = Ui.select(ctx.t("function"), List.of(AggregateFunction.values()), ctx.messages()::function);
        column = Ui.columnBox(ctx.t("column"), ctx.columns());
        function.addValueChangeListener(e -> {
            String before = Ui.id(column);
            column.setItems(ctx.columns().stream().filter(c -> function.getValue().supports(c.type())).toList());
            Ui.select(column, before);
        });
        function.setValue(AggregateFunction.SUM);
        column.setValue(ctx.columns().stream().filter(c -> c.type() == ColumnType.NUMBER
                && ctx.state().columns().contains(c.id())).findFirst().orElse(null));
        Button delete = deleteButton(() -> save(null));
        delete.setVisible(false);
        existing.addValueChangeListener(e -> {
            Aggregate a = e.getValue();
            delete.setVisible(a != null);
            if (a != null) {
                function.setValue(a.function());
                Ui.select(column, a.column());
            }
        });
        content(Ui.div("ir-form", existing, Ui.div("ir-columns", function, column)));
        setWidth("480px");
    }

    private void save(Aggregate replacement) {
        ctx.change(s -> {
            List<Aggregate> list = new ArrayList<>(s.aggregates());
            int i = list.indexOf(existing.getValue());
            if (i >= 0) {
                list.remove(i);
            }
            if (replacement != null && !list.contains(replacement)) {
                list.add(i < 0 ? list.size() : i, replacement);
            }
            return s.withAggregates(list);
        });
    }

    @Override
    protected void apply() {
        save(new Aggregate(function.getValue(), required(Ui.id(column), ctx.t("error.column"))));
    }
}
