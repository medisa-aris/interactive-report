package org.vaadin.addons.interactivereport.model;

/** Sort on one column. */
public record Sort(String column, boolean descending, Nulls nulls) {

    /** DEFAULT follows Oracle: nulls last when ascending, first when descending. */
    public enum Nulls {
        DEFAULT, FIRST, LAST
    }

    public static Sort asc(String column) {
        return new Sort(column, false, Nulls.DEFAULT);
    }

    public static Sort desc(String column) {
        return new Sort(column, true, Nulls.DEFAULT);
    }

    public boolean nullsFirst() {
        return nulls == Nulls.DEFAULT ? descending : nulls == Nulls.FIRST;
    }
}
