package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.FooterRow;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.Grid.Column;
import com.vaadin.flow.component.grid.HeaderRow;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.data.provider.DataProvider;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.data.renderer.LitRenderer;
import com.vaadin.flow.dom.Element;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.ReportEngine;
import org.vaadin.addons.interactivereport.engine.ValueFormatter;
import org.vaadin.addons.interactivereport.model.Aggregate;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.Highlight;
import org.vaadin.addons.interactivereport.model.ReportRow;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.model.Sort;

/** The report view: a Vaadin Grid with control breaks, totals and highlights as extra rows and part names. */
public class ReportGridView extends Composite<Div> {
    private static final int MAX_NATURAL_HEIGHT = 100;
    private static final String CELL = "<span class=${item.c}><small>${item.p}</small>${item.t}</span>";

    /** Developer settings of the grid. */
    public static class Options {
        /** Target of the link column; null opens the single row view. */
        public transient Function<ReportRow, String> href;
        /** Called with the row and its position. */
        public transient java.util.function.BiConsumer<ReportRow, Long> onLink;
        public boolean linkVisible = true;
        public transient Map<String, Function<ReportRow, Component>> renderers = new HashMap<>();
        /** Row menu, selection and unsaved changes of an interactive grid; null in a report. */
        public transient GridEditing editing;
    }

    private record Structure(List<ColumnInfo> columns, Map<String, Integer> widths, List<Sort> sorts,
            boolean link, boolean lazy, String frozen, Boolean stretch) {
    }

    private final transient ReportContext ctx;
    private final Options options;
    private final transient Consumer<ReportState> silentChange;
    private final Element highlightStyle = new Element("style");
    private Grid<GridRow> grid;
    private transient Structure structure;
    private transient ValueFormatter formatter;

    /** @param silentChange stores a state that is already visible, such as a new column width */
    public ReportGridView(ReportContext ctx, Options options, Consumer<ReportState> silentChange) {
        this.ctx = ctx;
        this.options = options;
        this.silentChange = silentChange;
        getContent().addClassName("ir-grid-view");
        getContent().getElement().appendChild(highlightStyle);
    }

    /**
     * Shows one page.
     *
     * @param next the row after this page, or null when this is the last page
     */
    public void showPage(List<ReportRow> rows, long offset, ReportRow next) {
        prepare(false);
        ReportState state = ctx.state();
        ReportEngine engine = ctx.engine();
        List<String> breaks = state.activeBreaks();
        ReportEngine.Highlighter highlighter = engine.highlighter(state);
        Map<List<Object>, List<Object>> totals = engine.breakTotals(state, rows);
        List<GridRow> lines = new ArrayList<>(newRows());
        if (!breaks.isEmpty() && !lines.isEmpty()) {
            lines.addFirst(new GridRow.Break(-2, ctx.t("grid.newRows")));
        }
        List<Object> current = null;
        for (int i = 0; i < rows.size(); i++) {
            ReportRow row = rows.get(i);
            List<Object> key = ReportEngine.breakKey(breaks, row);
            if (!breaks.isEmpty() && !key.equals(current)) {
                lines.add(new GridRow.Break(offset + i, engine.breakLabel(state, key, formatter)));
                current = key;
            }
            lines.add(new GridRow.Data(offset + i, row, highlighter.match(row)));
            ReportRow following = i + 1 < rows.size() ? rows.get(i + 1) : next;
            if (!breaks.isEmpty()
                    && (following == null || !ReportEngine.breakKey(breaks, following).equals(key))) {
                lines.addAll(totalRows("b" + i, totals.get(key), false));
            }
        }
        if (next == null && !rows.isEmpty() && !state.aggregates().isEmpty()) {
            if (!breaks.isEmpty()) {
                lines.add(new GridRow.Break(-1, ctx.t("report.total")));
            }
            lines.addAll(totalRows("all", engine.totals(state), true));
        }
        boolean natural = lines.size() <= MAX_NATURAL_HEIGHT;
        grid.setAllRowsVisible(natural);
        grid.setHeight(natural ? null : "70vh");
        grid.setItems(lines);
        // Other values, and totals above all, may need more room than the page before.
        grid.recalculateColumnWidths();
    }

