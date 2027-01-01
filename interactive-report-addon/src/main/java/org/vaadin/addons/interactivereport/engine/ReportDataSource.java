package org.vaadin.addons.interactivereport.engine;

import java.util.List;
import java.util.function.Consumer;
import org.vaadin.addons.interactivereport.model.ReportRow;

/**
 * Where a report gets its data. Implementations must be safe for use by several threads.
 *
 * @see org.vaadin.addons.interactivereport.engine.memory.ItemsReportSource
 * @see org.vaadin.addons.interactivereport.engine.jdbc.SqlReportSource
 */
public interface ReportDataSource {

    /** The columns, in their default order. */
    List<SourceColumn> columns();

    /** One page of rows. */
    List<ReportRow> fetch(ReportQuery query, long offset, int limit);

    /** Number of matching rows, counting no further than {@code max}. */
    long count(ReportQuery query, long max);

    /**
     * Groups the matching rows.
     *
     * @param keys     columns to group by; empty for a single group with all rows
     * @param measures aggregates to calculate per group
     * @param limit    maximum number of groups
     * @return one array per group: the key values followed by the measures, ordered by key with nulls last
     */
    List<Object[]> group(ReportQuery query, List<String> keys, List<Measurement> measures, int limit);

    /** Passes up to {@code limit} rows to the consumer without keeping them in memory. */
    void forEach(ReportQuery query, long limit, Consumer<ReportRow> consumer);

    /**
     * The most frequent values of a column.
     *
     * @return pairs of value and number of rows, most frequent first
     */
    List<Object[]> topValues(ReportQuery query, String column, int limit);

    /** Whether it pays to run several queries at the same time. */
    default boolean parallel() {
        return false;
    }

    /** Whether {@link ReportQuery#asOf()} is honoured. */
    default boolean supportsFlashback() {
        return false;
    }
}
