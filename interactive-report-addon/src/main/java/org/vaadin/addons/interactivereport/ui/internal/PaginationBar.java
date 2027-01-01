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
    private final Span note = new Span();

    public PaginationBar(ReportContext ctx, LongConsumer go) {
        this.ctx = ctx;
        this.go = go;
        getContent().addClassNames("ir-pagination", "ir-pager");
        note.addClassName("ir-pagination-note");
    }

    /** @param total number of rows, or -1 when it was not counted */
    public void show(long offset, int rows, boolean hasNext, long total) {
        clear();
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
        if (!note.getText().isEmpty()) {
            getContent().add(note);
        }
    }

    /** Shows a text at the start of the bar, such as the number of selected rows. */
    public void setNote(String text) {
        note.setText(text);
        if (text.isEmpty()) {
            getContent().remove(note);
        } else if (note.getParent().isEmpty()) {
            getContent().addComponentAsFirst(note);
        }
    }

    /**
     * "1 2 3 4 5" around the current page, with first, previous, next and last.
     *
     * @param total number of rows, or -1 when it is not known yet
     */
    public void showPages(long offset, int rows, boolean hasNext, long total) {
        clear();
        if (rows == 0) {
            return;
        }
        int size = ctx.state().rowsPerPage();
        long page = offset / size;
        long last = Math.max(0, (total < 0 ? offset + rows - (hasNext ? 0 : 1) : total - 1) / size);
        Button[] moves = {
            Ui.iconButton(VaadinIcon.ANGLE_DOUBLE_LEFT, ctx.t("page.first"), () -> go.accept(0)),
            Ui.iconButton(VaadinIcon.ANGLE_LEFT, ctx.t("page.previous"), () -> go.accept((page - 1) * size)),
            Ui.iconButton(VaadinIcon.ANGLE_RIGHT, ctx.t("page.next"), () -> go.accept((page + 1) * size)),
            Ui.iconButton(VaadinIcon.ANGLE_DOUBLE_RIGHT, ctx.t("page.last"), () -> go.accept(last * size))};
        moves[0].setEnabled(page > 0);
        moves[1].setEnabled(page > 0);
        moves[2].setEnabled(page < last);
        moves[3].setEnabled(total >= 0 && page < last);
        getContent().add(moves[0], moves[1]);
        long from = Math.max(0, Math.min(page - 2, last - 4));
        for (long p = from; p <= Math.min(last, from + 4); p++) {
            long target = p;
            Button b = new Button(ctx.t("page.number", p + 1), e -> go.accept(target * size));
            b.addThemeVariants(com.vaadin.flow.component.button.ButtonVariant.TERTIARY);
            b.addClassName("ir-page");
            if (p == page) {
                b.getElement().setAttribute("aria-current", "page");
            }
            getContent().add(b);
        }
        getContent().add(moves[2], moves[3], new Span(total < 0 ? ctx.t("page.range", offset + 1, offset + rows)
                : ctx.t("page.rangeOf", offset + 1, offset + rows, total)));
    }
}
