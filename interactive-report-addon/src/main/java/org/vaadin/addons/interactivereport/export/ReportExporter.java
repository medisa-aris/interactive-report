package org.vaadin.addons.interactivereport.export;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.vaadin.addons.interactivereport.engine.ChartData;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.ReportEngine;
import org.vaadin.addons.interactivereport.engine.ReportTable;
import org.vaadin.addons.interactivereport.engine.ValueFormatter;
import org.vaadin.addons.interactivereport.export.ExportLayout.Cell;
import org.vaadin.addons.interactivereport.export.ExportLayout.Heading;
import org.vaadin.addons.interactivereport.export.ExportLayout.RowKind;
import org.vaadin.addons.interactivereport.model.Aggregate;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.Highlight;
import org.vaadin.addons.interactivereport.model.ReportRow;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.model.ViewMode;
import org.vaadin.addons.interactivereport.ui.ReportMessages;

/** Writes the current view of a report, with all its rows, to a file. Needs no user interface. */
public final class ReportExporter {
    private final ReportEngine engine;
    private final Locale locale;
    private final ReportMessages messages;

    public ReportExporter(ReportEngine engine, Locale locale) {
        this.engine = engine;
        this.locale = locale;
        this.messages = new ReportMessages(locale);
    }

    /** A file name without characters that cause trouble. */
    public String fileName(ExportFormat format) {
        return engine.definition().title().replaceAll("[^\\p{L}\\p{N} _-]", "").strip().replace(' ', '_') + "."
                + format.extension();
    }

