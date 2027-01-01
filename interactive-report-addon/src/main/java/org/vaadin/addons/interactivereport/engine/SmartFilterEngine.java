package org.vaadin.addons.interactivereport.engine;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.vaadin.addons.interactivereport.engine.expr.Expr;
import org.vaadin.addons.interactivereport.engine.expr.Exprs;
import org.vaadin.addons.interactivereport.filter.SmartFilter;
import org.vaadin.addons.interactivereport.filter.SmartFilterState;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.Condition;
import org.vaadin.addons.interactivereport.model.Operator;
import org.vaadin.addons.interactivereport.model.ReportState;

/**
 * Finds filter choices in the data and counts the rows behind them. Choices are keys:
 * {@code =Open} for a value, {@code null} for an empty one, {@code 200..1000} for a range and {@code -7..0} for a
 * period in days from today.
 */
public final class SmartFilterEngine {
    private static final String BUCKET = "ir_bucket";
    private static final String NULL = "null";
    private static final Object NULL_VALUE = new Object();
    private static final int[][] PERIODS = {{-6, 0}, {-29, 0}, {-364, 0}, {0, 6}, {0, 29}};
    /** The days where one of the periods starts or has ended. */
    private static final List<Integer> DAYS = Arrays.stream(PERIODS).flatMap(p -> Stream.of(p[0], p[1] + 1)).distinct()
            .sorted().toList();

    /** Columns with at least this many values are searched in the database instead of in a remembered list. */
    private static final int LONG_LIST = 500;
    /** The most combinations of values that one query may count. */
    private static final int COMBINATIONS = 10_000;
    private static final int REMEMBERED = 200;
    private static final Duration AGE = Duration.ofSeconds(60);

    private final ReportDefinition definition;
    private final ReportEngine engine;
    private final ReportState state;
    private final Map<String, List<BigDecimal>> automaticLimits = new ConcurrentHashMap<>();

