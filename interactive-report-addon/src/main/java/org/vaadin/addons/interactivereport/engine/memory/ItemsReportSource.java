package org.vaadin.addons.interactivereport.engine.memory;

import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.vaadin.addons.interactivereport.engine.Measurement;
import org.vaadin.addons.interactivereport.engine.ReportDataSource;
import org.vaadin.addons.interactivereport.engine.ReportQuery;
import org.vaadin.addons.interactivereport.engine.SourceColumn;
import org.vaadin.addons.interactivereport.engine.expr.Evaluator;
import org.vaadin.addons.interactivereport.engine.expr.Expr;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.ReportRow;
import org.vaadin.addons.interactivereport.model.Sort;

/**
 * Reports on Java objects held in memory. All work is done in Java, which suits up to some tens of thousands of rows.
 *
 * @param <T> record or bean type
 */
public final class ItemsReportSource<T> implements ReportDataSource {

    private final Function<Instant, ? extends Collection<T>> items;
    private final boolean history;
    private final Map<String, Property<T>> properties = new LinkedHashMap<>();

    private record Property<T>(ColumnType type, Function<T, ?> getter) {
    }

    private ItemsReportSource(Function<Instant, ? extends Collection<T>> items, boolean history) {
        this.items = items;
        this.history = history;
    }

    /** Uses the components of a record, or the readable properties of a bean, as columns. */
    public static <T> ItemsReportSource<T> of(Class<T> type, Supplier<? extends Collection<T>> items) {
        return new ItemsReportSource<T>(asOf -> items.get(), false).introspect(type);
    }

    /**
     * Like {@link #of}, with flashback.
     *
     * @param items returns the data as it was at the given moment, which is now unless a user looks back
     */
    public static <T> ItemsReportSource<T> withHistory(Class<T> type,
            Function<Instant, ? extends Collection<T>> items) {
        return new ItemsReportSource<>(items, true).introspect(type);
    }

    /** Starts without columns; add them with {@link #column}. */
    public static <T> ItemsReportSource<T> empty(Supplier<? extends Collection<T>> items) {
        return new ItemsReportSource<>(asOf -> items.get(), false);
    }

    /** Adds or replaces a column. Call this before the source is used. */
    public ItemsReportSource<T> column(String id, ColumnType type, Function<T, ?> getter) {
        properties.put(id, new Property<>(type, getter));
        return this;
    }

    private ItemsReportSource<T> introspect(Class<T> type) {
        try {
            if (type.isRecord()) {
                for (RecordComponent c : type.getRecordComponents()) {
                    add(c.getName(), c.getType(), c.getAccessor());
                }
            } else {
                for (PropertyDescriptor p : Introspector.getBeanInfo(type, Object.class).getPropertyDescriptors()) {
                    if (p.getReadMethod() != null) {
                        add(p.getName(), p.getPropertyType(), p.getReadMethod());
                    }
                }
            }
        } catch (java.beans.IntrospectionException e) {
            throw new IllegalArgumentException(e);
        }
        return this;
    }

    private void add(String name, Class<?> type, Method getter) {
        getter.trySetAccessible();
        column(name, ColumnType.of(type), item -> {
            try {
                return getter.invoke(item);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot read " + name, e);
            }
        });
    }

    @Override
    public List<SourceColumn> columns() {
        return properties.entrySet().stream().map(e -> new SourceColumn(e.getKey(), e.getValue().type())).toList();
    }

    @Override
    public boolean supportsFlashback() {
        return history;
    }

    private Stream<ReportRow> rows(ReportQuery query) {
        Evaluator evaluator = new Evaluator();
        return items.apply(query.asOf() == null ? Instant.now() : query.asOf()).stream().map(item -> {
            Map<String, Object> values = new HashMap<>();
            properties.forEach((id, p) -> values.put(id, p.type().normalize(p.getter().apply(item))));
            query.computed().forEach((id, expr) -> values.put(id, evaluator.eval(expr, values::get)));
            return new ReportRow(values, item);
        }).filter(row -> evaluator.test(query.where(), row::get));
    }

