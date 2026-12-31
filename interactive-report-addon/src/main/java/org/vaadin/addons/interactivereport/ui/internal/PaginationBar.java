package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import java.util.function.LongConsumer;

/** "16 - 30 of 500" with buttons for the previous and next page. */
public class PaginationBar extends Composite<Div> {
    private final transient ReportContext ctx;
    private final transient LongConsumer go;

    public PaginationBar(ReportContext ctx, LongConsumer go) {
        this.ctx = ctx;
        this.go = go;
        getContent().addClassNames("ir-pagination", "ir-pager");
    }

    /** @param total number of rows, or -1 when it was not counted */
    public void show(long offset, int rows, boolean hasNext, long total) {
        getContent().removeAll();
        if (rows == 0) {
            return;
        }
        int size = ctx.state().rowsPerPage();
        Button previous = Ui.iconButton(VaadinIcon.ANGLE_LEFT, ctx.t("page.previous"),
                () -> go.accept(Math.max(0, offset - size)));
        Button next = Ui.iconButton(VaadinIcon.ANGLE_RIGHT, ctx.t("page.next"), () -> go.accept(offset + size));
        previous.setEnabled(offset > 0);
        next.setEnabled(hasNext);
        getContent().add(previous, new Span(total < 0 ? ctx.t("page.range", offset + 1, offset + rows)
                : ctx.t("page.rangeOf", offset + 1, offset + rows, total)), next);
    }

    public void clear() {
        getContent().removeAll();
    }
}
