package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.HasLabel;
import com.vaadin.flow.component.HasSize;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.textfield.TextField;
import java.util.LinkedHashMap;
import java.util.Map;
import org.vaadin.addons.interactivereport.edit.EditSession;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.model.ReportRow;

/** One row of an interactive grid as a form, including the columns that the grid does not show. */
public class RowDialog extends ReportDialog {
    private final transient GridEditing editing;
    private final transient ReportRow row;
    private final transient Map<String, Object> entered = new LinkedHashMap<>();
    private final transient Map<String, Component> fields = new LinkedHashMap<>();

    public RowDialog(ReportContext ctx, GridEditing editing, ReportRow row) {
        super(ctx, "grid.singleRow");
        this.editing = editing;
        this.row = row;
        EditSession session = editing.session();
        FormLayout form = new FormLayout();
        form.setAutoResponsive(true);
        form.setAutoRows(true);
        form.setMaxColumns(2);
        form.setExpandColumns(true);
        form.setExpandFields(true);
        for (ColumnInfo c : ctx.columns()) {
            Component field;
            if (editing.active() && !c.computed() && session.canEdit(row, c.id())) {
                field = CellFields.create(ctx, c, editing.editor(c.id()), session.value(row, c.id()),
                        v -> entered.put(c.id(), v));
                CellFields.error(field, session.error(row, c.id()));
                fields.put(c.id(), field);
            } else {
                TextField text = new TextField();
                text.setReadOnly(true);
                text.setValue(editing.text(row, c));
                field = text;
            }
            ((HasLabel) field).setLabel(c.label());
            if (field instanceof HasSize s) {
                s.setWidthFull();
            }
            form.add(field);
        }
        content(form);
        setWidth("720px");
        applyButton.setVisible(!fields.isEmpty());
        if (fields.isEmpty()) {
            cancelButton.setText(ctx.t("close"));
        }
    }

    @Override
    protected void apply() {
        EditSession session = editing.session();
        entered.forEach((column, value) -> session.set(row, column, value));
        // A new row is checked as a whole when it is saved; here only what was entered.
        boolean bad = false;
        for (Map.Entry<String, Component> f : fields.entrySet()) {
            String error = session.error(row, f.getKey());
            CellFields.error(f.getValue(), error);
            bad |= error != null;
        }
        editing.refresh(false);
        if (bad) {
            throw new ReportException(ctx.t("grid.fix", 1));
        }
    }
}
