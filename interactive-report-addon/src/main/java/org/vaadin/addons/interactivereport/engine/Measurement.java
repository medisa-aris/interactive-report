package org.vaadin.addons.interactivereport.engine;

import org.vaadin.addons.interactivereport.model.AggregateFunction;

/** An aggregate to calculate. A null column with COUNT counts rows. */
public record Measurement(AggregateFunction function, String column) {
}
