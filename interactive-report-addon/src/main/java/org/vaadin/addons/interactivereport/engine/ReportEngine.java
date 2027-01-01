package org.vaadin.addons.interactivereport.engine;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import org.vaadin.addons.interactivereport.engine.expr.ColumnRef;
import org.vaadin.addons.interactivereport.engine.expr.Evaluator;
import org.vaadin.addons.interactivereport.engine.expr.Expr;
import org.vaadin.addons.interactivereport.engine.expr.ExpressionParser;
import org.vaadin.addons.interactivereport.engine.expr.Exprs;
import org.vaadin.addons.interactivereport.engine.expr.Fn;
import org.vaadin.addons.interactivereport.model.Aggregate;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.ChartSpec;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.Computation;
import org.vaadin.addons.interactivereport.model.Condition;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.GroupBy;
import org.vaadin.addons.interactivereport.model.Highlight;
import org.vaadin.addons.interactivereport.model.Measure;
import org.vaadin.addons.interactivereport.model.Operator;
import org.vaadin.addons.interactivereport.model.Pivot;
import org.vaadin.addons.interactivereport.model.ReportRow;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.model.Sort;

/** Turns a {@link ReportState} into queries on the data source and combines the results. */
public final class ReportEngine {
    static final int MAX_GROUPS = 5_000;
    static final int MAX_PIVOT_COLUMNS = 100;
    static final int MAX_CHART_POINTS = 200;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** How long a count is reused while the user turns pages. */
    private static final Duration COUNT_AGE = Duration.ofSeconds(60);

    private final ReportDefinition definition;
    private volatile List<Restriction> restrictions = List.of();
    private volatile CachedCount lastCount;

    private record CountKey(List<Filter> filters, List<Computation> computations, List<Restriction> restrictions,
            Integer flashback) {
    }

    private record CachedCount(CountKey key, long count, Instant at) {
    }

    public ReportEngine(ReportDefinition definition) {
        this.definition = definition;
    }

    public ReportDefinition definition() {
        return definition;
    }

    /** Conditions that always apply, on top of the filters in the state. */
    public void setRestrictions(List<Restriction> value) {
        restrictions = List.copyOf(value);
    }

    /** Forgets what was remembered about the data. Call this after the data changed. */
    public void dataChanged() {
        lastCount = null;
    }

    // ---- columns ----

    /** All columns the user can work with, computed ones last. */
    public List<ColumnInfo> columns(ReportState state) {
        List<ColumnInfo> result = new ArrayList<>(sourceColumns());
        LocalDateTime now = LocalDateTime.now();
        for (Computation c : state.computations()) {
            Expr e = ExpressionParser.parseValue(c.expression(), refs(result), now);
            result.add(new ColumnInfo(c.id(), c.label(), e.type(), c.format(), c.expression(), c.id(), true, true,
                    true));
        }
        return result;
    }

    private List<ColumnInfo> sourceColumns() {
        List<ColumnInfo> result = new ArrayList<>();
        for (ReportColumn c : definition.columns()) {
            if (c.available()) {
                result.add(new ColumnInfo(c.id(), c.label(), c.type(), c.format(), c.helpText(),
                        ColumnRef.letters(result.size()), false, c.sortable(), c.filterable()));
            }
        }
        return result;
    }

    private static List<ColumnRef> refs(Collection<ColumnInfo> columns) {
        return columns.stream().map(ColumnInfo::ref).toList();
    }

    /** The displayed columns: control break columns are shown in the headings instead. */
    public List<ColumnInfo> displayed(ReportState state) {
        Map<String, ColumnInfo> byId = byId(state);
        List<String> breaks = state.activeBreaks();
        return state.columns().stream().filter(c -> !breaks.contains(c)).map(byId::get).filter(Objects::nonNull)
                .toList();
    }

    private Map<String, ColumnInfo> byId(ReportState state) {
        Map<String, ColumnInfo> map = new LinkedHashMap<>();
        columns(state).forEach(c -> map.put(c.id(), c));
        return map;
    }

