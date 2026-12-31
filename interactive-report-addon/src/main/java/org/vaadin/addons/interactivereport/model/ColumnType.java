package org.vaadin.addons.interactivereport.model;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** Data type of a report column. Every value in a report is normalised to one of these. */
public enum ColumnType {
    /** {@link String} */
    TEXT,
    /** {@link BigDecimal} */
    NUMBER,
    /** {@link LocalDate} */
    DATE,
    /** {@link LocalDateTime} */
    DATETIME,
    /** {@link Boolean} */
    BOOLEAN;

    public boolean isTemporal() {
        return this == DATE || this == DATETIME;
    }

    /** The report type that best represents a Java type. */
    public static ColumnType of(Class<?> type) {
        if (type == boolean.class || type == Boolean.class) {
            return BOOLEAN;
        }
        if (type.isPrimitive() && type != char.class || Number.class.isAssignableFrom(type)) {
            return NUMBER;
        }
        if (type == LocalDate.class || type == Date.class) {
            return DATE;
        }
        if (type == LocalDateTime.class || type == Instant.class || type == OffsetDateTime.class
                || type == ZonedDateTime.class || java.util.Date.class.isAssignableFrom(type)) {
            return DATETIME;
        }
        return TEXT;
    }

    /** Converts a raw value to the Java class used for this type. */
    public Object normalize(Object value) {
        if (value == null) {
            return null;
        }
        return switch (this) {
            case TEXT -> value.toString();
            case NUMBER -> canonical(toNumber(value));
            case BOOLEAN -> value instanceof Boolean b ? b
                    : value instanceof Number n ? n.intValue() != 0 : Boolean.valueOf(value.toString());
            case DATE -> toDateTime(value).toLocalDate();
            case DATETIME -> toDateTime(value);
        };
    }

    /** Strips trailing zeros so that 1, 1.0 and 1.00 are equal. */
    public static BigDecimal canonical(BigDecimal value) {
        return value == null ? null : value.signum() == 0 ? BigDecimal.ZERO : value.stripTrailingZeros();
    }

    private static BigDecimal toNumber(Object value) {
        return switch (value) {
            case BigDecimal d -> d;
            case BigInteger i -> new BigDecimal(i);
            case Long l -> BigDecimal.valueOf(l);
            case Integer i -> BigDecimal.valueOf(i);
            case Double d when d.isNaN() || d.isInfinite() -> null;
            default -> new BigDecimal(value.toString().trim());
        };
    }

    private static LocalDateTime toDateTime(Object value) {
        return switch (value) {
            case LocalDateTime t -> t;
            case LocalDate d -> d.atStartOfDay();
            case Timestamp t -> t.toLocalDateTime();
            case Date d -> d.toLocalDate().atStartOfDay();
            case java.util.Date d -> LocalDateTime.ofInstant(d.toInstant(), ZoneId.systemDefault());
            case Instant i -> LocalDateTime.ofInstant(i, ZoneId.systemDefault());
            case OffsetDateTime o -> o.atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
            case ZonedDateTime z -> z.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
            default -> {
                String s = value.toString().trim().replace(' ', 'T');
                yield s.length() <= 10 ? LocalDate.parse(s).atStartOfDay() : LocalDateTime.parse(s);
            }
        };
    }
}
