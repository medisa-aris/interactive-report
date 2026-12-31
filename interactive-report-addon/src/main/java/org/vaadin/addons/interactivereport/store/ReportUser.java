package org.vaadin.addons.interactivereport.store;

/**
 * The person looking at a report. Take this from your login, never from the browser.
 *
 * @param developer     may save the primary and alternative default reports
 * @param publicReports may share reports with everyone
 */
public record ReportUser(String id, boolean developer, boolean publicReports) {
}