    /** An unused id for a new computed column. */
    public String nextComputationId(ReportState state) {
        Set<String> used = new LinkedHashSet<>();
        definition.columns().forEach(c -> used.add(c.id().toUpperCase(Locale.ROOT)));
        sourceColumns().forEach(c -> used.add(c.alias()));
        state.computations().forEach(c -> used.add(c.id()));
        return IntStream.iterate(1, i -> i + 1).mapToObj(i -> "C" + i).filter(id -> !used.contains(id)).findFirst()
                .orElseThrow();
    }

    // ---- state to query ----

    /** Fails with a {@link ReportException} when the state contains something that cannot be used. */
    public ReportQuery query(ReportState state) {
        return query(state, f -> true, restrictions);
    }

    /** Like {@link #query(ReportState)}, with other restrictions. */
    ReportQuery query(ReportState state, List<Restriction> restrictions) {
        return query(state, f -> true, restrictions);
    }

    private ReportQuery query(ReportState state, Predicate<Filter> include, List<Restriction> restrictions) {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        Map<String, ColumnInfo> columns = byId(state);
        List<ColumnInfo> known = new ArrayList<>(sourceColumns());
        Map<String, Expr> computed = new LinkedHashMap<>();
        for (Computation c : state.computations()) {
            Expr e = ExpressionParser.parseValue(c.expression(), refs(known), now)
                    .replaceColumns(x -> computed.getOrDefault(x.id(), x));
            computed.put(c.id(), e);
            known.add(columns.get(c.id()));
        }
        List<Expr> where = new ArrayList<>();
        for (Restriction r : restrictions) {
            where.add(r.text() != null ? search(r.text(), columns.values())
                    : Exprs.or(r.anyOf().stream().map(all -> Exprs.and(all.stream()
                            .map(c -> condition(c, columns, now)).toList())).toList()));
        }
        for (Filter f : state.filters()) {
            if (f.enabled() && include.test(f)) {
                where.add(switch (f.kind()) {
                    case COLUMN -> condition(f.condition(), columns, now);
                    case ROW -> ExpressionParser.parseCondition(f.text(), refs(columns.values()), now);
                    case SEARCH -> search(f.text(), columns.values());
                });
            }
        }
        List<Sort> sorts = new ArrayList<>();
        for (String b : state.activeBreaks()) {
            column(columns, b);
            // A sort on the break column decides the order of the groups.
            sorts.add(state.sorts().stream().filter(s -> s.column().equals(b)).findFirst().orElse(Sort.asc(b)));
        }
        state.sorts().forEach(s -> addSort(sorts, new Sort(column(columns, s.column()).id(), s.descending(),
                s.nulls())));
        definition.tieBreakers().forEach(c -> addSort(sorts, Sort.asc(c)));
        Integer minutes = state.flashbackMinutes();
        Instant asOf = minutes == null || !definition.source().supportsFlashback() ? null
                : Instant.now().minus(Duration.ofMinutes(minutes));
        return new ReportQuery(computed, where.isEmpty() ? null : Exprs.and(where), sorts, asOf);
    }

    /** Rules out numbers and dates for texts such as "laptop"; converting them for every row is slow. */
    private static boolean canContain(ColumnType type, String text) {
        return switch (type) {
            case TEXT -> true;
            case NUMBER -> text.matches("[-.0-9Ee+]+");
            case DATE, DATETIME -> text.matches("[-:0-9 ]+");
            case BOOLEAN -> false;
        };
    }

    private static void addSort(List<Sort> sorts, Sort sort) {
        if (sorts.stream().noneMatch(s -> s.column().equals(sort.column()))) {
            sorts.add(sort);
        }
    }

    private static ColumnInfo column(Map<String, ColumnInfo> columns, String id) {
        ColumnInfo c = columns.get(id);
        if (c == null) {
            throw new ReportException("Unknown column " + id);
        }
        return c;
    }

