package org.vaadin.addons.interactivereport.edit;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import org.vaadin.addons.interactivereport.model.ReportRow;

/**
 * One row to save.
 *
 * @param before  the row as the user first saw it; null for a new row
 * @param after   the row as the user wants it; null for a deleted row
 * @param changed ids of the columns with a new value; for a new row, the columns that have a value
 */
public record RowChange(RowOperation operation, ReportRow before, ReportRow after, Set<String> changed) {
    public RowChange {
        changed = Collections.unmodifiableSet(changed);
    }

    /** The new values by column id. */
    public Map<String, Object> values() {
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        changed.forEach(c -> result.put(c, after.get(c)));
        return result;
    }
}
