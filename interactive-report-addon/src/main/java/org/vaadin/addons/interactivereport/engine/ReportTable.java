package org.vaadin.addons.interactivereport.engine;

import java.util.List;
import org.vaadin.addons.interactivereport.model.ColumnType;

/**
 * Result of a group by or pivot.
 *
 * @param totals    one value per column, or null when no total was asked for
 * @param truncated whether groups were left out because there were too many
 */
public record ReportTable(List<Column> columns, List<Object[]> rows, Object[] totals, boolean truncated) {

    /** @param group heading above the label, or null */
    public record Column(String group, String label, ColumnType type, String format) {
    }
}
