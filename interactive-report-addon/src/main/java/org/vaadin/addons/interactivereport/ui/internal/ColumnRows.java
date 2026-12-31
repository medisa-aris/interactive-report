package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.html.Div;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.ReportException;

/** A growing list of column pickers. */
class ColumnRows extends Composite<Div> {
    private static final int MAX = 8;
    private final transient ReportContext ctx;
    private final String label;
    private final Div list = Ui.div("ir-rows");
    private final transient List<ComboBox<ColumnInfo>> boxes = new ArrayList<>();

    ColumnRows(ReportContext ctx, String label, String addLabel, List<String> columns) {
        this.ctx = ctx;
        this.label = label;
        getContent().add(list, new Button(addLabel, e -> addBox(null)));
        columns.forEach(this::addBox);
        if (columns.isEmpty()) {
            addBox(null);
        }
    }

    private void addBox(String id) {
        if (boxes.size() == MAX) {
            return;
        }
        ComboBox<ColumnInfo> box = Ui.columnBox(boxes.isEmpty() ? label : null, ctx.columns());
        box.setAriaLabel(label + " " + (boxes.size() + 1));
        box.setPlaceholder(ctx.t("select.column"));
        box.setClearButtonVisible(true);
        box.setWidthFull();
        Ui.select(box, id);
        boxes.add(box);
        list.add(box);
    }

    List<String> read() {
        List<String> ids = boxes.stream().map(Ui::id).filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            throw new ReportException(ctx.t("error.choose", label));
        }
        return ids;
    }
}
