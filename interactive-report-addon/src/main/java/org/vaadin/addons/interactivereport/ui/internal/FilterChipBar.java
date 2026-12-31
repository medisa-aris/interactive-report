package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import java.util.function.Consumer;
import org.vaadin.addons.interactivereport.model.ControlBreak;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.Highlight;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.model.ViewMode;
import org.vaadin.addons.interactivereport.store.SavedReport;

/** One chip per filter, highlight, break and view: switch it off, click to edit, or remove it. */
public class FilterChipBar extends Composite<Div> {
    private final transient ReportContext ctx;
    private boolean collapsed;

    public FilterChipBar(ReportContext ctx) {
        this.ctx = ctx;
        getContent().addClassName("ir-chips");
    }

    /**
     * @param saved       the open saved report, or null
     * @param editSaved   opens the dialog to rename it
     * @param closeSaved  returns to the primary report
     */
    public void refresh(SavedReport saved, Runnable editSaved, Runnable closeSaved) {
        Div bar = getContent();
        bar.removeAll();
        Div chips = Ui.div("ir-chip-list");
        ReportState s = ctx.state();
        if (saved != null && saved.kind() != SavedReport.Kind.PRIMARY) {
            chips.add(chip("saved", VaadinIcon.BOOKMARK, ctx.t(saved.kind() == SavedReport.Kind.ALTERNATIVE
                    ? "chip.alternative" : "chip.saved", saved.name()), null, null, editSaved, closeSaved));
        }
        if (s.view() == ViewMode.CHART) {
            chips.add(chip("view", VaadinIcon.BAR_CHART, ctx.t("chip.chart"), null, null,
                    () -> new ChartDialog(ctx).open(), () -> ctx.tryChange(x -> x.withChart(null))));
        }
        if (s.view() == ViewMode.GROUP_BY) {
            chips.add(chip("view", VaadinIcon.LIST_OL, ctx.t("chip.groupBy"), null, null,
                    () -> new GroupByDialog(ctx).open(), () -> ctx.tryChange(x -> x.withGroupBy(null))));
        }
        if (s.view() == ViewMode.PIVOT) {
            chips.add(chip("view", VaadinIcon.GRID_BIG, ctx.t("chip.pivot"), null, null,
                    () -> new PivotDialog(ctx).open(), () -> ctx.tryChange(x -> x.withPivot(null))));
        }
        if (s.flashbackMinutes() != null) {
            chips.add(chip("flashback", VaadinIcon.TIME_BACKWARD, ctx.t("chip.flashback", s.flashbackMinutes()), null,
                    null, () -> new FlashbackDialog(ctx).open(), () -> ctx.tryChange(x -> x.withFlashback(null))));
        }
        for (Filter f : s.filters()) {
            chips.add(chip("filter", VaadinIcon.FILTER, describe(f), f.enabled(),
                    on -> ctx.tryChange(x -> x.putFilter(f.withEnabled(on))),
                    f.kind() == Filter.Kind.SEARCH ? null : () -> new FilterDialog(ctx, f).open(),
                    () -> ctx.tryChange(x -> x.removeFilter(f.id()))));
        }
        if (s.view() == ViewMode.REPORT) {
            for (ControlBreak b : s.breaks()) {
                chips.add(chip("break", VaadinIcon.INDENT, ctx.label(b.column()), b.enabled(),
                        on -> ctx.tryChange(x -> x.withBreaks(x.breaks().stream().map(y -> y.column()
                                .equals(b.column()) ? new ControlBreak(y.column(), on) : y).toList())),
                        () -> new BreakDialog(ctx).open(), () -> ctx.tryChange(x -> x.withBreaks(x.breaks().stream()
                                .filter(y -> !y.column().equals(b.column())).toList()))));
            }
            for (Highlight h : s.highlights()) {
                Component chip = chip("highlight", VaadinIcon.STAR, h.name(), h.enabled(),
                        on -> ctx.tryChange(x -> x.putHighlight(h.withEnabled(on))),
                        () -> new HighlightDialog(ctx, h).open(), () -> ctx.tryChange(x -> x.removeHighlight(h.id())));
                if (h.background() != null) {
                    chip.getStyle().setBackgroundColor(h.background());
                }
                if (h.color() != null) {
                    chip.getStyle().setColor(h.color());
                }
                chips.add(chip);
            }
        }
        int count = chips.getComponentCount();
        bar.setVisible(count > 0);
        if (count == 0) {
            return;
        }
        Button toggle = Ui.iconButton(collapsed ? VaadinIcon.CARET_RIGHT : VaadinIcon.CARET_DOWN,
                ctx.t("chips.toggle"), () -> {
                    collapsed = !collapsed;
                    refresh(saved, editSaved, closeSaved);
                });
        toggle.getElement().setAttribute("aria-expanded", String.valueOf(!collapsed));
        bar.add(toggle, collapsed ? Ui.div("ir-chip-list", new com.vaadin.flow.component.html.Span(
                ctx.t("chips.count", count))) : chips);
    }

    private String describe(Filter f) {
        return switch (f.kind()) {
            case COLUMN -> ctx.messages().condition(f.condition(), ctx.label(f.condition().column()));
            case ROW -> f.name() == null ? f.text() : f.name();
            case SEARCH -> ctx.t("chip.search", f.text());
        };
    }

    private Component chip(String type, VaadinIcon icon, String text, Boolean enabled, Consumer<Boolean> toggle,
            Runnable edit, Runnable remove) {
        Div chip = Ui.div("ir-chip");
        chip.addClassName("ir-chip-" + type);
        if (enabled != null) {
            Checkbox box = new Checkbox(enabled, e -> toggle.accept(e.getValue()));
            box.setAriaLabel(ctx.t("chip.enable", text));
            chip.add(box);
        }
        Icon badge = new Icon(icon);
        badge.addClassName("ir-chip-icon");
        chip.add(badge);
        if (edit == null) {
            chip.add(new com.vaadin.flow.component.html.Span(text));
        } else {
            Button label = new Button(text, e -> edit.run());
            label.addThemeVariants(ButtonVariant.TERTIARY);
            chip.add(label);
        }
        chip.add(Ui.iconButton(VaadinIcon.CLOSE_SMALL, ctx.t("chip.remove", text), remove));
        return chip;
    }
}
