package org.vaadin.addons.interactivereport.model;

import java.util.UUID;

/**
 * One filter chip.
 *
 * @param kind      what the filter tests
 * @param name      label chosen by the user (row filters only)
 * @param condition column filters only
 * @param text      the expression of a row filter, or the searched text
 */
public record Filter(String id, Kind kind, String name, Condition condition, String text, boolean enabled) {

    /** COLUMN tests one column, ROW evaluates an expression, SEARCH looks for text in all columns. */
    public enum Kind {
        COLUMN, ROW, SEARCH
    }

    public static Filter column(Condition condition) {
        return new Filter(newId(), Kind.COLUMN, null, condition, null, true);
    }

    public static Filter row(String name, String expression) {
        return new Filter(newId(), Kind.ROW, name, null, expression, true);
    }

    public static Filter search(String text) {
        return new Filter(newId(), Kind.SEARCH, null, null, text, true);
    }

    public Filter withEnabled(boolean value) {
        return new Filter(id, kind, name, condition, text, value);
    }

    public Filter withId(String value) {
        return new Filter(value, kind, name, condition, text, enabled);
    }

    static String newId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
