package org.vaadin.addons.interactivereport.engine;

import org.vaadin.addons.interactivereport.model.ColumnType;

/** A column delivered by a data source. */
public record SourceColumn(String id, ColumnType type) {
}
