package org.vaadin.addons.interactivereport.model;

/** An aggregate shown under each control break and at the end of the report. */
public record Aggregate(AggregateFunction function, String column) {
}
