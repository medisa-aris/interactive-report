package org.vaadin.addons.interactivereport.engine;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.vaadin.addons.interactivereport.engine.expr.Expr;
import org.vaadin.addons.interactivereport.engine.expr.Exprs;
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
    private static final int[][] PERIODS = {{-6, 0}, {-29, 0}, {-364, 0}, {0, 6}, {0, 29}};

    private final ReportDefinition definition;
    private final ReportEngine engine;
    private final ReportState state;
    private final Map<String, List<BigDecimal>> automaticLimits = new ConcurrentHashMap<>();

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

    /** The most frequent values of a column, given the other filters. */
    public List<Choice> values(SmartFilterState s, String column, String containing, int limit) {
        List<Restriction> restrictions = new ArrayList<>(restrictions(s, column));
        boolean text = definition.column(column).type() == ColumnType.TEXT;
        if (containing != null && text) {
            restrictions.add(Restriction.of(Condition.of(column, Operator.CONTAINS, containing)));
        }
        return definition.source().topValues(engine.query(state, restrictions), column, limit).stream()
                .map(r -> new Choice(valueKey(r[0]), ((BigDecimal) r[1]).longValue())).toList();
    }

    private static String valueKey(Object value) {
        return value == null ? NULL : "=" + (value instanceof BigDecimal n ? n.toPlainString() : value);
    }

    /** Ranges of a number with their counts; empty ranges are left out. */
    public List<Choice> ranges(SmartFilterState s, String column, List<BigDecimal> limits) {
        List<BigDecimal> cuts = limits != null ? limits : automaticLimits.computeIfAbsent(column, this::findLimits);
        if (cuts.isEmpty()) {
            return values(s, column, null, 10);
        }
        Map<Integer, Long> counts = buckets(s, column, cuts.stream().map(c -> (Object) c).toList());
        List<Choice> result = new ArrayList<>();
        for (int i = 0; i <= cuts.size(); i++) {
            if (counts.containsKey(i)) {
                result.add(new Choice((i == 0 ? "" : cuts.get(i - 1).toPlainString()) + ".."
                        + (i == cuts.size() ? "" : cuts.get(i).toPlainString()), counts.get(i)));
            }
        }
        return result;
    }

    /** Periods around today with their counts; empty periods are left out. */
    public List<Choice> periods(SmartFilterState s, String column) {
        LocalDate today = LocalDate.now();
        ColumnType type = definition.column(column).type();
        List<Integer> days = java.util.Arrays.stream(PERIODS).flatMap(p -> java.util.stream.Stream.of(p[0], p[1] + 1))
                .distinct().sorted().toList();
        Map<Integer, Long> counts = buckets(s, column, days.stream().map(d -> type.normalize(today.plusDays(d)))
                .toList());
        List<Choice> result = new ArrayList<>();
        for (int[] p : PERIODS) {
            long n = 0;
            for (int i = days.indexOf(p[0]) + 1; i <= days.indexOf(p[1] + 1); i++) {
                n += counts.getOrDefault(i, 0L);
            }
            if (n > 0) {
                result.add(new Choice(p[0] + ".." + p[1], n));
            }
        }
        return result;
    }

    /** Counts rows between the sorted cuts in one pass: bucket 0 is below the first cut, and so on. */
    private Map<Integer, Long> buckets(SmartFilterState s, String column, List<Object> cuts) {
        Expr col = new Expr.Column(column, definition.column(column).type());
        List<Expr.Case.When> whens = new ArrayList<>();
        for (int i = 0; i < cuts.size(); i++) {
            whens.add(new Expr.Case.When(Exprs.compare("<", col, Exprs.literal(cuts.get(i))),
                    Exprs.literal(BigDecimal.valueOf(i))));
        }
        whens.add(new Expr.Case.When(Exprs.not(new Expr.IsNull(col)), Exprs.literal(BigDecimal.valueOf(cuts.size()))));
        ReportQuery query = engine.query(state, restrictions(s, column));
        Map<String, Expr> computed = new LinkedHashMap<>(query.computed());
        computed.put(BUCKET, Exprs.caseWhen(whens, null));
        Map<Integer, Long> result = new LinkedHashMap<>();
        definition.source().group(new ReportQuery(computed, query.where(), query.sorts(), query.asOf()),
                List.of(BUCKET), List.of(new Measurement(AggregateFunction.COUNT, null)), cuts.size() + 2)
                .stream().filter(r -> r[0] != null)
                .forEach(r -> result.put(((BigDecimal) r[0]).intValue(), ((BigDecimal) r[1]).longValue()));
        return result;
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
        BigDecimal step = java.util.stream.Stream.of("1", "2", "2.5", "5", "10").map(x -> unit.multiply(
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
