package org.vaadin.addons.interactivereport.engine;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.vaadin.addons.interactivereport.model.ColumnType;

/** Turns values into text for display. Not thread-safe. */
public final class ValueFormatter {
    private final Locale locale;
    private final Map<String, NumberFormat> numbers = new HashMap<>();
    private final Map<String, DateTimeFormatter> dates = new HashMap<>();

    public ValueFormatter(Locale locale) {
        this.locale = locale;
    }

    /** Fails with a message for the user when the pattern cannot be used for the type. */
    public static void check(ColumnType type, String pattern) {
        if (pattern == null || pattern.isBlank()) {
            return;
        }
        try {
            if (type == ColumnType.NUMBER) {
                new DecimalFormat(pattern).format(BigDecimal.ONE);
            } else if (type.isTemporal()) {
                DateTimeFormatter.ofPattern(pattern).format(type == ColumnType.DATE ? LocalDate.EPOCH
                        : LocalDate.EPOCH.atStartOfDay());
            }
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            throw new ReportException("'" + pattern + "' is not a valid format");
        }
    }

    public String format(Object value, String pattern) {
        String p = pattern == null ? "" : pattern;
        return switch (value) {
            case null -> "";
            case BigDecimal n -> numbers.computeIfAbsent(p, this::numberFormat).format(n);
            case LocalDate d -> dates.computeIfAbsent("d" + p, k -> p.isBlank()
                    ? DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
                    : DateTimeFormatter.ofPattern(p, locale)).format(d);
            case LocalDateTime t -> dates.computeIfAbsent("t" + p, k -> p.isBlank()
                    ? DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)
                    : DateTimeFormatter.ofPattern(p, locale)).format(t);
            default -> value.toString();
        };
    }

    private NumberFormat numberFormat(String pattern) {
        return new DecimalFormat(pattern.isBlank() ? "#,##0.##" : pattern, DecimalFormatSymbols.getInstance(locale));
    }
}