    private Expr search(String text, Collection<ColumnInfo> columns) {
        List<Expr> any = new ArrayList<>();
        for (ColumnInfo c : columns) {
            if ((c.computed() || definition.column(c.id()).searchable()) && canContain(c.type(), text)) {
                any.add(Exprs.contains(new Expr.Column(c.id(), c.type()), text));
            }
        }
        return any.isEmpty() ? Exprs.literal(false) : Exprs.or(any);
    }

    private static Expr condition(Condition c, Map<String, ColumnInfo> columns, LocalDateTime now) {
        ColumnInfo info = column(columns, c.column());
        ColumnType type = info.type();
        if (!Operator.forType(type).contains(c.operator())) {
            throw new ReportException("This operator cannot be used with " + info.label());
        }
        Expr col = new Expr.Column(info.id(), type);
        List<String> v = c.values();
        return switch (c.operator()) {
            case EQ, NE -> {
                Expr value = Exprs.parse(v.get(0), type);
                boolean wholeDay = type == ColumnType.DATETIME && v.get(0).trim().length() <= 10;
                Expr equal = wholeDay ? Exprs.and(List.of(Exprs.compare(">=", col, value),
                        Exprs.compare("<", col, Exprs.literal(((LocalDateTime) ((Expr.Literal) value).value())
                                .plusDays(1))))) : Exprs.compare("=", col, value);
                yield c.operator() == Operator.EQ ? equal : Exprs.not(equal);
            }
            case GT -> Exprs.compare(">", col, Exprs.parse(v.get(0), type));
            case GE -> Exprs.compare(">=", col, Exprs.parse(v.get(0), type));
            case LT -> Exprs.compare("<", col, Exprs.parse(v.get(0), type));
            case LE -> Exprs.compare("<=", col, Exprs.parse(v.get(0), type));
            case IS_NULL -> new Expr.IsNull(col);
            case IS_NOT_NULL -> Exprs.not(new Expr.IsNull(col));
            case LIKE -> Exprs.like(col, Exprs.literal(v.get(0)));
            case NOT_LIKE -> Exprs.not(Exprs.like(col, Exprs.literal(v.get(0))));
            case CONTAINS -> Exprs.contains(col, v.get(0));
            case NOT_CONTAINS -> Exprs.not(Exprs.contains(col, v.get(0)));
            case REGEXP -> Exprs.call(Fn.REGEXP_LIKE, List.of(col, Exprs.literal(v.get(0))));
            case IN -> Exprs.in(col, v.stream().map(x -> (Expr) Exprs.parse(x, type)).toList());
            case NOT_IN -> Exprs.not(Exprs.in(col, v.stream().map(x -> (Expr) Exprs.parse(x, type)).toList()));
            case BETWEEN -> Exprs.between(col, Exprs.parse(v.get(0), type), Exprs.parse(v.get(1), type));
            case IN_LAST -> relative(col, v, now, false);
            case NOT_IN_LAST -> Exprs.not(relative(col, v, now, false));
            case IN_NEXT -> relative(col, v, now, true);
            case NOT_IN_NEXT -> Exprs.not(relative(col, v, now, true));
        };
    }

    private static Expr relative(Expr col, List<String> values, LocalDateTime now, boolean future) {
        int amount;
        Operator.TimeUnit unit;
        try {
            amount = Integer.parseInt(values.get(0).trim());
            unit = Operator.TimeUnit.valueOf(values.get(1));
        } catch (IllegalArgumentException e) {
            throw new ReportException("Enter a whole number and a unit of time");
        }
        if (amount < 1 || amount > 1_000_000) {
            throw new ReportException("Enter a number from 1 to 1,000,000");
        }
        long n = future ? amount : -amount;
        LocalDateTime other = switch (unit) {
            case MINUTES -> now.plusMinutes(n);
            case HOURS -> now.plusHours(n);
            case DAYS -> now.plusDays(n);
            case WEEKS -> now.plusWeeks(n);
            case MONTHS -> now.plusMonths(n);
            case YEARS -> now.plusYears(n);
        };
        LocalDateTime from = future ? now : other;
        LocalDateTime to = future ? other : now;
        return col.type() == ColumnType.DATE
                ? Exprs.between(col, Exprs.literal(from.toLocalDate()), Exprs.literal(to.toLocalDate()))
                : Exprs.between(col, Exprs.literal(from), Exprs.literal(to));
    }

