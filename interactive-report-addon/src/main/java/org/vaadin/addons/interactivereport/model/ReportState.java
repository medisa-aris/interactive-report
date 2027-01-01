package org.vaadin.addons.interactivereport.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import tools.jackson.databind.json.JsonMapper;

/**
 * Everything a user can change about a report. Immutable: each change produces a new state, which can be saved as
 * JSON and restored later.
 *
 * @param columns          ids of the displayed columns, in order
 * @param widths           column widths set by dragging, in pixels
 * @param flashbackMinutes show the data as it was this many minutes ago, or null for current data
 * @param frozenColumn     this column and those before it stay in place while scrolling sideways, or null
 * @param stretch          whether the columns fill the available width; null lets only text columns grow
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ReportState(
        List<String> columns,
        Map<String, Integer> widths,
        List<Filter> filters,
        List<Sort> sorts,
        List<ControlBreak> breaks,
        List<Highlight> highlights,
        List<Computation> computations,
        List<Aggregate> aggregates,
        ChartSpec chart,
        GroupBy groupBy,
        Pivot pivot,
        ViewMode view,
        int rowsPerPage,
        Integer flashbackMinutes,
        String frozenColumn,
        Boolean stretch) {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    public ReportState {
        columns = copy(columns);
        widths = widths == null ? Map.of() : Map.copyOf(widths);
        filters = copy(filters);
        sorts = copy(sorts);
        breaks = copy(breaks);
        highlights = copy(highlights);
        computations = copy(computations);
        aggregates = copy(aggregates);
        view = view == null ? ViewMode.REPORT : view;
        rowsPerPage = rowsPerPage <= 0 ? 15 : rowsPerPage;
    }

    private static <T> List<T> copy(List<T> list) {
        return list == null ? List.of() : List.copyOf(list);
    }

    public static ReportState of(List<String> columns) {
        return new ReportState(columns, null, null, null, null, null, null, null, null, null, null, null, 0, null, null, null);
    }

    public String toJson() {
        return MAPPER.writeValueAsString(this);
    }

    public static ReportState fromJson(String json) {
        return MAPPER.readValue(json, ReportState.class);
    }

    public ReportState withColumns(List<String> v) {
        return new ReportState(v, widths, filters, sorts, breaks, highlights, computations, aggregates, chart, groupBy,
                pivot, view, rowsPerPage, flashbackMinutes, frozenColumn,
                stretch);
    }

    public ReportState withWidth(String column, int width) {
        Map<String, Integer> map = new LinkedHashMap<>(widths);
        map.put(column, width);
        return new ReportState(columns, map, filters, sorts, breaks, highlights, computations, aggregates, chart,
                groupBy, pivot, view, rowsPerPage, flashbackMinutes, frozenColumn,
                stretch);
    }

    public ReportState withFilters(List<Filter> v) {
        return new ReportState(columns, widths, v, sorts, breaks, highlights, computations, aggregates, chart, groupBy,
                pivot, view, rowsPerPage, flashbackMinutes, frozenColumn,
                stretch);
    }

    public ReportState withSorts(List<Sort> v) {
        return new ReportState(columns, widths, filters, v, breaks, highlights, computations, aggregates, chart,
                groupBy, pivot, view, rowsPerPage, flashbackMinutes, frozenColumn,
                stretch);
    }

    public ReportState withBreaks(List<ControlBreak> v) {
        return new ReportState(columns, widths, filters, sorts, v, highlights, computations, aggregates, chart, groupBy,
                pivot, view, rowsPerPage, flashbackMinutes, frozenColumn,
                stretch);
    }

    public ReportState withHighlights(List<Highlight> v) {
        return new ReportState(columns, widths, filters, sorts, breaks, v, computations, aggregates, chart, groupBy,
                pivot, view, rowsPerPage, flashbackMinutes, frozenColumn,
                stretch);
    }

    public ReportState withComputations(List<Computation> v) {
        return new ReportState(columns, widths, filters, sorts, breaks, highlights, v, aggregates, chart, groupBy,
                pivot, view, rowsPerPage, flashbackMinutes, frozenColumn,
                stretch);
    }

    public ReportState withAggregates(List<Aggregate> v) {
        return new ReportState(columns, widths, filters, sorts, breaks, highlights, computations, v, chart, groupBy,
                pivot, view, rowsPerPage, flashbackMinutes, frozenColumn,
                stretch);
    }

    public ReportState withChart(ChartSpec v) {
        return new ReportState(columns, widths, filters, sorts, breaks, highlights, computations, aggregates, v,
                groupBy, pivot, viewWithout(ViewMode.CHART, v), rowsPerPage, flashbackMinutes, frozenColumn,
                stretch);
    }

    public ReportState withGroupBy(GroupBy v) {
        return new ReportState(columns, widths, filters, sorts, breaks, highlights, computations, aggregates, chart, v,
                pivot, viewWithout(ViewMode.GROUP_BY, v), rowsPerPage, flashbackMinutes, frozenColumn,
                stretch);
    }

    public ReportState withPivot(Pivot v) {
        return new ReportState(columns, widths, filters, sorts, breaks, highlights, computations, aggregates, chart,
                groupBy, v, viewWithout(ViewMode.PIVOT, v), rowsPerPage, flashbackMinutes, frozenColumn,
                stretch);
    }

    private ViewMode viewWithout(ViewMode mode, Object definition) {
        return definition == null && view == mode ? ViewMode.REPORT : view;
    }

    public ReportState withView(ViewMode v) {
        return new ReportState(columns, widths, filters, sorts, breaks, highlights, computations, aggregates, chart,
                groupBy, pivot, v, rowsPerPage, flashbackMinutes, frozenColumn,
                stretch);
    }

    public ReportState withRowsPerPage(int v) {
        return new ReportState(columns, widths, filters, sorts, breaks, highlights, computations, aggregates, chart,
                groupBy, pivot, view, v, flashbackMinutes, frozenColumn,
                stretch);
    }

    public ReportState withFlashback(Integer minutes) {
        return new ReportState(columns, widths, filters, sorts, breaks, highlights, computations, aggregates, chart,
                groupBy, pivot, view, rowsPerPage, minutes, frozenColumn, stretch);
    }

    /** Freezes the columns up to and including this one; null releases them. */
    public ReportState withFrozenColumn(String column) {
        return new ReportState(columns, widths, filters, sorts, breaks, highlights, computations, aggregates, chart,
                groupBy, pivot, view, rowsPerPage, flashbackMinutes, column, stretch);
    }

    public ReportState withStretch(Boolean v) {
        return new ReportState(columns, widths, filters, sorts, breaks, highlights, computations, aggregates, chart,
                groupBy, pivot, view, rowsPerPage, flashbackMinutes, frozenColumn, v);
    }

    public ReportState addFilter(Filter filter) {
        return withFilters(append(filters, filter));
    }

    public ReportState removeFilter(String id) {
        return withFilters(filters.stream().filter(f -> !f.id().equals(id)).toList());
    }

    /** Replaces the filter with the same id, or adds it. */
    public ReportState putFilter(Filter filter) {
        return withFilters(put(filters, filter, f -> f.id().equals(filter.id())));
    }

    public ReportState putHighlight(Highlight highlight) {
        return withHighlights(put(highlights, highlight, h -> h.id().equals(highlight.id())));
    }

    public ReportState removeHighlight(String id) {
        return withHighlights(highlights.stream().filter(h -> !h.id().equals(id)).toList());
    }

    /** Replaces the computation with the same id, or adds it and displays its column. */
    public ReportState putComputation(Computation computation) {
        ReportState next = withComputations(put(computations, computation, c -> c.id().equals(computation.id())));
        return columns.contains(computation.id()) ? next : next.withColumns(append(columns, computation.id()));
    }

    /** Removes a computed column and everything that refers to it by name. */
    public ReportState removeComputation(String id) {
        ReportState s = withComputations(computations.stream().filter(c -> !c.id().equals(id)).toList())
                .withColumns(columns.stream().filter(c -> !c.equals(id)).toList())
                .withFilters(filters.stream()
                        .filter(f -> f.condition() == null || !f.condition().column().equals(id)).toList())
                .withSorts(sorts.stream().filter(x -> !x.column().equals(id)).toList())
                .withBreaks(breaks.stream().filter(b -> !b.column().equals(id)).toList())
                .withHighlights(highlights.stream().filter(h -> !h.condition().column().equals(id)).toList())
                .withAggregates(aggregates.stream().filter(a -> !a.column().equals(id)).toList());
        if (chart != null && (id.equals(chart.label()) || id.equals(chart.value()))) {
            s = s.withChart(null);
        }
        if (groupBy != null && (groupBy.columns().contains(id) || uses(groupBy.measures(), id))) {
            s = s.withGroupBy(null);
        }
        if (pivot != null && (pivot.pivotColumns().contains(id) || pivot.rowColumns().contains(id)
                || uses(pivot.measures(), id))) {
            s = s.withPivot(null);
        }
        return s;
    }

    private static boolean uses(List<Measure> measures, String id) {
        return measures.stream().anyMatch(m -> id.equals(m.column()));
    }

    /** Columns of the enabled control breaks. */
    public List<String> activeBreaks() {
        return breaks.stream().filter(ControlBreak::enabled).map(ControlBreak::column).distinct().toList();
    }

    public ReportState with(UnaryOperator<ReportState> change) {
        return change.apply(this);
    }

    private static <T> List<T> append(List<T> list, T item) {
        List<T> copy = new ArrayList<>(list);
        copy.add(item);
        return copy;
    }

    private static <T> List<T> put(List<T> list, T item, java.util.function.Predicate<T> same) {
        List<T> copy = new ArrayList<>(list);
        for (int i = 0; i < copy.size(); i++) {
            if (same.test(copy.get(i))) {
                copy.set(i, item);
                return copy;
            }
        }
        copy.add(item);
        return copy;
    }
}
