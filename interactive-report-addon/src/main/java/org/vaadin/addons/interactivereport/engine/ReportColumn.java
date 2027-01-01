package org.vaadin.addons.interactivereport.engine;

import java.util.Locale;
import org.vaadin.addons.interactivereport.model.ColumnType;

/** Developer settings of one source column. */
public final class ReportColumn {
    private final String id;
    private final ColumnType type;
    private String label;
    private String format;
    private String helpText;
    private String group;
    private boolean visible = true;
    private boolean available = true;
    private boolean sortable = true;
    private boolean filterable = true;
    private boolean searchable = true;

    ReportColumn(SourceColumn source) {
        this.id = source.id();
        this.type = source.type();
        this.label = humanize(source.id());
    }

    /** assignedTo and assigned_to → Assigned To. */
    static String humanize(String id) {
        StringBuilder out = new StringBuilder();
        for (String word : id.replaceAll("([a-z0-9])([A-Z])", "$1_$2").split("_+")) {
            if (!word.isEmpty()) {
                out.append(out.isEmpty() ? "" : " ").append(word.equalsIgnoreCase("id") ? "ID"
                        : word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return out.toString();
    }

    public String id() {
        return id;
    }

    public ColumnType type() {
        return type;
    }

    public String label() {
        return label;
    }

    /** Heading of the column. */
    public ReportColumn label(String value) {
        label = value;
        return this;
    }

    public String format() {
        return format;
    }

    /** A {@link java.text.DecimalFormat} or {@link java.time.format.DateTimeFormatter} pattern. */
    public ReportColumn format(String pattern) {
        ValueFormatter.check(type, pattern);
        format = pattern;
        return this;
    }

    public String helpText() {
        return helpText;
    }

    /** Explanation shown in the column heading menu. */
    public ReportColumn helpText(String value) {
        helpText = value;
        return this;
    }

    public String group() {
        return group;
    }

    /** Heading above this column, shared with its neighbours of the same group. */
    public ReportColumn group(String value) {
        group = value;
        return this;
    }

    public boolean visible() {
        return visible;
    }

    /** Leaves the column out of the initial report; users can still add it. */
    public ReportColumn hidden() {
        visible = false;
        return this;
    }

    public boolean available() {
        return available;
    }

    /** Keeps the column away from users entirely; it stays readable through {@code ReportRow}. */
    public ReportColumn internal() {
        available = false;
        return this;
    }

    public boolean sortable() {
        return sortable;
    }

    public ReportColumn sortable(boolean value) {
        sortable = value;
        return this;
    }

    public boolean filterable() {
        return filterable;
    }

    public ReportColumn filterable(boolean value) {
        filterable = value;
        return this;
    }

    public boolean searchable() {
        return searchable && available;
    }

    /** Whether the search field looks at this column. */
    public ReportColumn searchable(boolean value) {
        searchable = value;
        return this;
    }
}
