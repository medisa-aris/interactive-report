package org.vaadin.addons.interactivereport.model;

import java.util.Collections;
import java.util.Map;

/**
 * One row of data.
 *
 * @param values normalised values by column id, computed columns included
 * @param item   the original Java object, or null when the data comes from SQL
 */
public record ReportRow(Map<String, Object> values, Object item) {
    public ReportRow {
        values = Collections.unmodifiableMap(values);
    }

    /** The value of a column. An unknown id is an error, because null would look like an empty value. */
    public Object get(String column) {
        if (!values.containsKey(column)) {
            throw new IllegalArgumentException("No column " + column + " in " + values.keySet());
        }
        return values.get(column);
    }
}
