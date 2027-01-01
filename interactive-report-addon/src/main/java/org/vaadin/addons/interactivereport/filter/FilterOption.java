package org.vaadin.addons.interactivereport.filter;

/**
 * One choice for a column.
 *
 * @param key   identifies the choice in {@link SmartFilterState}
 * @param label text for the user
 * @param count number of rows it would leave
 */
public record FilterOption(String column, String key, String label, long count) {
}