    // ---- report view ----

    /** Whether {@link #count} answers without asking the data source. */
    public boolean counted(ReportState state) {
        return known(countKey(state, restrictions)) != null;
    }

    private static CountKey countKey(ReportState state, List<Restriction> restrictions) {
        return new CountKey(state.filters().stream().filter(Filter::enabled).toList(), state.computations(),
                restrictions, state.flashbackMinutes());
    }

    private CachedCount known(CountKey key) {
        CachedCount last = lastCount;
        return last != null && last.key().equals(key) && last.at().isAfter(Instant.now().minus(COUNT_AGE)) ? last
                : null;
    }

    public long count(ReportState state) {
        List<Restriction> now = restrictions;
        CountKey key = countKey(state, now);
        CachedCount last = known(key);
        if (last != null) {
            return last.count();
        }
        long count = definition.source().count(query(state, now), definition.maxRows());
        lastCount = new CachedCount(key, count, Instant.now());
        return count;
    }

    public List<ReportRow> fetch(ReportState state, long offset, int limit) {
        long max = Math.min(limit, definition.maxRows() - offset);
        return max <= 0 ? List.of() : definition.source().fetch(query(state), offset, (int) max);
    }

    /**
     * Like {@link #fetch}, for a report whose size is known. Pages near the end are read backwards from the last row,
     * which is much faster on large tables.
     */
    public List<ReportRow> fetch(ReportState state, long offset, int limit, long count) {
        long size = Math.min(limit, count - offset);
        if (offset <= count / 2 || size <= 0 || count >= definition.maxRows()) {
            return fetch(state, offset, limit);
        }
        ReportQuery query = query(state);
        return definition.source().fetch(query.withSorts(query.sorts().stream().map(s -> new Sort(s.column(),
                !s.descending(), s.nullsFirst() ? Sort.Nulls.LAST : Sort.Nulls.FIRST)).toList()),
                count - offset - size, (int) size).reversed();
    }

    public void forEach(ReportState state, long limit, Consumer<ReportRow> consumer) {
        definition.source().forEach(query(state), limit, consumer);
    }

    /** Aggregates over all rows, in the order of {@link ReportState#aggregates()}. */
    public List<Object> totals(ReportState state) {
        return totals(query(state), state.aggregates());
    }

    private List<Object> totals(ReportQuery query, List<Aggregate> aggregates) {
        if (aggregates.isEmpty()) {
            return List.of();
        }
        Object[] row = definition.source().group(query, List.of(), measurements(aggregates), 1).getFirst();
        for (int i = 0; i < row.length; i++) {
            row[i] = aggregates.get(i).function().isPercent() ? percent(row[i], row[i]) : row[i];
        }
        return Arrays.asList(row);
    }

    private static List<Measurement> measurements(List<Aggregate> aggregates) {
        return aggregates.stream().map(a -> new Measurement(a.function().base(), a.column())).toList();
    }

