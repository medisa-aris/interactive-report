package org.vaadin.addons.interactivereport.model;

/** A calculated column of a group by or pivot. */
public record Measure(AggregateFunction function, String column, String label, String format, boolean total) {
}
