package org.vaadin.addons.interactivereport.engine.expr;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.vaadin.addons.interactivereport.model.ColumnType;

/** Evaluates expressions on Java values with SQL semantics, including null as "unknown". */
public final class Evaluator {
    private static final MathContext PRECISION = MathContext.DECIMAL128;
    private static final BigDecimal DAY_SECONDS = BigDecimal.valueOf(86_400);
    private static final long REGEX_BUDGET = 200_000;

    private final Map<String, Pattern> patterns = new ConcurrentHashMap<>();

    /** True only when the condition is true; unknown counts as false. */
    public boolean test(Expr condition, Function<String, Object> row) {
        return condition == null || Boolean.TRUE.equals(eval(condition, row));
    }

    public Object eval(Expr e, Function<String, Object> row) {
        return switch (e) {
            case Expr.Literal l -> l.value();
            case Expr.Column c -> row.apply(c.id());
            case Expr.Arithmetic a -> arithmetic(a, eval(a.left(), row), eval(a.right(), row));
            case Expr.Concat c -> text(eval(c.left(), row)) + text(eval(c.right(), row));
            case Expr.Call c -> call(c, c.args().stream().map(x -> eval(x, row)).toArray());
            case Expr.Case c -> {
                for (Expr.Case.When w : c.whens()) {
                    if (test(w.condition(), row)) {
                        yield eval(w.result(), row);
                    }
                }
                yield c.otherwise() == null ? null : eval(c.otherwise(), row);
            }
            case Expr.Compare c -> {
                Object l = eval(c.left(), row);
                Object r = eval(c.right(), row);
                if (l == null || r == null) {
                    yield null;
                }
                int x = compare(l, r);
                yield switch (c.op()) {
                    case "=" -> x == 0;
                    case "<>" -> x != 0;
                    case "<" -> x < 0;
                    case "<=" -> x <= 0;
                    case ">" -> x > 0;
                    default -> x >= 0;
                };
            }
            case Expr.Like l -> {
                Object value = eval(l.value(), row);
                Object pattern = eval(l.pattern(), row);
                yield value == null || pattern == null ? null
                        : patterns.computeIfAbsent("like:" + pattern, k -> likePattern((String) pattern))
                                .matcher((String) value).matches();
            }
            case Expr.In in -> {
                Object value = eval(in.value(), row);
                if (value == null) {
                    yield null;
                }
                boolean unknown = false;
                for (Expr option : in.options()) {
                    Object o = eval(option, row);
                    if (o == null) {
                        unknown = true;
                    } else if (compare(value, o) == 0) {
                        yield true;
                    }
                }
                yield unknown ? null : false;
            }
            case Expr.IsNull n -> eval(n.value(), row) == null;
            case Expr.Not n -> {
                Object v = eval(n.value(), row);
                yield v == null ? null : !(Boolean) v;
            }
            case Expr.And a -> logic(a.terms(), row, false);
            case Expr.Or o -> logic(o.terms(), row, true);
        };
    }

    /** AND stops at the first false, OR at the first true; otherwise unknown wins. */
    private Object logic(List<Expr> terms, Function<String, Object> row, boolean decisive) {
        boolean unknown = false;
        for (Expr t : terms) {
            Object v = eval(t, row);
            if (v == null) {
                unknown = true;
            } else if ((Boolean) v == decisive) {
                return decisive;
            }
        }
        return unknown ? null : !decisive;
    }

