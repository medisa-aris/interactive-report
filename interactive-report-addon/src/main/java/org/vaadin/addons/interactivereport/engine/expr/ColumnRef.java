package org.vaadin.addons.interactivereport.engine.expr;

import org.vaadin.addons.interactivereport.model.ColumnType;

/**
 * A column as seen by expressions.
 *
 * @param alias short name shown in the dialogs: A, B, C … for source columns, C1, C2 … for computed ones
 */
public record ColumnRef(String id, String label, ColumnType type, String alias) {

    /** 0 → A, 25 → Z, 26 → AA. */
    public static String letters(int index) {
        String s = "";
        for (int i = index; i >= 0; i = i / 26 - 1) {
            s = (char) ('A' + i % 26) + s;
        }
        return s;
    }
}
