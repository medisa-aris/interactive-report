package org.vaadin.addons.interactivereport.engine;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.vaadin.addons.interactivereport.model.ReportState;

/**
 * What the developer decides about a report: its data, columns and limits. It has no user interface, so scheduled
 * jobs can use it too. Configure it once; after that it may be shared between users.
 */
public final class ReportDefinition {
    private final String key;
    private final String title;
    private final ReportDataSource source;
    private final Map<String, ReportColumn> columns = new LinkedHashMap<>();
    private List<String> rowKey = List.of();
    private long maxRows = 10_000_000;
    private int maxExportRows = 50_000;
    private ReportState initialState;

    /**
     * @param key   identifies the report in the store of saved reports; must stay the same between releases
     * @param title used for downloads and emails
     */
    public ReportDefinition(String key, String title, ReportDataSource source) {
        this.key = key;
        this.title = title;
        this.source = source;
        source.columns().forEach(c -> columns.put(c.id(), new ReportColumn(c)));
    }

    public String key() {
        return key;
    }

    public String title() {
        return title;
    }

    public ReportDataSource source() {
        return source;
    }

    public Collection<ReportColumn> columns() {
        return Collections.unmodifiableCollection(columns.values());
    }

    /** Settings of one column. */
    public ReportColumn column(String id) {
        ReportColumn c = columns.get(id);
        if (c == null) {
            throw new IllegalArgumentException("No column " + id + "; available: " + columns.keySet());
        }
        return c;
    }

    /**
     * Columns that identify a row. They break ties when sorting, so that no row appears on two pages. Without a key
     * all columns are used for this, which is slower on large tables.
     */
    public ReportDefinition rowKey(String... ids) {
        for (String id : ids) {
            column(id);
        }
        rowKey = List.of(ids);
        return this;
    }

    /** The columns given to {@link #rowKey}. */
    public List<String> keyColumns() {
        return rowKey;
    }

    List<String> tieBreakers() {
        return rowKey.isEmpty() ? List.copyOf(columns.keySet()) : rowKey;
    }

    public long maxRows() {
        return maxRows;
    }

    /** The most rows a user can page through. Totals always cover all rows. */
    public ReportDefinition maxRows(long value) {
        maxRows = value;
        return this;
    }

    public int maxExportRows() {
        return maxExportRows;
    }

    /** The most rows in one download or email. */
    public ReportDefinition maxExportRows(int value) {
        maxExportRows = value;
        return this;
    }

    /** The report before anyone saves a primary report. */
    public ReportState initialState() {
        return initialState != null ? initialState : ReportState.of(columns.values().stream()
                .filter(c -> c.available() && c.visible()).map(ReportColumn::id).toList());
    }

    public ReportDefinition initialState(ReportState value) {
        initialState = value;
        return this;
    }
}
