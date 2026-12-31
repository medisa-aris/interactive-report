package org.vaadin.addons.interactivereport.model;

/** A column calculated from an expression. */
public record Computation(String id, String label, String format, String expression) {
}