    public byte[] toBytes(ReportState state, ExportFormat format) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            write(state, format, out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    public void write(ReportState state, ExportFormat format, OutputStream out) throws IOException {
        ExportLayout layout = switch (format) {
            case CSV -> new CsvLayout(out);
            case HTML -> new HtmlLayout(out, locale);
            case EXCEL -> new ExcelLayout(out);
            case PDF -> new PdfLayout(out);
        };
        ViewMode view = state.view();
        if (view == ViewMode.GROUP_BY && state.groupBy() != null) {
            table(engine.groupBy(state), layout);
        } else if (view == ViewMode.PIVOT && state.pivot() != null) {
            table(engine.pivot(state), layout);
        } else if (view == ViewMode.CHART && state.chart() != null) {
            chart(state, layout);
        } else {
            rows(state, layout);
        }
        layout.end();
    }

    private void table(ReportTable table, ExportLayout layout) throws IOException {
        ValueFormatter formatter = new ValueFormatter(locale);
        layout.begin(engine.definition().title(), table.columns().stream()
                .map(c -> new Heading(c.group(), c.label(), c.type(), c.format())).toList());
        for (Object[] row : table.rows()) {
            layout.row(RowKind.DATA, cells(table, row, formatter));
        }
        if (table.totals() != null) {
            layout.row(RowKind.TOTAL, cells(table, table.totals(), formatter));
        }
        if (table.truncated()) {
            layout.note(messages.get("table.truncated", table.rows().size()));
        }
    }

    private static List<Cell> cells(ReportTable table, Object[] row, ValueFormatter formatter) {
        List<Cell> cells = new ArrayList<>();
        for (int i = 0; i < row.length; i++) {
            cells.add(new Cell(row[i], formatter.format(row[i], table.columns().get(i).format()), null));
        }
        return cells;
    }

    private void chart(ReportState state, ExportLayout layout) throws IOException {
        ValueFormatter formatter = new ValueFormatter(locale);
        Map<String, ColumnInfo> columns = new java.util.HashMap<>();
        engine.columns(state).forEach(c -> columns.put(c.id(), c));
        ColumnInfo label = columns.get(state.chart().label());
        String value = messages.measure(state.chart().function(), state.chart().value() == null ? null
                : columns.get(state.chart().value()).label());
        layout.begin(engine.definition().title(), List.of(new Heading(null, label.label(), ColumnType.TEXT, null),
                new Heading(null, value, ColumnType.NUMBER, null)));
        ChartData data = engine.chart(state, locale);
        for (ChartData.Point p : data.points()) {
            Object number = ColumnType.NUMBER.normalize(p.value());
            layout.row(RowKind.DATA, List.of(new Cell(p.label(), p.label(), null),
                    new Cell(number, formatter.format(number, null), null)));
        }
        if (data.truncated()) {
            layout.note(messages.get("table.truncated", data.points().size()));
        }
    }

    private void rows(ReportState state, ExportLayout layout) throws IOException {
        ValueFormatter formatter = new ValueFormatter(locale);
        List<ColumnInfo> columns = engine.displayed(state);
        List<String> breaks = state.activeBreaks();
        ReportEngine.Highlighter highlighter = engine.highlighter(state);
        Map<List<Object>, List<Object>> breakTotals = engine.breakTotals(state, null);
        int max = engine.definition().maxExportRows();
        long total = engine.count(state);

        layout.begin(engine.definition().title(),
                columns.stream().map(c -> new Heading(null, c.label(), c.type(), c.format())).toList());
        List<Object>[] current = newArray();
        try {
            engine.forEach(state, max, row -> {
                try {
                    List<Object> key = ReportEngine.breakKey(breaks, row);
                    if (!breaks.isEmpty() && !key.equals(current[0])) {
                        if (current[0] != null) {
                            totals(state, columns, breakTotals.get(current[0]), formatter, layout);
                        }
                        layout.breakHeading(engine.breakLabel(state, key, formatter));
                        current[0] = key;
                    }
                    layout.row(RowKind.DATA, cells(row, columns, highlighter.match(row), formatter));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        if (total > max) {
            layout.note(messages.get("export.truncated", max, total));
            return;
        }
        if (current[0] != null) {
            totals(state, columns, breakTotals.get(current[0]), formatter, layout);
        }
        if (!state.aggregates().isEmpty()) {
            if (!breaks.isEmpty()) {
                layout.breakHeading(messages.get("report.total"));
            }
            totals(state, columns, engine.totals(state), formatter, layout);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object>[] newArray() {
        return new List[1];
    }

    private static List<Cell> cells(ReportRow row, List<ColumnInfo> columns, List<Highlight> highlights,
            ValueFormatter formatter) {
        return columns.stream().map(c -> new Cell(row.get(c.id()), formatter.format(row.get(c.id()), c.format()),
                highlightFor(c.id(), highlights))).toList();
    }

    /** Cell highlights win over row highlights; within each, the lowest sequence wins. */
    private static Highlight highlightFor(String column, List<Highlight> highlights) {
        return highlights.stream().filter(h -> !h.wholeRow() && h.condition().column().equals(column)).findFirst()
                .orElseGet(() -> highlights.stream().filter(Highlight::wholeRow).findFirst().orElse(null));
    }

    /** One line per aggregate function, as on screen. */
    private void totals(ReportState state, List<ColumnInfo> columns, List<Object> values, ValueFormatter formatter,
            ExportLayout layout) throws IOException {
        if (values == null) {
            return;
        }
        List<Aggregate> aggregates = state.aggregates();
        for (AggregateFunction f : aggregates.stream().map(Aggregate::function).distinct().toList()) {
            List<Cell> cells = new ArrayList<>();
            for (ColumnInfo c : columns) {
                int i = aggregates.indexOf(new Aggregate(f, c.id()));
                Object v = i < 0 ? null : values.get(i);
                cells.add(new Cell(v, i < 0 ? "" : messages.function(f) + ": "
                        + formatter.format(v, f == AggregateFunction.COUNT || f == AggregateFunction.COUNT_DISTINCT
                                || f.isPercent() ? null : c.format()), null));
            }
            layout.row(RowKind.TOTAL, cells);
        }
    }
}