    /** Shows all rows in one list that loads more while scrolling. */
    public void showAll(int count) {
        prepare(true);
        ReportState state = ctx.state();
        ReportEngine engine = ctx.engine();
        ReportEngine.Highlighter highlighter = engine.highlighter(state);
        grid.setAllRowsVisible(false);
        grid.setHeight("70vh");
        List<GridRow.Data> added = newRows();
        grid.setItems(DataProvider.fromCallbacks(q -> {
            List<GridRow> lines = new ArrayList<>(added.stream().skip(q.getOffset()).limit(q.getLimit()).toList());
            int missing = q.getLimit() - lines.size();
            long from = Math.max(0, q.getOffset() - added.size());
            if (missing > 0) {
                for (ReportRow row : engine.fetch(state, from, missing, count)) {
                    lines.add(new GridRow.Data(from++, row, highlighter.match(row)));
                }
            }
            return lines.stream();
        }, q -> {
            q.getOffset();
            q.getLimit();
            return count + added.size();
        }));
        while (!grid.getFooterRows().isEmpty()) {
            grid.removeFooterRow(grid.getFooterRows().getFirst());
        }
        for (GridRow.Total t : totalRows("all", state.aggregates().isEmpty() ? null : engine.totals(state), true)) {
            FooterRow footer = grid.appendFooterRow();
            t.values().forEach((id, text) -> footer.getCell(grid.getColumnByKey(id))
                    .setText(t.function() + " " + text));
        }
    }

    private List<GridRow.Data> newRows() {
        return options.editing == null ? List.of() : options.editing.newRows();
    }

    private List<GridRow.Total> totalRows(String key, List<Object> values, boolean grand) {
        if (values == null) {
            return List.of();
        }
        List<Aggregate> aggregates = ctx.state().aggregates();
        List<GridRow.Total> result = new ArrayList<>();
        for (AggregateFunction f : aggregates.stream().map(Aggregate::function).distinct().toList()) {
            Map<String, String> texts = new HashMap<>();
            for (ColumnInfo c : structure.columns()) {
                int i = aggregates.indexOf(new Aggregate(f, c.id()));
                if (i >= 0) {
                    boolean counted = f == AggregateFunction.COUNT || f == AggregateFunction.COUNT_DISTINCT;
                    texts.put(c.id(), f.isPercent() ? formatter.format(values.get(i), "0.0'%'")
                            : formatter.format(values.get(i), counted ? null : c.format()));
                }
            }
            if (!texts.isEmpty()) {
                result.add(new GridRow.Total(key + f, ctx.messages().function(f), texts, grand));
            }
        }
        return result;
    }

    /** Builds a new grid when columns, widths or sorts changed; otherwise the old one keeps its scroll position. */
    private void prepare(boolean lazy) {
        ReportState state = ctx.state();
        formatter = ctx.formatter();
        updateHighlightStyle(state.highlights());
        Structure wanted = new Structure(ctx.engine().displayed(state), state.widths(), state.sorts(),
                options.linkVisible, lazy, state.frozenColumn(), state.stretch());
        if (grid != null && wanted.equals(structure)) {
            return;
        }
        structure = wanted;
        if (grid != null) {
            getContent().remove(grid);
        }
        grid = new Grid<>();
        grid.addClassName("ir-grid");
        grid.setId("ir-" + UUID.randomUUID());
        updateHighlightStyle(state.highlights());
        grid.setSelectionMode(Grid.SelectionMode.NONE);
        grid.setColumnReorderingAllowed(true);
        grid.setPartNameGenerator(row -> switch (row) {
            case GridRow.Data d -> parts(d.highlights().stream().filter(Highlight::wholeRow).findFirst()
                    .map(h -> "hl-" + h.id()).orElse(null),
                    options.editing == null ? null : options.editing.rowPart(d.row()));
            case GridRow.Break b -> "ir-break";
            case GridRow.Total t -> t.grand() ? "ir-total ir-grand-total" : "ir-total";
        });
        if (options.linkVisible) {
            addLinkColumn();
        }
        boolean first = true;
        for (ColumnInfo c : structure.columns()) {
            addColumn(c, first);
            first = false;
        }
        freeze(state.frozenColumn());
        groupHeadings();
        if (options.editing != null) {
            options.editing.install(grid, structure.columns());
        }
        grid.addColumnReorderListener(e -> reordered(e.getColumns()));
        grid.addColumnResizeListener(e -> {
            String width = e.getResizedColumn().getWidth();
            if (width != null && width.endsWith("px") && e.getResizedColumn().getKey() != null) {
                silentChange.accept(ctx.state().withWidth(e.getResizedColumn().getKey(),
                        (int) Double.parseDouble(width.substring(0, width.length() - 2))));
            }
        });
        getContent().add(grid);
    }