    /** Aggregates for the control break groups that occur in the given rows; for all groups when rows is null. */
    public Map<List<Object>, List<Object>> breakTotals(ReportState state, List<ReportRow> rows) {
        List<String> breaks = state.activeBreaks();
        if (breaks.isEmpty() || state.aggregates().isEmpty()) {
            return Map.of();
        }
        ReportQuery query = query(state);
        Object[] all = definition.source().group(query, List.of(), measurements(state.aggregates()), 1).getFirst();
        ReportQuery limited = query;
        if (rows != null) {
            Map<String, ColumnInfo> columns = byId(state);
            List<Expr> groups = rows.stream().map(r -> breakKey(breaks, r)).distinct().map(key -> {
                List<Expr> terms = new ArrayList<>();
                for (int i = 0; i < breaks.size(); i++) {
                    Expr col = new Expr.Column(breaks.get(i), columns.get(breaks.get(i)).type());
                    terms.add(key.get(i) == null ? new Expr.IsNull(col)
                            : Exprs.compare("=", col, new Expr.Literal(key.get(i), col.type())));
                }
                return Exprs.and(terms);
            }).toList();
            if (groups.isEmpty()) {
                return Map.of();
            }
            Expr any = Exprs.or(groups);
            limited = query.withWhere(query.where() == null ? any : Exprs.and(List.of(query.where(), any)));
        }
        Map<List<Object>, List<Object>> result = new HashMap<>();
        for (Object[] g : definition.source().group(limited, breaks, measurements(state.aggregates()),
                Integer.MAX_VALUE)) {
            List<Object> values = new ArrayList<>();
            for (int i = 0; i < state.aggregates().size(); i++) {
                Object v = g[breaks.size() + i];
                values.add(state.aggregates().get(i).function().isPercent() ? percent(v, all[i]) : v);
            }
            result.put(Arrays.asList(Arrays.copyOf(g, breaks.size())), values);
        }
        return result;
    }

    /** Values of the break columns in a row. */
    public static List<Object> breakKey(List<String> breaks, ReportRow row) {
        return Arrays.asList(breaks.stream().map(row::get).toArray());
    }

    private static Object percent(Object part, Object total) {
        if (part == null || total == null || ((BigDecimal) total).signum() == 0) {
            return null;
        }
        return ColumnType.canonical(((BigDecimal) part).multiply(HUNDRED).divide((BigDecimal) total,
                MathContext.DECIMAL64));
    }

    /** Distinct values of a column, ignoring filters on that column itself. */
    public List<Object> distinctValues(ReportState state, String column, int limit) {
        ReportQuery query = query(state, f -> f.condition() == null || !f.condition().column().equals(column),
                restrictions);
        return definition.source().group(query, List.of(column), List.of(), limit).stream().map(r -> r[0]).toList();
    }

    /** Tests rows against the enabled highlights, best match first. */
    public Highlighter highlighter(ReportState state) {
        LocalDateTime now = LocalDateTime.now();
        Map<String, ColumnInfo> columns = byId(state);
        Map<Highlight, Expr> rules = new LinkedHashMap<>();
        state.highlights().stream().filter(Highlight::enabled).sorted(Comparator.comparingInt(Highlight::sequence))
                .forEach(h -> rules.put(h, condition(h.condition(), columns, now)));
        Evaluator evaluator = new Evaluator();
        return row -> rules.entrySet().stream().filter(e -> evaluator.test(e.getValue(), row::get))
                .map(Map.Entry::getKey).toList();
    }

    /** Finds the highlights that apply to a row. */
    @FunctionalInterface
    public interface Highlighter {
        List<Highlight> match(ReportRow row);
    }

    // ---- group by, pivot, chart ----

    public ReportTable groupBy(ReportState state) {
        GroupBy g = state.groupBy();
        ReportQuery query = query(state);
        Map<String, ColumnInfo> columns = byId(state);
        List<ReportTable.Column> headings = new ArrayList<>();
        for (String c : g.columns()) {
            ColumnInfo info = column(columns, c);
            headings.add(new ReportTable.Column(null, info.label(), info.type(), info.format()));
        }
        g.measures().forEach(m -> headings.add(heading(null, m, columns)));
        List<Object[]> rows = new ArrayList<>(definition.source().group(query, g.columns(),
                measurementsOf(g.measures()), MAX_GROUPS + 1));
        boolean truncated = rows.size() > MAX_GROUPS;
        if (truncated) {
            rows.removeLast();
        }
        int k = g.columns().size();
        applyPercent(query, rows, g.measures(), k);
        sortTable(rows, g.sorts(), id -> id.startsWith("#") ? k + Integer.parseInt(id.substring(1))
                : g.columns().indexOf(id));
        return new ReportTable(headings, rows, sums(rows, headings.size(), i -> i >= k && g.measures().get(i - k)
                .total()), truncated);
    }

