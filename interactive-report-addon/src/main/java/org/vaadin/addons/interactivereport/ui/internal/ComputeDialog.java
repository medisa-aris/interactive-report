package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.TextField;
import java.util.List;
import java.util.stream.Collectors;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.ValueFormatter;
import org.vaadin.addons.interactivereport.model.Computation;
import org.vaadin.addons.interactivereport.model.ReportState;

/** Actions &gt; Data &gt; Compute. */
public class ComputeDialog extends ReportDialog {
    private final Select<Computation> existing;
    private final TextField label;
    private final FormatField format;
    private final ExpressionField expression;

    public ComputeDialog(ReportContext ctx) {
        super(ctx, "dialog.compute");
        existing = Ui.select(ctx.t("computation"), ctx.state().computations(), Computation::label);
        existing.setEmptySelectionAllowed(true);
        existing.setEmptySelectionCaption(ctx.t("computation.new"));
        existing.setItemLabelGenerator(c -> c == null ? ctx.t("computation.new") : c.label());
        label = new TextField(ctx.t("column.label"));
        format = new FormatField(ctx);
        expression = new ExpressionField(ctx, ctx.t("compute.expression"), ctx.columns(), true,
                List.of("A - B", "UPPER(C)", "CASE WHEN A > B THEN 'Over budget' ELSE 'OK' END",
                        "ROUND(A / B * 100, 1)"));
        Button delete = deleteButton(() -> ctx.change(s -> s.removeComputation(existing.getValue().id())));
        delete.setVisible(false);
        existing.addValueChangeListener(e -> {
            Computation c = e.getValue();
            delete.setVisible(c != null);
            label.setValue(c == null ? "" : c.label());
            format.setValue(c == null ? null : c.format());
            expression.setValue(c == null ? "" : c.expression());
        });
        content(Ui.div("ir-form", existing, Ui.div("ir-columns", label, format), expression));
        setWidth("720px");
    }

    @Override
    protected void apply() {
        String text = required(expression.read(), ctx.t("error.expression"));
        String name = required(Ui.blankToNull(label.getValue()), ctx.t("error.label"));
        String mask = Ui.blankToNull(format.getValue());
        ctx.change(s -> {
            String id = existing.getValue() != null ? existing.getValue().id() : ctx.engine().nextComputationId(s);
            ReportState next = s.putComputation(new Computation(id, name, mask, text));
            ColumnInfo info = ctx.engine().columns(next).stream()
                    .collect(Collectors.toMap(ColumnInfo::id, c -> c)).get(id);
            ValueFormatter.check(info.type(), mask);
            return next;
        });
    }
}
