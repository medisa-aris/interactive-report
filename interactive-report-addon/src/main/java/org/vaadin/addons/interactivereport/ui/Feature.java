package org.vaadin.addons.interactivereport.ui;

/** Parts of the report a developer can switch off with {@link InteractiveReport#disable}. */
public enum Feature {
    // search bar
    SEARCH, SEARCH_COLUMN_PICKER, REPORT_SELECTOR, ROWS_PER_PAGE_SELECTOR, ACTIONS_MENU, COLUMN_MENU,
    // actions menu
    COLUMNS, FILTER, SORT, AGGREGATE, COMPUTE, FLASHBACK, CONTROL_BREAK, HIGHLIGHT, ROWS_PER_PAGE, CHART, GROUP_BY,
    PIVOT, REFRESH, FREEZE, STRETCH, SAVE_REPORT, SAVE_PUBLIC_REPORT, RESET, DOWNLOAD, EMAIL, SUBSCRIPTION, HELP
}
