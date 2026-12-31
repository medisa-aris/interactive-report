package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.DescriptionList;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import java.util.List;
import java.util.function.LongConsumer;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.ValueFormatter;
import org.vaadin.addons.interactivereport.model.ReportRow;

/** All columns of one row, with previous and next. */
public class SingleRowView extends Composite<Div> {

    /** @param go called with the position of the row to show, or -1 to return to the report */
    public SingleRowView(ReportContext ctx, long index, long count, LongConsumer go) {
        ValueFormatter formatter = ctx.formatter();
        Button back = new Button(ctx.t("row.back"), new Icon(VaadinIcon.ANGLE_LEFT), e -> go.accept(-1));
        Button previous = Ui.iconButton(VaadinIcon.ANGLE_LEFT, ctx.t("row.previous"), () -> go.accept(index - 1));
        Button next = Ui.iconButton(VaadinIcon.ANGLE_RIGHT, ctx.t("row.next"), () -> go.accept(index + 1));
        previous.setEnabled(index > 0);
        next.setEnabled(index + 1 < count);
        DescriptionList list = new DescriptionList();
        List<ReportRow> rows = ctx.engine().fetch(ctx.state(), index, 1);
        if (!rows.isEmpty()) {
            for (ColumnInfo c : ctx.columns()) {
                Object v = rows.getFirst().get(c.id());
                list.add(new DescriptionList.Term(c.label()), new DescriptionList.Description(
                        v instanceof Boolean ? ctx.t("value." + v) : formatter.format(v, c.format())));
            }
        }
        getContent().addClassName("ir-single-row");
        getContent().add(Ui.div("ir-single-row-bar", back,
                Ui.div("ir-pager", previous, new Span(ctx.t("row.position", index + 1, count)), next)), list);
    }
}