    private static String parts(String a, String b) {
        return a == null ? b : b == null ? a : a + " " + b;
    }

    /** Keeps the columns up to this one in place. */
    private void freeze(String last) {
        if (structure.columns().stream().noneMatch(c -> c.id().equals(last))) {
            return;
        }
        for (ColumnInfo c : structure.columns()) {
            grid.getColumnByKey(c.id()).setFrozen(true);
            if (c.id().equals(last)) {
                return;
            }
        }
    }

    /** A second heading above neighbouring columns of the same group. */
    private void groupHeadings() {
        List<ColumnInfo> columns = structure.columns();
        if (columns.stream().allMatch(c -> group(c) == null)) {
            return;
        }
        HeaderRow row = grid.prependHeaderRow();
        int i = 0;
        while (i < columns.size()) {
            String group = group(columns.get(i));
            int end = i + 1;
            while (end < columns.size() && group != null && group.equals(group(columns.get(end)))) {
                end++;
            }
            if (group != null) {
                HeaderRow.HeaderCell[] cells = columns.subList(i, end).stream()
                        .map(c -> row.getCell(grid.getColumnByKey(c.id()))).toArray(HeaderRow.HeaderCell[]::new);
                Span heading = new Span(group);
                heading.addClassName("ir-group-heading");
                (cells.length == 1 ? cells[0] : row.join(cells)).setComponent(heading);
            }
            i = end;
        }
    }

    private String group(ColumnInfo c) {
        return c.computed() ? null : ctx.engine().definition().column(c.id()).group();
    }

    /** Columns that are not on screen, such as those of a control break, go to the end. */
    private void reordered(Collection<Column<GridRow>> columns) {
        List<String> ids = new ArrayList<>(columns.stream().map(Column::getKey)
                .filter(k -> ctx.state().columns().contains(k)).toList());
        ctx.state().columns().stream().filter(c -> !ids.contains(c)).forEach(ids::add);
        silentChange.accept(ctx.state().withColumns(ids));
    }

    private void addLinkColumn() {
        LitRenderer<GridRow> renderer = LitRenderer.<GridRow>of("""
                ${item.k === 'd'
                  ? item.m
                    ? html`<button class="ir-link" @click=${(e) => window.Vaadin.InteractiveGrid.menu(e)} aria-haspopup="menu" aria-label=${item.a}><vaadin-icon icon="vaadin:menu"></vaadin-icon></button>`
                    : item.h
                    ? html`<a class="ir-link" href=${item.h} aria-label=${item.a}><vaadin-icon icon="vaadin:edit"></vaadin-icon></a>`
                    : html`<button class="ir-link" @click=${open} aria-label=${item.a}><vaadin-icon icon="vaadin:edit"></vaadin-icon></button>`
                  : html`<span class=${item.c}>${item.t}</span>`}
                """)
                .withProperty("k", r -> r instanceof GridRow.Data ? "d" : "b")
                .withProperty("h", r -> r instanceof GridRow.Data d && options.href != null
                        ? options.href.apply(d.row()) : null)
                .withProperty("m", r -> options.editing != null)
                .withProperty("a", r -> ctx.t(options.editing != null ? "grid.rowActions" : "row.open"))
                .withProperty("t", r -> r instanceof GridRow.Total t && !startsWithValue(t) ? t.function()
                        : r instanceof GridRow.Break b ? b.label() : "")
                .withProperty("c", r -> r instanceof GridRow.Total ? "ir-break-label ir-function" : "ir-break-label")
                .withFunction("open", r -> {
                    if (r instanceof GridRow.Data d) {
                        options.onLink.accept(d.row(), d.index());
                    }
                });
        grid.addColumn(renderer).setWidth("52px").setFlexGrow(0).setResizable(false).setFrozen(true)
                .setKey("ir-link").setHeader(new Span());
    }