    private Stream<ReportRow> sorted(ReportQuery query) {
        Comparator<ReportRow> order = null;
        for (Sort s : query.sorts()) {
            Comparator<Object> values = s.descending() ? (a, b) -> Evaluator.compare(b, a) : Evaluator::compare;
            Comparator<ReportRow> c = Comparator.comparing(row -> row.get(s.column()),
                    s.nullsFirst() ? Comparator.nullsFirst(values) : Comparator.nullsLast(values));
            order = order == null ? c : order.thenComparing(c);
        }
        return order == null ? rows(query) : rows(query).sorted(order);
    }

    @Override
    public List<ReportRow> fetch(ReportQuery query, long offset, int limit) {
        return sorted(query).skip(offset).limit(limit).toList();
    }

    @Override
    public long count(ReportQuery query, long max) {
        return rows(query).limit(max).count();
    }

    @Override
    public void forEach(ReportQuery query, long limit, Consumer<ReportRow> consumer) {
        sorted(query).limit(limit).forEach(consumer);
    }

    @Override
    public List<Object[]> group(ReportQuery query, List<String> keys, List<Measurement> measures, int limit) {
        Map<List<Object>, List<ReportRow>> groups = new HashMap<>();
        rows(query).forEach(row -> groups.computeIfAbsent(keys.stream().map(row::get).toList(),
                k -> new ArrayList<>()).add(row));
        if (keys.isEmpty() && groups.isEmpty()) {
            groups.put(List.of(), List.of());
        }
        Comparator<Object> byValue = Comparator.nullsLast(Evaluator::compare);
        return groups.entrySet().stream().sorted((a, b) -> {
            for (int i = 0; i < keys.size(); i++) {
                int c = byValue.compare(a.getKey().get(i), b.getKey().get(i));
                if (c != 0) {
                    return c;
                }
            }
            return 0;
        }).limit(limit).map(e -> {
            Object[] result = Arrays.copyOf(e.getKey().toArray(), keys.size() + measures.size());
            for (int i = 0; i < measures.size(); i++) {
                result[keys.size() + i] = aggregate(measures.get(i), e.getValue());
            }
            return result;
        }).toList();
    }

    @Override
    public List<Object[]> topValues(ReportQuery query, String column, int limit) {
        List<Object[]> all = new ArrayList<>(group(query, List.of(column),
                List.of(new Measurement(AggregateFunction.COUNT, null)), Integer.MAX_VALUE));
        all.sort(Comparator.comparing((Object[] r) -> (BigDecimal) r[1]).reversed());
        return all.size() > limit ? all.subList(0, limit) : all;
    }

    private static Object aggregate(Measurement m, List<ReportRow> rows) {
        if (m.column() == null) {
            return ColumnType.NUMBER.normalize(rows.size());
        }
        List<Object> values = rows.stream().map(r -> r.get(m.column())).filter(v -> v != null).toList();
        return switch (m.function().base()) {
            case COUNT -> ColumnType.NUMBER.normalize(values.size());
            case COUNT_DISTINCT -> ColumnType.NUMBER.normalize(new HashSet<>(values).size());
            case MIN -> values.stream().min(Evaluator::compare).orElse(null);
            case MAX -> values.stream().max(Evaluator::compare).orElse(null);
            case SUM -> values.isEmpty() ? null : ColumnType.canonical(sum(values));
            case AVG -> values.isEmpty() ? null : ColumnType.canonical(
                    sum(values).divide(BigDecimal.valueOf(values.size()), MathContext.DECIMAL128));
            case MEDIAN -> median(values);
            default -> throw new IllegalStateException();
        };
    }

    private static BigDecimal sum(List<Object> values) {
        return values.stream().map(BigDecimal.class::cast).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal median(List<Object> values) {
        if (values.isEmpty()) {
            return null;
        }
        List<BigDecimal> sorted = values.stream().map(BigDecimal.class::cast).sorted().toList();
        int mid = sorted.size() / 2;
        return ColumnType.canonical(sorted.size() % 2 == 1 ? sorted.get(mid)
                : sorted.get(mid - 1).add(sorted.get(mid)).divide(BigDecimal.TWO));
    }
}
