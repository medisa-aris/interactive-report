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

    public Object get(String column) {
        return values.get(column);
    }
}