    public ReportTable pivot(ReportState state) {
        Pivot p = state.pivot();
        ReportQuery query = query(state);
        Map<String, ColumnInfo> columns = byId(state);
        List<String> keys = new ArrayList<>(p.rowColumns());
        keys.addAll(p.pivotColumns());
        int r = p.rowColumns().size();
        int m = p.measures().size();

        List<Object[]> headingKeys = definition.source().group(query, p.pivotColumns(), List.of(),
                MAX_PIVOT_COLUMNS + 1);
        if (headingKeys.size() > MAX_PIVOT_COLUMNS) {
            throw new ReportException("The pivot has more than " + MAX_PIVOT_COLUMNS
                    + " columns. Choose a pivot column with fewer values or add a filter.");
        }
        Map<List<Object>, Integer> position = new HashMap<>();
        List<ReportTable.Column> headings = new ArrayList<>();
        for (String c : p.rowColumns()) {
            ColumnInfo info = column(columns, c);
            headings.add(new ReportTable.Column(null, info.label(), info.type(), info.format()));
        }
        ValueFormatter formatter = new ValueFormatter(Locale.getDefault());
        for (Object[] h : headingKeys) {
            position.put(Arrays.asList(h), position.size());
            List<String> names = new ArrayList<>();
            for (int i = 0; i < h.length; i++) {
                names.add(h[i] == null ? "-" : formatter.format(h[i], columns.get(p.pivotColumns().get(i)).format()));
            }
            p.measures().forEach(x -> headings.add(heading(String.join(" / ", names), x, columns)));
        }

        int maxCells = MAX_GROUPS * 20;
        List<Object[]> cells = new ArrayList<>(definition.source().group(query, keys, measurementsOf(p.measures()),
                maxCells + 1));
        boolean truncated = cells.size() > maxCells;
        applyPercent(query, cells, p.measures(), keys.size());
        Map<List<Object>, Object[]> rows = new LinkedHashMap<>();
        for (Object[] cell : cells) {
            List<Object> all = Arrays.asList(cell);
            List<Object> rowKey = new ArrayList<>(all.subList(0, r));
            Object[] row = rows.computeIfAbsent(rowKey, x -> emptyRow(rowKey, headings.size(), p.measures()));
            int at = r + position.get(new ArrayList<>(all.subList(r, keys.size()))) * m;
            System.arraycopy(cell, keys.size(), row, at, m);
        }
        List<Object[]> result = new ArrayList<>(rows.values());
        if (result.size() > MAX_GROUPS) {
            truncated = true;
            result = new ArrayList<>(result.subList(0, MAX_GROUPS));
        }
        sortTable(result, p.sorts(), p.rowColumns()::indexOf);
        return new ReportTable(headings, result, sums(result, headings.size(),
                i -> i >= r && p.measures().get((i - r) % m).total()), truncated);
    }

    private static Object[] emptyRow(List<Object> key, int size, List<Measure> measures) {
        Object[] row = Arrays.copyOf(key.toArray(), size);
        for (int i = key.size(); i < size; i++) {
            AggregateFunction f = measures.get((i - key.size()) % measures.size()).function();
            row[i] = f.base() == AggregateFunction.COUNT || f == AggregateFunction.COUNT_DISTINCT ? BigDecimal.ZERO
                    : null;
        }
        return row;
    }

