package org.vaadin.addons.interactivereport.model;

/** Groups the rows of the report under a heading for each value of the column. */
public record ControlBreak(String column, boolean enabled) {
}
