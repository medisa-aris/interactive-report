package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.HasLabel;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.html.Div;
import java.util.List;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.model.ReportRow;

/** Actions &gt; Selection &gt; Fill: puts one value in a column of all selected rows. */
public class FillDialog extends ReportDialog {
    private final transient GridEditing editing;
    private final transient List<ReportRow> rows;
    private final ComboBox<ColumnInfo> column;
    private transient Object value;

    public FillDialog(ReportContext ctx, GridEditing editing, List<ReportRow> rows) {
        super(ctx, "grid.fill");
        this.editing = editing;
        this.rows = rows;
        Div place = Ui.div("ir-fill");
        column = Ui.columnBox(ctx.t("column"), editing.editable(rows));
        column.addValueChangeListener(e -> {
            place.removeAll();
            value = null;
            ColumnInfo c = e.getValue();
            if (c != null) {
                Component field = CellFields.create(ctx, c, editing.editor(c.id()), null, v -> value = v);
                ((HasLabel) field).setLabel(ctx.t("value"));
                place.add(field);
            }
        });
        content(Ui.div("ir-condition", column, place));
        setWidth("520px");
    }

    @Override
    protected void apply() {
        required(column.getValue(), ctx.t("error.column"));
        editing.fill(rows, column.getValue().id(), value);
    }
}