    /** Compares two non-null values of the same type; dates and date-times mix. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static int compare(Object a, Object b) {
        if (a.getClass() != b.getClass() && (a instanceof LocalDateTime || b instanceof LocalDateTime)) {
            return dateTime(a).compareTo(dateTime(b));
        }
        return ((Comparable) a).compareTo(b);
    }

    private static Pattern likePattern(String like) {
        StringBuilder regex = new StringBuilder();
        for (char c : like.toCharArray()) {
            regex.append(c == '%' ? ".*" : c == '_' ? "." : Pattern.quote(String.valueOf(c)));
        }
        return Pattern.compile(regex.toString(), Pattern.DOTALL);
    }

    private static Object arithmetic(Expr.Arithmetic a, Object l, Object r) {
        if (l == null || r == null) {
            return null;
        }
        if (l instanceof BigDecimal x) {
            BigDecimal y = (BigDecimal) r;
            return ColumnType.canonical(switch (a.op()) {
                case '+' -> x.add(y, PRECISION);
                case '-' -> x.subtract(y, PRECISION);
                case '*' -> x.multiply(y, PRECISION);
                default -> y.signum() == 0 ? null : x.divide(y, PRECISION);
            });
        }
        if (r instanceof BigDecimal n) {
            BigDecimal days = a.op() == '-' ? n.negate() : n;
            return l instanceof LocalDate d ? d.plusDays(days.longValue())
                    : ((LocalDateTime) l).plusSeconds(days.multiply(DAY_SECONDS).longValue());
        }
        if (l instanceof LocalDate x && r instanceof LocalDate y) {
            return ColumnType.NUMBER.normalize(ChronoUnit.DAYS.between(y, x));
        }
        long seconds = Duration.between(dateTime(r).truncatedTo(ChronoUnit.SECONDS),
                dateTime(l).truncatedTo(ChronoUnit.SECONDS)).getSeconds();
        return ColumnType.canonical(BigDecimal.valueOf(seconds).divide(DAY_SECONDS, PRECISION));
    }

    private Object call(Expr.Call call, Object[] a) {
        switch (call.fn()) {
            case COALESCE:
                for (Object o : a) {
                    if (o != null) {
                        return o;
                    }
                }
                return null;
            case NULLIF:
                return a[0] != null && a[1] != null && compare(a[0], a[1]) == 0 ? null : a[0];
            default:
        }
        for (Object o : a) {
            if (o == null) {
                return null;
            }
        }
        return switch (call.fn()) {
            case UPPER -> str(a[0]).toUpperCase(Locale.ROOT);
            case LOWER -> str(a[0]).toLowerCase(Locale.ROOT);
            case TRIM -> strip(str(a[0]), true, true);
            case LTRIM -> strip(str(a[0]), true, false);
            case RTRIM -> strip(str(a[0]), false, true);
            case LENGTH -> num(str(a[0]).length());
            case SUBSTR -> substr(str(a[0]), num(a[1]).intValue(), a.length > 2 ? num(a[2]).intValue() : null);
            case INSTR -> num(str(a[0]).indexOf(str(a[1])) + 1);
            case REPLACE -> str(a[1]).isEmpty() ? a[0] : str(a[0]).replace(str(a[1]), str(a[2]));
            case LPAD -> pad(str(a[0]), num(a[1]).intValue(), str(a[2]), true);
            case RPAD -> pad(str(a[0]), num(a[1]).intValue(), str(a[2]), false);
            case ABS -> ColumnType.canonical(num(a[0]).abs());
            case ROUND -> ColumnType.canonical(num(a[0]).setScale(scale(a[1]), RoundingMode.HALF_UP));
            case TRUNC -> a.length == 1 ? dateTime(a[0]).toLocalDate()
                    : ColumnType.canonical(num(a[0]).setScale(scale(a[1]), RoundingMode.DOWN));
            case CEIL -> ColumnType.canonical(num(a[0]).setScale(0, RoundingMode.CEILING));
            case FLOOR -> ColumnType.canonical(num(a[0]).setScale(0, RoundingMode.FLOOR));
            case MOD -> num(a[1]).signum() == 0 ? null : ColumnType.canonical(num(a[0]).remainder(num(a[1]), PRECISION));
            case POWER -> ColumnType.NUMBER.normalize(Math.pow(num(a[0]).doubleValue(), num(a[1]).doubleValue()));
            case SQRT -> num(a[0]).signum() < 0 ? null
                    : ColumnType.NUMBER.normalize(Math.sqrt(num(a[0]).doubleValue()));
            case SIGN -> num(num(a[0]).signum());
            case GREATEST -> best(a, 1);
            case LEAST -> best(a, -1);
            case TO_CHAR -> a.length == 1 ? num(a[0]).toPlainString() : format(dateTime(a[0]), str(a[1]));
            case TO_NUMBER -> Exprs.parse(str(a[0]), ColumnType.NUMBER).value();
            case TO_DATE -> Exprs.parse(str(a[0]), ColumnType.DATE).value();
            case ADD_MONTHS -> a[0] instanceof LocalDate d ? d.plusMonths(num(a[1]).longValue())
                    : ((LocalDateTime) a[0]).plusMonths(num(a[1]).longValue());
            case LAST_DAY -> dateTime(a[0]).toLocalDate().with(TemporalAdjusters.lastDayOfMonth());
            case YEAR -> num(dateTime(a[0]).getYear());
            case MONTH -> num(dateTime(a[0]).getMonthValue());
            case DAY -> num(dateTime(a[0]).getDayOfMonth());
            case REGEXP_LIKE -> patterns.computeIfAbsent("re:" + a[1], k -> Pattern.compile(str(a[1])))
                    .matcher(new Budgeted(str(a[0]), new long[] {REGEX_BUDGET})).find();
            default -> throw new IllegalStateException(call.fn().name());
        };
    }

    private static int scale(Object value) {
        return Math.clamp(num(value).longValue(), -30, 30);
    }

    private static Object best(Object[] values, int sign) {
        Object best = values[0];
        for (Object v : values) {
            best = compare(v, best) * sign > 0 ? v : best;
        }
        return best;
    }

    private static String strip(String s, boolean left, boolean right) {
        int from = 0;
        int to = s.length();
        while (left && from < to && s.charAt(from) == ' ') {
            from++;
        }
        while (right && to > from && s.charAt(to - 1) == ' ') {
            to--;
        }
        return s.substring(from, to);
    }

    private static String substr(String s, int start, Integer length) {
        int from = start < 0 ? s.length() + start : Math.max(start - 1, 0);
        if (from < 0 || from >= s.length() || length != null && length < 1) {
            return "";
        }
        return s.substring(from, length == null ? s.length() : (int) Math.min((long) from + length, s.length()));
    }

    private static String pad(String s, int length, String fill, boolean left) {
        if (length <= s.length() || fill.isEmpty()) {
            return s.substring(0, Math.clamp(length, 0, s.length()));
        }
        String padding = fill.repeat((length - s.length()) / fill.length() + 1).substring(0, length - s.length());
        return left ? padding + s : s + padding;
    }

    private static String format(LocalDateTime t, String mask) {
        return mask.replace("YYYY", "%04d".formatted(t.getYear())).replace("YY", "%02d".formatted(t.getYear() % 100))
                .replace("HH24", "%02d".formatted(t.getHour())).replace("MM", "%02d".formatted(t.getMonthValue()))
                .replace("MI", "%02d".formatted(t.getMinute())).replace("DD", "%02d".formatted(t.getDayOfMonth()))
                .replace("SS", "%02d".formatted(t.getSecond()))
                .replace("Q", String.valueOf((t.getMonthValue() + 2) / 3));
    }

    private static LocalDateTime dateTime(Object value) {
        return value instanceof LocalDate d ? d.atStartOfDay() : (LocalDateTime) value;
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString();
    }

    private static String str(Object value) {
        return (String) value;
    }

    private static BigDecimal num(Object value) {
        return (BigDecimal) value;
    }

    private static BigDecimal num(int value) {
        return ColumnType.canonical(BigDecimal.valueOf(value));
    }

    /** Text that stops a regular expression which backtracks too much. */
    private record Budgeted(CharSequence text, long[] left) implements CharSequence {
        @Override
        public char charAt(int index) {
            if (--left[0] < 0) {
                throw new ExpressionException("The regular expression is too expensive");
            }
            return text.charAt(index);
        }

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return new Budgeted(text.subSequence(start, end), left);
        }

        @Override
        public String toString() {
            return text.toString();
        }
    }
}
