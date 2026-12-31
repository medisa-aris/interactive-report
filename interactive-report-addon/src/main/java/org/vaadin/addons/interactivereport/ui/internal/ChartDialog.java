package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.radiobutton.RadioButtonGroup;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.TextField;
import java.util.List;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.ChartSpec;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.ViewMode;

/** Actions &gt; Chart. */
public class ChartDialog extends ReportDialog {
    private final RadioButtonGroup<ChartSpec.Type> type = new RadioButtonGroup<>();
    private final ComboBox<ColumnInfo> label;
    private final TextField labelTitle;
    private final ComboBox<ColumnInfo> value;
    private final TextField valueTitle;
    private final Select<AggregateFunction> function;
    private final Select<Boolean> horizontal;
    private final Select<ChartSpec.Order> order;

    public ChartDialog(ReportContext ctx) {
        super(ctx, "dialog.chart");
        type.setLabel(ctx.t("chart.type"));
        type.setItems(ChartSpec.Type.values());
        type.setItemLabelGenerator(t -> ctx.t("chart." + t));
        label = Ui.columnBox(ctx.t("label"), ctx.columns());
        labelTitle = new TextField(ctx.t("chart.labelTitle"));
        value = Ui.columnBox(ctx.t("value"), ctx.columns());
        value.setClearButtonVisible(true);
        valueTitle = new TextField(ctx.t("chart.valueTitle"));
        function = Ui.select(ctx.t("function"), List.of(AggregateFunction.values()), ctx.messages()::function);
        function.setEmptySelectionAllowed(true);
        function.setItemLabelGenerator(f -> f == null ? ctx.t("chart.everyRow") : ctx.messages().function(f));
        function.setEmptySelectionCaption(ctx.t("chart.everyRow"));
        horizontal = Ui.select(ctx.t("chart.orientation"), List.of(false, true),
                h -> ctx.t(h ? "chart.horizontal" : "chart.vertical"));
        order = Ui.select(ctx.t("sort"), List.of(ChartSpec.Order.values()), o -> ctx.t("order." + o));
        type.addValueChangeListener(e -> horizontal.setVisible(e.getValue() == ChartSpec.Type.BAR));

        ChartSpec c = ctx.state().chart();
        type.setValue(c == null ? ChartSpec.Type.BAR : c.type());
        horizontal.setValue(c == null || c.horizontal());
        order.setValue(c == null || c.order() == null ? ChartSpec.Order.DEFAULT : c.order());
        function.setValue(c == null ? AggregateFunction.SUM : c.function());
        if (c != null) {
            Ui.select(label, c.label());
            Ui.select(value, c.value());
            labelTitle.setValue(c.labelTitle() == null ? "" : c.labelTitle());
            valueTitle.setValue(c.valueTitle() == null ? "" : c.valueTitle());
            deleteButton(() -> ctx.change(s -> s.withChart(null)));
        } else {
            List<ColumnInfo> shown = ctx.engine().displayed(ctx.state());
            label.setValue(shown.stream().filter(x -> x.type() == ColumnType.TEXT).findFirst().orElse(null));
            value.setValue(shown.stream().filter(x -> x.type() == ColumnType.NUMBER)
                    .filter(x -> !x.id().equalsIgnoreCase("id")).findFirst().orElse(null));
        }
        content(Ui.div("ir-form", type, Ui.div("ir-columns", label, labelTitle, value, valueTitle, function, order,
                horizontal)));
        setWidth("560px");
    }

    @Override
    protected void apply() {
        String l = required(Ui.id(label), ctx.t("error.label.column"));
        AggregateFunction f = function.getValue();
        String v = f == AggregateFunction.COUNT ? Ui.id(value)
                : required(Ui.id(value), ctx.t("error.value.column"));
        if (f == null && value.getValue().type() != ColumnType.NUMBER) {
            throw new org.vaadin.addons.interactivereport.engine.ReportException(ctx.t("error.number.column"));
        }
        ctx.change(s -> s.withChart(new ChartSpec(type.getValue(), l, Ui.blankToNull(labelTitle.getValue()), v,
                Ui.blankToNull(valueTitle.getValue()), f, order.getValue(), horizontal.getValue()))
                .withView(ViewMode.CHART));
    }
}
