package org.vaadin.addons.interactivereport.demo;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A row of the first report. */
public record Task(int id, String project, String taskName, LocalDate startDate, LocalDate endDate, String status,
        String assignedTo, BigDecimal cost, BigDecimal budget, boolean billable) {

    Task withStatus(String value) {
        return new Task(id, project, taskName, startDate, endDate, value, assignedTo, cost, budget, billable);
    }
}
