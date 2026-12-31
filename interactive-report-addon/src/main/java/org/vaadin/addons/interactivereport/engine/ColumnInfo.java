package org.vaadin.addons.interactivereport.engine;

import org.vaadin.addons.interactivereport.engine.expr.ColumnRef;
import org.vaadin.addons.interactivereport.model.ColumnType;

/** A column available to the user in the current state: a source column or a computed one. */
public record ColumnInfo(String id, String label, ColumnType type, String format, String helpText, String alias,
        boolean computed, boolean sortable, boolean filterable) {

    public ColumnRef ref() {
        return new ColumnRef(id, label, type, alias);
    }
}
