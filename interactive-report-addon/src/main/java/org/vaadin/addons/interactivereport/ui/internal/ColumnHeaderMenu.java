package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.component.popover.PopoverPosition;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.ReportEngine;
import org.vaadin.addons.interactivereport.engine.ValueFormatter;
import org.vaadin.addons.interactivereport.model.ControlBreak;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.Sort;
import org.vaadin.addons.interactivereport.ui.Feature;

/** Column heading that opens a menu: sort, hide, control break, help and a list of values to filter by. */
class ColumnHeaderMenu extends Composite<Button> {
    private static final int VALUES = 500;
    private static final int VISIBLE_VALUES = 100;

    private final transient ReportContext ctx;
    private final transient ColumnInfo column;
    private final Popover popover = new Popover();

    ColumnHeaderMenu(ReportContext ctx, ColumnInfo column) {
        this.ctx = ctx;
        this.column = column;
        Button b = getContent();
        b.setText(column.label());
        b.addClassName("ir-heading");
        b.addThemeVariants(ButtonVariant.TERTIARY);
        sort().ifPresent(s -> {
            Icon icon = new Icon(s.descending() ? VaadinIcon.ARROW_DOWN : VaadinIcon.ARROW_UP);
            icon.setTooltipText(ctx.t(s.descending() ? "sort.descending" : "sort.ascending"));
            b.setIcon(icon);
            b.setIconAfterText(true);
        });
        if (ctx.has(Feature.COLUMN_MENU)) {
            popover.setTarget(b);
            popover.setPosition(PopoverPosition.BOTTOM_START);
            popover.setWidth("260px");
            popover.setAutofocus(true);
            popover.setAriaLabel(column.label());
            popover.addOpenedChangeListener(e -> {
                popover.removeAll();
                if (e.isOpened()) {
                    popover.add(menu());
                }
            });
        }
    }

    /** Grid does not drag a column whose heading has focus, so the button takes focus on click, not on press. */
    @Override
    protected void onAttach(AttachEvent event) {
        super.onAttach(event);
        getElement().executeJs("""
                this.addEventListener('mousedown', e => e.preventDefault());
                this.addEventListener('click', () => this.focus({focusVisible: false}), true);
                """);
    }

    private java.util.Optional<Sort> sort() {
        return ctx.state().sorts().stream().filter(s -> s.column().equals(column.id())).findFirst();
    }

    private Component menu() {
        Div tools = Ui.div("ir-heading-tools");
        if (ctx.has(Feature.SORT) && column.sortable()) {
            tools.add(tool(VaadinIcon.ARROW_UP, "sort.ascending",
                    sort().filter(s -> !s.descending()).isPresent(), () -> sortBy(false)),
                    tool(VaadinIcon.ARROW_DOWN, "sort.descending", sort().filter(Sort::descending).isPresent(),
                            () -> sortBy(true)));
        }
        if (ctx.has(Feature.COLUMNS) && ctx.engine().displayed(ctx.state()).size() > 1) {
            tools.add(tool(VaadinIcon.EYE_SLASH, "column.hide", false, () -> ctx.tryChange(s -> s.withColumns(
                    s.columns().stream().filter(c -> !c.equals(column.id())).toList()))));
        }
        if (ctx.has(Feature.CONTROL_BREAK)) {
            tools.add(tool(VaadinIcon.INDENT, "column.break", false, () -> ctx.tryChange(s -> {
                List<ControlBreak> breaks = new ArrayList<>(s.breaks());
                breaks.removeIf(b -> b.column().equals(column.id()));
                breaks.add(new ControlBreak(column.id(), true));
                return s.withBreaks(breaks);
            })));
        }
        if (ctx.grid() && ctx.has(Feature.AGGREGATE)) {
            tools.add(tool(VaadinIcon.PLUS_MINUS, "menu.aggregate", false, () -> new AggregateDialog(ctx).open()));
        }
        if (ctx.has(Feature.FREEZE)) {
            boolean frozen = column.id().equals(ctx.state().frozenColumn());
            tools.add(tool(VaadinIcon.LOCK, frozen ? "column.unfreeze" : "column.freeze", frozen,
                    () -> ctx.tryChange(s -> s.withFrozenColumn(frozen ? null : column.id()))));
        }
        Div menu = Ui.div("ir-heading-menu", tools);
        if (column.helpText() != null) {
            menu.add(new Paragraph(column.helpText()));
        }
        if (ctx.has(Feature.FILTER) && column.filterable()) {
            menu.add(values());
        }
        return menu;
    }

    private Button tool(VaadinIcon icon, String key, boolean active, Runnable action) {
        Button b = Ui.iconButton(icon, ctx.t(key), () -> {
            popover.close();
            action.run();
        });
        b.getElement().setAttribute("aria-pressed", String.valueOf(active));
        return b;
    }

    /** Clicking the active direction again removes the sort. */
    private void sortBy(boolean descending) {
        ctx.tryChange(s -> {
            List<Sort> sorts = new ArrayList<>(s.sorts());
            boolean same = sorts.stream()
                    .anyMatch(x -> x.column().equals(column.id()) && x.descending() == descending);
            sorts.removeIf(x -> x.column().equals(column.id()));
            if (!same) {
                sorts.addFirst(descending ? Sort.desc(column.id()) : Sort.asc(column.id()));
            }
            return s.withSorts(sorts);
        });
    }

    private Component values() {
        ValueFormatter formatter = ctx.formatter();
        List<Object> all = ctx.engine().distinctValues(ctx.state(), column.id(), VALUES);
        Div list = Ui.div("ir-items");
        TextField search = new TextField();
        search.setPlaceholder(ctx.t("column.filter"));
        search.setAriaLabel(ctx.t("column.filter"));
        search.setPrefixComponent(new Icon(VaadinIcon.SEARCH));
        search.setValueChangeMode(ValueChangeMode.LAZY);
        search.setWidthFull();
        Runnable fill = () -> {
            list.removeAll();
            String wanted = search.getValue().toLowerCase(Locale.ROOT);
            all.stream().map(v -> new Object[] {v, v == null ? ctx.t("value.empty")
                    : formatter.format(v, column.format())})
                    .filter(v -> ((String) v[1]).toLowerCase(Locale.ROOT).contains(wanted)).limit(VISIBLE_VALUES)
                    .forEach(v -> {
                        Button b = new Button((String) v[1], e -> {
                            popover.close();
                            ctx.tryChange(s -> s.addFilter(Filter.column(ReportEngine.equalTo(column.id(), v[0]))));
                        });
                        b.addThemeVariants(ButtonVariant.TERTIARY);
                        list.add(b);
                    });
            if (list.getComponentCount() == 0) {
                list.add(new Span(ctx.t("column.noValues")));
            }
        };
        search.addValueChangeListener(e -> fill.run());
        fill.run();
        return Ui.div("ir-heading-values", search, list);
    }
}