    private void addColumn(ColumnInfo c, boolean first) {
        Function<ReportRow, Component> custom = options.renderers.get(c.id());
        Column<GridRow> column = custom == null ? grid.addColumn(LitRenderer.<GridRow>of(CELL)
                .withProperty("c", r -> first ? labelClass(r) : "")
                .withProperty("p", r -> first && r instanceof GridRow.Total t && startsWithValue(t)
                        ? t.function() + " " : "")
                .withProperty("t", r -> text(r, c, first)))
                : grid.addColumn(new ComponentRenderer<Component, GridRow>(r -> {
                    if (r instanceof GridRow.Data d) {
                        return custom.apply(d.row());
                    }
                    Span span = new Span(text(r, c, first));
                    if (first && !labelClass(r).isEmpty()) {
                        span.setClassName(labelClass(r));
                    }
                    return span;
                }));
        column.setKey(c.id()).setHeader(new ColumnHeaderMenu(ctx, c)).setResizable(true);
        if (c.type() == ColumnType.NUMBER) {
            column.setTextAlign(ColumnTextAlign.END);
        }
        Integer width = structure.widths().get(c.id());
        if (width != null) {
            column.setWidth(width + "px").setFlexGrow(0);
        } else {
            boolean grow = structure.stretch() == null ? c.type() == ColumnType.TEXT : structure.stretch();
            column.setAutoWidth(true).setFlexGrow(grow ? 1 : 0);
        }
        column.setPartNameGenerator(r -> r instanceof GridRow.Data d ? parts(d.highlights().stream()
                .filter(h -> !h.wholeRow() && h.condition().column().equals(c.id())).findFirst()
                .map(h -> "hl-" + h.id()).orElse(null),
                options.editing == null ? null : options.editing.cellPart(d.row(), c)) : null);
    }

    /** Whether the first column has a total of its own, so that the name of the function must share its cell. */
    private boolean startsWithValue(GridRow.Total t) {
        return t.values().containsKey(structure.columns().getFirst().id());
    }

    /** Without a link column, headings and function names start in the first column. */
    private String labelClass(GridRow row) {
        return options.linkVisible || row instanceof GridRow.Data ? ""
                : row instanceof GridRow.Total t ? startsWithValue(t) ? "" : "ir-break-label ir-function"
                : "ir-break-label";
    }

    private String text(GridRow row, ColumnInfo c, boolean first) {
        return switch (row) {
            case GridRow.Data d -> {
                Object v = options.editing == null ? d.row().get(c.id()) : options.editing.value(d.row(), c);
                yield v instanceof Boolean ? ctx.t("value." + v) : formatter.format(v, c.format());
            }
            case GridRow.Break b -> first && !options.linkVisible ? b.label() : "";
            case GridRow.Total t -> t.values().getOrDefault(c.id(),
                    first && !options.linkVisible ? t.function() : "");
        };
    }

    /**
     * Highlight colours are chosen by users, so they need generated CSS. {@link Highlight} guarantees that ids and
     * colours contain nothing else. Later rules win: rows before cells, and a high sequence before a low one.
     */
    private void updateHighlightStyle(List<Highlight> highlights) {
        if (grid == null) {
            return;
        }
        StringBuilder css = new StringBuilder();
        highlights.stream().filter(Highlight::enabled).sorted(Comparator.comparing((Highlight h) -> !h.wholeRow())
                .thenComparing(Comparator.comparingInt(Highlight::sequence).reversed())).forEach(h -> {
                    css.append("vaadin-grid.ir-grid#").append(grid.getId().orElseThrow()).append("::part(hl-")
                            .append(h.id()).append("){");
                    if (h.background() != null) {
                        css.append("background:").append(h.background()).append(';');
                    }
                    if (h.color() != null) {
                        css.append("color:").append(h.color()).append(';');
                    }
                    css.append("}\n");
                });
        highlightStyle.setText(css.toString());
    }
}