    private static ReportTable.Column heading(String group, Measure m, Map<String, ColumnInfo> columns) {
        ColumnInfo info = m.column() == null ? null : column(columns, m.column());
        ColumnType type = info == null ? ColumnType.NUMBER : m.function().resultType(info.type());
        if (info != null && !m.function().supports(info.type())) {
            throw new ReportException("This function cannot be used with " + info.label());
        }
        boolean keepsFormat = info != null && m.function().base() != AggregateFunction.COUNT
                && m.function() != AggregateFunction.COUNT_DISTINCT && !m.function().isPercent();
        String format = m.format() != null && !m.format().isBlank() ? m.format() : keepsFormat ? info.format() : null;
        return new ReportTable.Column(group, m.label(), type, format);
    }

    private static List<Measurement> measurementsOf(List<Measure> measures) {
        return measures.stream().map(m -> new Measurement(m.function().base(), m.column())).toList();
    }

    private void applyPercent(ReportQuery query, List<Object[]> rows, List<Measure> measures, int from) {
        if (measures.stream().noneMatch(m -> m.function().isPercent())) {
            return;
        }
        Object[] all = definition.source().group(query, List.of(), measurementsOf(measures), 1).getFirst();
        for (Object[] row : rows) {
            for (int i = 0; i < measures.size(); i++) {
                if (measures.get(i).function().isPercent()) {
                    row[from + i] = percent(row[from + i], all[i]);
                }
            }
        }
    }

    private static void sortTable(List<Object[]> rows, List<Sort> sorts, java.util.function.ToIntFunction<String> at) {
        Comparator<Object[]> order = null;
        for (Sort s : sorts) {
            int i = at.applyAsInt(s.column());
            if (i < 0) {
                continue;
            }
            Comparator<Object> values = s.descending() ? (a, b) -> Evaluator.compare(b, a) : Evaluator::compare;
            Comparator<Object[]> c = Comparator.comparing(r -> r[i],
                    s.nullsFirst() ? Comparator.nullsFirst(values) : Comparator.nullsLast(values));
            order = order == null ? c : order.thenComparing(c);
        }
        if (order != null) {
            rows.sort(order);
        }
    }

    private static Object[] sums(List<Object[]> rows, int size, java.util.function.IntPredicate wanted) {
        if (IntStream.range(0, size).noneMatch(wanted)) {
            return null;
        }
        return IntStream.range(0, size).mapToObj(i -> {
            if (!wanted.test(i)) {
                return null;
            }
            BigDecimal sum = BigDecimal.ZERO;
            for (Object[] row : rows) {
                sum = row[i] instanceof BigDecimal n ? sum.add(n) : sum;
            }
            return ColumnType.canonical(sum);
        }).toArray();
    }

    public ChartData chart(ReportState state, Locale locale) {
        ChartSpec c = state.chart();
        Map<String, ColumnInfo> columns = byId(state);
        ColumnInfo label = column(columns, c.label());
        ReportQuery query = query(state);
        List<Object[]> rows = new ArrayList<>();
        boolean truncated = false;
        if (c.function() == null) {
            column(columns, c.value());
            for (ReportRow row : definition.source().fetch(query, 0, MAX_CHART_POINTS + 1)) {
                rows.add(new Object[] {row.get(c.label()), row.get(c.value())});
            }
        } else {
            Measure m = new Measure(c.function(), c.value(), "", null, false);
            heading(null, m, columns);
            rows.addAll(definition.source().group(query, List.of(c.label()), measurementsOf(List.of(m)), MAX_GROUPS));
            truncated = rows.size() == MAX_GROUPS;
            applyPercent(query, rows, List.of(m), 1);
        }
        List<Sort> order = switch (c.order() == null ? ChartSpec.Order.DEFAULT : c.order()) {
            case DEFAULT -> List.of();
            case LABEL_ASC -> List.of(Sort.asc("0"));
            case LABEL_DESC -> List.of(Sort.desc("0"));
            case VALUE_ASC -> List.of(Sort.asc("1"));
            case VALUE_DESC -> List.of(new Sort("1", true, Sort.Nulls.LAST));
        };
        sortTable(rows, order, Integer::parseInt);
        ValueFormatter formatter = new ValueFormatter(locale);
        truncated |= rows.size() > MAX_CHART_POINTS;
        return new ChartData(rows.stream().limit(MAX_CHART_POINTS).filter(r -> r[1] instanceof BigDecimal)
                .map(r -> new ChartData.Point(r[0], r[0] == null ? "-" : formatter.format(r[0], label.format()),
                        ((BigDecimal) r[1]).doubleValue())).toList(), truncated);
    }

