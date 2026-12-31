package org.vaadin.addons.interactivereport.ui;

/** How users move through the rows. */
public enum PaginationType {
    /** "1 - 15". Fastest, because the rows are not counted. */
    X_TO_Y,
    /** "1 - 15 of 500" */
    X_TO_Y_OF_Z,
    /** One long list that loads rows while scrolling. With control breaks the report uses pages instead. */
    SCROLL
}
