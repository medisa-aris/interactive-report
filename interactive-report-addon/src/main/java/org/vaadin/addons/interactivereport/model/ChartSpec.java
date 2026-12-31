package org.vaadin.addons.interactivereport.model;

/**
 * Definition of the chart view.
 *
 * @param function how to combine rows with the same label; null plots every row
 * @param value    value column; null is allowed with COUNT, which then counts rows
 */
public record ChartSpec(Type type, String label, String labelTitle, String value, String valueTitle,
        AggregateFunction function, Order order, boolean horizontal) {

    public enum Type {
        BAR, LINE, AREA, PIE
    }

    public enum Order {
        DEFAULT, LABEL_ASC, LABEL_DESC, VALUE_ASC, VALUE_DESC
    }
}