    /** How many values a column has, as far as seen; LONG_LIST or more when they were not all read. */
    private final Map<String, Integer> sizes = new ConcurrentHashMap<>();
    private final Map<Key, Listing> lists = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Listing> eldest) {
            return size() > REMEMBERED;
        }
    });

    private record Key(String column, List<Restriction> restrictions) {
    }

    /** The choices of a column, all of them when complete, most frequent first for values. */
    private record Listing(List<Choice> choices, boolean complete, Instant at) {
    }

    /** A choice and the number of rows it leaves. */
    public record Choice(String key, long count) {
    }

    public SmartFilterEngine(ReportDefinition definition) {
        this.definition = definition;
        this.engine = new ReportEngine(definition);
        // Only the columns matter here: the filters come from the smart filter state.
        this.state = ReportState.of(definition.columns().stream().filter(ReportColumn::available)
                .map(ReportColumn::id).toList());
    }

    public ReportDefinition definition() {
        return definition;
    }

    /** The conditions that belong to the state, leaving out one column when it is not null. */
    public List<Restriction> restrictions(SmartFilterState s, String except) {
        List<Restriction> result = new ArrayList<>();
        s.selected().forEach((column, keys) -> {
            if (!column.equals(except)) {
                result.add(Restriction.anyOf(merged(column, keys)));
            }
        });
        s.texts().forEach(t -> result.add(Restriction.search(t)));
        return result;
    }

    /** Several values become one IN condition, which databases handle better than a long list of ORs. */
    private List<List<Condition>> merged(String column, List<String> keys) {
        List<List<Condition>> result = new ArrayList<>();
        List<String> values = keys.stream().filter(k -> k.startsWith("=")).map(k -> k.substring(1)).toList();
        ColumnType type = definition.column(column).type();
        if (values.size() > 1 && type != ColumnType.BOOLEAN) {
            result.add(List.of(new Condition(column, Operator.IN, values)));
        } else {
            values.forEach(v -> result.add(List.of(Condition.of(column, Operator.EQ, v))));
        }
        keys.stream().filter(k -> !k.startsWith("=")).forEach(k -> result.add(conditions(column, k)));
        return result;
    }

    /** What a key stands for. Keys can come from a page address, so they are checked. */
    private List<Condition> conditions(String column, String key) {
        if (key.equals(NULL)) {
            return List.of(Condition.of(column, Operator.IS_NULL));
        }
        int dots = key.indexOf("..");
        if (dots < 0) {
            throw new ReportException("'" + key + "' is not a valid filter");
        }
        String from = key.substring(0, dots);
        String to = key.substring(dots + 2);
        if (definition.column(column).type().isTemporal()) {
            try {
                LocalDate today = LocalDate.now();
                return List.of(Condition.of(column, Operator.GE, today.plusDays(Integer.parseInt(from)).toString()),
                        Condition.of(column, Operator.LT, today.plusDays(Integer.parseInt(to) + 1L).toString()));
            } catch (NumberFormatException e) {
                throw new ReportException("'" + key + "' is not a valid filter");
            }
        }
        List<Condition> result = new ArrayList<>();
        if (!from.isEmpty()) {
            result.add(Condition.of(column, Operator.GE, from));
        }
        if (!to.isEmpty()) {
            result.add(Condition.of(column, Operator.LT, to));
        }
        if (result.isEmpty()) {
            throw new ReportException("'" + key + "' is not a valid filter");
        }
        return result;
    }

    /** Forgets the counts. Call this after the data changed. */
    public void dataChanged() {
        lists.clear();
    }

    /**
     * The choices of a column with their counts, given the filters on the other columns.
     *
     * @param containing only values with this text, or null
     * @param limit      the most values to return; ranges and periods are always complete
     */
    public List<Choice> choices(SmartFilterState s, SmartFilter filter, String containing, int limit) {
        String column = filter.column().id();
        List<Restriction> restrictions = restrictions(s, column);
        Listing list = known(column, restrictions);
        if (list == null) {
            list = read(filter, restrictions);
        }
        List<Choice> all = list.choices();
        if (cuts(filter) != null) {
            return all;
        }
        if (containing != null && definition.column(column).type() == ColumnType.TEXT) {
            if (!list.complete()) {
                List<Restriction> narrowed = new ArrayList<>(restrictions);
                narrowed.add(Restriction.of(Condition.of(column, Operator.CONTAINS, containing)));
                return values(narrowed, column, limit);
            }
            String wanted = containing.toUpperCase(Locale.ROOT);
            all = all.stream().filter(c -> c.key().startsWith("=")
                    && c.key().substring(1).toUpperCase(Locale.ROOT).contains(wanted)).toList();
        }
        return all.size() > limit ? all.subList(0, limit) : all;
    }

    /**
     * Counts the choices of several columns in a few queries. Columns without a filter of their own have the same
     * conditions, so one query can group by several of them and the counts are added up here. The columns are spread
     * over as many queries as can run at the same time.
     */
    public void prepare(SmartFilterState s, List<SmartFilter> filters) {
        List<Restriction> restrictions = restrictions(s, null);
        int most = definition.source().parallel() ? Parallel.THREADS : 1;
        List<Runnable> queries = new ArrayList<>();
        List<List<SmartFilter>> batches = new ArrayList<>();
        filters.stream().filter(f -> s.selected(f.column().id()).isEmpty() && known(f.column().id(), restrictions)
                == null).sorted(Comparator.comparingInt(this::size).reversed()).forEach(f -> {
                    if (size(f) >= LONG_LIST) {
                        queries.add(() -> read(f, restrictions));
                        return;
                    }
                    List<SmartFilter> smallest = batches.size() < most ? null
                            : batches.stream().min(Comparator.comparingLong(this::combinations)).orElseThrow();
                    if (smallest == null || combinations(smallest) * size(f) > COMBINATIONS) {
                        smallest = new ArrayList<>();
                        batches.add(smallest);
                    }
                    smallest.add(f);
                });
        batches.forEach(b -> queries.add(() -> read(b, restrictions)));
        Parallel.run(definition.source(), queries.stream().<Supplier<Object>>map(q -> () -> {
            q.run();
            return true;
        }).toList());
    }

    /** The number of choices, or LONG_LIST when that is not known yet. */
    private int size(SmartFilter f) {
        List<Object> cuts = cuts(f);
        return cuts != null ? cuts.size() + 2 : sizes.getOrDefault(f.column().id(), LONG_LIST);
    }

    private long combinations(List<SmartFilter> filters) {
        return filters.stream().mapToLong(this::size).reduce(1, (x, y) -> x * y);
    }

    private Listing known(String column, List<Restriction> restrictions) {
        Listing list = lists.get(new Key(column, restrictions));
        return list != null && list.at().isAfter(Instant.now().minus(AGE)) ? list : null;
    }

    private Listing remember(SmartFilter f, List<Restriction> restrictions, List<Choice> choices, boolean complete) {
        Listing list = new Listing(choices, complete, Instant.now());
        lists.put(new Key(f.column().id(), restrictions), list);
        if (cuts(f) == null) {
            sizes.merge(f.column().id(), complete ? Math.max(1, choices.size()) : LONG_LIST, Math::max);
        }
        return list;
    }

    private Listing read(SmartFilter f, List<Restriction> restrictions) {
        if (cuts(f) != null) {
            read(List.of(f), restrictions);
            return lists.get(new Key(f.column().id(), restrictions));
        }
        List<Choice> values = values(restrictions, f.column().id(), LONG_LIST);
        return remember(f, restrictions, values, values.size() < LONG_LIST);
    }

    /** One query for several columns. */
    private void read(List<SmartFilter> filters, List<Restriction> restrictions) {
        ReportQuery query = engine.query(state, restrictions);
        Map<String, Expr> computed = new LinkedHashMap<>(query.computed());
        List<String> keys = new ArrayList<>();
        for (SmartFilter f : filters) {
            List<Object> cuts = cuts(f);
            if (cuts == null) {
                keys.add(f.column().id());
            } else {
                keys.add(BUCKET + keys.size());
                computed.put(keys.getLast(), bucket(f.column(), cuts));
            }
        }
        List<Object[]> rows = definition.source().group(new ReportQuery(computed, query.where(), query.sorts(),
                query.asOf()), keys, List.of(new Measurement(AggregateFunction.COUNT, null)), COMBINATIONS + 1);
        if (rows.size() > COMBINATIONS) {
            // More values than seen before, so the counts are not complete.
            filters.forEach(f -> sizes.put(f.column().id(), LONG_LIST));
            filters.forEach(f -> read(f, restrictions));
            return;
        }
        for (int i = 0; i < keys.size(); i++) {
            Map<Object, Long> counts = new HashMap<>();
            for (Object[] row : rows) {
                counts.merge(row[i] == null ? NULL_VALUE : row[i], ((BigDecimal) row[keys.size()]).longValue(),
                        Long::sum);
            }
            remember(filters.get(i), restrictions, choices(filters.get(i), counts), true);
        }
    }

    private List<Choice> choices(SmartFilter f, Map<Object, Long> counts) {
        if (cuts(f) == null) {
            return counts.entrySet().stream().map(e -> new Choice(valueKey(e.getKey() == NULL_VALUE ? null
                    : e.getKey()), e.getValue())).sorted(Comparator.comparingLong(Choice::count).reversed()
                            .thenComparing(c -> c.key().equals(NULL)).thenComparing(Choice::key)).toList();
        }
        Map<Integer, Long> buckets = new HashMap<>();
        counts.forEach((k, n) -> {
            if (k != NULL_VALUE) {
                buckets.put(((BigDecimal) k).intValue(), n);
            }
        });
        return f.kind() == SmartFilter.Kind.PERIODS ? periods(buckets) : ranges(cuts(f), buckets);
    }

    private List<Choice> values(List<Restriction> restrictions, String column, int limit) {
        return definition.source().topValues(engine.query(state, restrictions), column, limit).stream()
                .map(r -> new Choice(valueKey(r[0]), ((BigDecimal) r[1]).longValue())).toList();
    }

    private static String valueKey(Object value) {
        return value == null ? NULL : "=" + (value instanceof BigDecimal n ? n.toPlainString() : value);
    }

    /** The sorted limits between the choices, or null when the values themselves are the choices. */
    private List<Object> cuts(SmartFilter f) {
        String column = f.column().id();
        return switch (f.kind()) {
            case VALUES -> null;
            case RANGES -> {
                List<BigDecimal> limits = f.ranges() != null ? f.ranges()
                        : automaticLimits.computeIfAbsent(column, this::findLimits);
                yield limits.isEmpty() ? null : List.copyOf(limits);
            }
            case PERIODS -> DAYS.stream().map(d -> f.column().type().normalize(LocalDate.now().plusDays(d))).toList();
        };
    }

    /** Ranges of a number; empty ranges are left out. */
    private static List<Choice> ranges(List<Object> cuts, Map<Integer, Long> counts) {
        List<Choice> result = new ArrayList<>();
        for (int i = 0; i <= cuts.size(); i++) {
            if (counts.containsKey(i)) {
                result.add(new Choice((i == 0 ? "" : ((BigDecimal) cuts.get(i - 1)).toPlainString()) + ".."
                        + (i == cuts.size() ? "" : ((BigDecimal) cuts.get(i)).toPlainString()), counts.get(i)));
            }
        }
        return result;
    }

    /** Periods around today; empty periods are left out. */
    private static List<Choice> periods(Map<Integer, Long> counts) {
        List<Choice> result = new ArrayList<>();
        for (int[] p : PERIODS) {
            long n = 0;
            for (int i = DAYS.indexOf(p[0]) + 1; i <= DAYS.indexOf(p[1] + 1); i++) {
                n += counts.getOrDefault(i, 0L);
            }
            if (n > 0) {
                result.add(new Choice(p[0] + ".." + p[1], n));
            }
        }
        return result;
    }

    /** The number of the range between the sorted cuts: 0 is below the first cut, and so on. */
    private static Expr bucket(ReportColumn column, List<Object> cuts) {
        Expr col = new Expr.Column(column.id(), column.type());
        List<Expr.Case.When> whens = new ArrayList<>();
        for (int i = 0; i < cuts.size(); i++) {
            whens.add(new Expr.Case.When(Exprs.compare("<", col, Exprs.literal(cuts.get(i))),
                    Exprs.literal(BigDecimal.valueOf(i))));
        }
        whens.add(new Expr.Case.When(Exprs.not(new Expr.IsNull(col)), Exprs.literal(BigDecimal.valueOf(cuts.size()))));
        return Exprs.caseWhen(whens, null);
    }

    /** About four ranges with round limits between the smallest and the largest value. */
    private List<BigDecimal> findLimits(String column) {
        Object[] r = definition.source().group(engine.query(state, List.of()), List.of(),
                List.of(new Measurement(AggregateFunction.MIN, column), new Measurement(AggregateFunction.MAX, column)),
                1).getFirst();
        return r[0] == null ? List.of() : roundLimits((BigDecimal) r[0], (BigDecimal) r[1]);
    }

    static List<BigDecimal> roundLimits(BigDecimal min, BigDecimal max) {
        BigDecimal span = max.subtract(min);
        if (span.signum() == 0) {
            return List.of();
        }
        BigDecimal rough = span.divide(BigDecimal.valueOf(4), MathContext.DECIMAL32);
        BigDecimal unit = BigDecimal.ONE.scaleByPowerOfTen(rough.precision() - rough.scale() - 1);
        BigDecimal step = Stream.of("1", "2", "2.5", "5", "10").map(x -> unit.multiply(
                new BigDecimal(x))).filter(x -> x.compareTo(rough) >= 0).findFirst().orElseThrow();
        List<BigDecimal> limits = new ArrayList<>();
        BigDecimal at = min.divide(step, 0, RoundingMode.FLOOR).add(BigDecimal.ONE).multiply(step);
        while (at.compareTo(max) <= 0) {
            limits.add(ColumnType.canonical(at));
            at = at.add(step);
        }
        return limits;
    }
}
