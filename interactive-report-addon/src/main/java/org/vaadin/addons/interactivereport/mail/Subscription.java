package org.vaadin.addons.interactivereport.mail;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import org.vaadin.addons.interactivereport.export.ExportFormat;
import org.vaadin.addons.interactivereport.model.ReportState;

/**
 * A report that is emailed regularly.
 *
 * @param nextRun when to send it next
 * @param end     last day to send it, or null
 */
public record Subscription(String id, String reportKey, String owner, List<String> to, String subject,
        ExportFormat format, Frequency frequency, Instant nextRun, LocalDate end, boolean skipIfEmpty, Locale locale,
        ReportState state) {

    public enum Frequency {
        HOURLY, DAILY, WEEKLY, MONTHLY
    }

    /** The same subscription scheduled for its next time after now, or null when it has ended. */
    Subscription advance(Instant now, ZoneId zone) {
        ZonedDateTime next = nextRun.atZone(zone);
        while (!next.toInstant().isAfter(now)) {
            next = switch (frequency) {
                case HOURLY -> next.plusHours(1);
                case DAILY -> next.plusDays(1);
                case WEEKLY -> next.plusWeeks(1);
                case MONTHLY -> next.plusMonths(1);
            };
        }
        return end != null && next.toLocalDate().isAfter(end) ? null
                : new Subscription(id, reportKey, owner, to, subject, format, frequency, next.toInstant(), end,
                        skipIfEmpty, locale, state);
    }
}