    // ---- maintenance ----

    /** The condition "column equals value" for a value that came from this report. */
    public static Condition equalTo(String column, Object value) {
        return value == null ? Condition.of(column, Operator.IS_NULL)
                : Condition.of(column, Operator.EQ, value instanceof BigDecimal n ? n.toPlainString()
                        : value.toString());
    }

    /** Removes whatever no longer fits the report, such as columns dropped since the state was saved. */
    public ReportState repair(ReportState saved) {
        ReportState s = saved.withComputations(List.of());
        for (Computation c : saved.computations()) {
            ReportState next = s.withComputations(append(s.computations(), c));
            s = works(() -> columns(next)) ? next : s;
        }
        Map<String, ColumnInfo> known = byId(s);
        s = s.withColumns(s.columns().stream().filter(known::containsKey).distinct().toList())
                .withSorts(s.sorts().stream().filter(x -> known.containsKey(x.column())).toList())
                .withBreaks(s.breaks().stream().filter(x -> known.containsKey(x.column())).toList())
                .withAggregates(s.aggregates().stream().filter(x -> known.containsKey(x.column())
                        && x.function().supports(known.get(x.column()).type())).toList());
        LocalDateTime now = LocalDateTime.now();
        s = s.withHighlights(s.highlights().stream().filter(h -> works(() -> condition(h.condition(), known, now)))
                .toList());
        ReportState plain = s.withFilters(List.of());
        s = s.withFilters(s.filters().stream()
                .filter(f -> works(() -> query(plain.withFilters(List.of(f.withEnabled(true)))))).toList());
        if (s.columns().isEmpty()) {
            s = s.withColumns(definition.initialState().columns());
        }
        ChartSpec chart = s.chart();
        if (chart != null && !(known.containsKey(chart.label())
                && (chart.value() == null || known.containsKey(chart.value())))) {
            s = s.withChart(null);
        }
        if (s.groupBy() != null && !(known.keySet().containsAll(s.groupBy().columns())
                && usable(s.groupBy().measures(), known))) {
            s = s.withGroupBy(null);
        }
        if (s.pivot() != null && !(known.keySet().containsAll(s.pivot().pivotColumns())
                && known.keySet().containsAll(s.pivot().rowColumns()) && usable(s.pivot().measures(), known))) {
            s = s.withPivot(null);
        }
        return s;
    }

    private static boolean usable(List<Measure> measures, Map<String, ColumnInfo> known) {
        return measures.stream().allMatch(m -> m.column() == null || known.containsKey(m.column())
                && m.function().supports(known.get(m.column()).type()));
    }

    private static boolean works(Runnable check) {
        try {
            check.run();
            return true;
        } catch (ReportException e) {
            return false;
        }
    }

    private static <T> List<T> append(List<T> list, T item) {
        List<T> copy = new ArrayList<>(list);
        copy.add(item);
        return copy;
    }

    /** The control breaks of a state as text, such as "Project: Bug Tracker". */
    public String breakLabel(ReportState state, List<Object> key, ValueFormatter formatter) {
        Map<String, ColumnInfo> columns = byId(state);
        List<String> parts = new ArrayList<>();
        int i = 0;
        for (String id : state.activeBreaks()) {
            parts.add(columns.get(id).label() + ": " + (key.get(i) == null ? "-"
                    : formatter.format(key.get(i), columns.get(id).format())));
            i++;
        }
        return String.join(", ", parts);
    }
}
