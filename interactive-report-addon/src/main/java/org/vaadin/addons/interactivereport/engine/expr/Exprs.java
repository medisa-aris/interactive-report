package org.vaadin.addons.interactivereport.engine.expr;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.vaadin.addons.interactivereport.engine.expr.Expr.Literal;
import org.vaadin.addons.interactivereport.model.ColumnType;

/** Factory for {@link Expr} nodes. Checks operand types and converts literals where the meaning is clear. */
public final class Exprs {
    private static final Pattern DATE_MASK = Pattern.compile("(YYYY|YY|MM|DD|HH24|MI|SS|Q|[ \\-/:.])+");
    private static final int MAX_PATTERN = 200;

    private Exprs() {
    }

    public static Literal literal(Object value) {
        return new Literal(value, value == null ? null : ColumnType.of(value.getClass()));
    }

    /** Parses text typed by a user as a value of the given type. */
    public static Literal parse(String text, ColumnType type) {
        String s = text.trim();
        try {
            return new Literal(switch (type) {
                case TEXT -> text;
                case NUMBER -> {
                    if (s.length() > 60 || !s.matches("[-+]?(\\d+(\\.\\d*)?|\\.\\d+)")) {
                        throw new NumberFormatException();
                    }
                    yield ColumnType.canonical(new BigDecimal(s));
                }
                case BOOLEAN -> {
                    if (!s.equalsIgnoreCase("true") && !s.equalsIgnoreCase("false")) {
                        throw new NumberFormatException();
                    }
                    yield Boolean.valueOf(s);
                }
                case DATE -> s.length() > 10 ? LocalDateTime.parse(s.replace(' ', 'T')).toLocalDate()
                        : LocalDate.parse(s);
                case DATETIME -> s.length() > 10 ? LocalDateTime.parse(s.replace(' ', 'T'))
                        : LocalDate.parse(s).atStartOfDay();
            }, type);
        } catch (NumberFormatException | DateTimeParseException e) {
            throw new ExpressionException("'" + text + "' is not a valid " + type.name().toLowerCase()
                    + (type.isTemporal() ? ", use YYYY-MM-DD" : ""));
        }
    }

    public static Expr compare(String op, Expr left, Expr right) {
        ColumnType t = common(left, right);
        return new Expr.Compare(op, coerce(left, t), coerce(right, t));
    }

    public static Expr between(Expr value, Expr low, Expr high) {
        return and(List.of(compare(">=", value, low), compare("<=", value, high)));
    }

    public static Expr in(Expr value, List<Expr> options) {
        List<Expr> all = new ArrayList<>(options);
        all.add(value);
        ColumnType t = common(all.toArray(Expr[]::new));
        return new Expr.In(coerce(value, t), options.stream().map(o -> coerce(o, t)).toList());
    }

    public static Expr like(Expr value, Expr pattern) {
        return new Expr.Like(text(value), text(pattern));
    }

    /** Case-insensitive "contains". */
    public static Expr contains(Expr value, String text) {
        return compare(">", call(Fn.INSTR, List.of(call(Fn.UPPER, List.of(asText(value))),
                literal(text.toUpperCase(java.util.Locale.ROOT)))), literal(BigDecimal.ZERO));
    }

    /** Text form of a value of any type. */
    public static Expr asText(Expr value) {
        if (value.type() == null || value.type() == ColumnType.TEXT) {
            return value;
        }
        if (value.type() == ColumnType.BOOLEAN) {
            return new Expr.Case(List.of(new Expr.Case.When(value, literal("true")),
                    new Expr.Case.When(not(value), literal("false"))), null, ColumnType.TEXT);
        }
        return switch (value.type()) {
            case DATE -> call(Fn.TO_CHAR, List.of(value, literal("YYYY-MM-DD")));
            case DATETIME -> call(Fn.TO_CHAR, List.of(value, literal("YYYY-MM-DD HH24:MI")));
            default -> call(Fn.TO_CHAR, List.of(value));
        };
    }

    public static Expr not(Expr value) {
        return new Expr.Not(bool(value));
    }

    public static Expr and(List<Expr> terms) {
        return terms.size() == 1 ? bool(terms.getFirst()) : new Expr.And(terms.stream().map(Exprs::bool).toList());
    }

    public static Expr or(List<Expr> terms) {
        return terms.size() == 1 ? bool(terms.getFirst()) : new Expr.Or(terms.stream().map(Exprs::bool).toList());
    }

    public static Expr concat(Expr left, Expr right) {
        return new Expr.Concat(asText(left), asText(right));
    }

    public static Expr arithmetic(char op, Expr left, Expr right) {
        boolean lt = left.type() != null && left.type().isTemporal();
        boolean rt = right.type() != null && right.type().isTemporal();
        if (op == '-' && lt && rt) {
            return new Expr.Arithmetic(op, left, right, ColumnType.NUMBER);
        }
        if ((op == '+' || op == '-') && lt) {
            return new Expr.Arithmetic(op, left, number(right), left.type());
        }
        if (op == '+' && rt) {
            return new Expr.Arithmetic(op, right, number(left), right.type());
        }
        return new Expr.Arithmetic(op, number(left), number(right), ColumnType.NUMBER);
    }

    public static Expr caseWhen(List<Expr.Case.When> whens, Expr otherwise) {
        List<Expr> results = new ArrayList<>(whens.stream().map(Expr.Case.When::result).toList());
        if (otherwise != null) {
            results.add(otherwise);
        }
        ColumnType t = common(results.toArray(Expr[]::new));
        return new Expr.Case(whens.stream()
                .map(w -> new Expr.Case.When(bool(w.condition()), coerce(w.result(), t))).toList(),
                otherwise == null ? null : coerce(otherwise, t), t);
    }

    public static Expr call(Fn fn, List<Expr> a) {
        if (a.size() < fn.minArgs || a.size() > fn.maxArgs) {
            throw new ExpressionException("Wrong number of arguments: " + fn.signature());
        }
        return switch (fn) {
            case UPPER, LOWER, TRIM, LTRIM, RTRIM -> make(fn, ColumnType.TEXT, text(a.get(0)));
            case LENGTH -> make(fn, ColumnType.NUMBER, text(a.get(0)));
            case SUBSTR -> a.size() == 2 ? make(fn, ColumnType.TEXT, text(a.get(0)), number(a.get(1)))
                    : make(fn, ColumnType.TEXT, text(a.get(0)), number(a.get(1)), number(a.get(2)));
            case INSTR -> make(fn, ColumnType.NUMBER, text(a.get(0)), text(a.get(1)));
            case REPLACE -> make(fn, ColumnType.TEXT, text(a.get(0)), text(a.get(1)), text(a.get(2)));
            case LPAD, RPAD -> {
                Expr length = number(a.get(1));
                if (!(length instanceof Literal l) || l.value() == null || ((BigDecimal) l.value()).intValue() > 4000) {
                    throw new ExpressionException(fn + ": length must be a number up to 4000");
                }
                yield make(fn, ColumnType.TEXT, text(a.get(0)), length, a.size() > 2 ? text(a.get(2)) : literal(" "));
            }
            case ABS, CEIL, FLOOR, SQRT, SIGN -> make(fn, ColumnType.NUMBER, number(a.get(0)));
            case ROUND -> make(fn, ColumnType.NUMBER, number(a.get(0)), decimals(a));
            case TRUNC -> a.get(0).type() != null && a.get(0).type().isTemporal() && a.size() == 1
                    ? make(fn, ColumnType.DATE, a.get(0))
                    : make(fn, ColumnType.NUMBER, number(a.get(0)), decimals(a));
            case MOD, POWER -> make(fn, ColumnType.NUMBER, number(a.get(0)), number(a.get(1)));
            case COALESCE, NVL, GREATEST, LEAST, NULLIF -> {
                ColumnType t = common(a.toArray(Expr[]::new));
                yield make(fn == Fn.NVL ? Fn.COALESCE : fn, t,
                        a.stream().map(e -> coerce(e, t)).toArray(Expr[]::new));
            }
            case TO_CHAR -> toChar(a);
            case TO_NUMBER -> make(fn, ColumnType.NUMBER, text(a.get(0)));
            case TO_DATE -> a.get(0) instanceof Literal l && l.value() instanceof String s ? parse(s, ColumnType.DATE)
                    : make(fn, ColumnType.DATE, text(a.get(0)));
            case ADD_MONTHS -> make(fn, a.get(0).type(), temporal(a.get(0)), number(a.get(1)));
            case LAST_DAY -> make(fn, ColumnType.DATE, temporal(a.get(0)));
            case YEAR, MONTH, DAY -> make(fn, ColumnType.NUMBER, temporal(a.get(0)));
            case REGEXP_LIKE -> {
                if (!(a.get(1) instanceof Literal l) || !(l.value() instanceof String p) || p.length() > MAX_PATTERN) {
                    throw new ExpressionException("The pattern must be a quoted text of at most " + MAX_PATTERN
                            + " characters");
                }
                try {
                    Pattern.compile(p);
                } catch (PatternSyntaxException e) {
                    throw new ExpressionException("Invalid pattern: " + e.getDescription());
                }
                yield make(fn, ColumnType.BOOLEAN, text(a.get(0)), l);
            }
        };
    }

    private static Expr toChar(List<Expr> a) {
        Expr value = a.get(0);
        if (a.size() == 1) {
            return value.type() == ColumnType.NUMBER ? make(Fn.TO_CHAR, ColumnType.TEXT, value) : asText(value);
        }
        if (a.get(1) instanceof Literal l && l.value() instanceof String mask
                && DATE_MASK.matcher(mask.toUpperCase()).matches()) {
            return make(Fn.TO_CHAR, ColumnType.TEXT, temporal(value), literal(mask.toUpperCase()));
        }
        throw new ExpressionException("Date masks may use YYYY, YY, MM, DD, HH24, MI, SS and Q");
    }

    private static Expr decimals(List<Expr> a) {
        return a.size() > 1 ? number(a.get(1)) : literal(BigDecimal.ZERO);
    }

    private static Expr make(Fn fn, ColumnType type, Expr... args) {
        return new Expr.Call(fn, List.of(args), type);
    }

    private static Expr bool(Expr e) {
        return require(e, ColumnType.BOOLEAN, "a condition such as A = 1");
    }

    private static Expr number(Expr e) {
        return require(coerceQuietly(e, ColumnType.NUMBER), ColumnType.NUMBER, "a number");
    }

    private static Expr text(Expr e) {
        return asText(e);
    }

    private static Expr temporal(Expr e) {
        Expr d = e.type() == ColumnType.TEXT ? coerceQuietly(e, ColumnType.DATE) : e;
        if (d.type() == null || d.type().isTemporal()) {
            return d.type() == null ? new Literal(null, ColumnType.DATE) : d;
        }
        throw new ExpressionException("Expected a date, found " + describe(e));
    }

    private static Expr require(Expr e, ColumnType type, String expected) {
        if (e.type() == null) {
            return new Literal(null, type);
        }
        if (e.type() != type) {
            throw new ExpressionException("Expected " + expected + ", found " + describe(e));
        }
        return e;
    }

    private static String describe(Expr e) {
        return e instanceof Literal l ? "'" + l.value() + "'" : e.type().name().toLowerCase();
    }

    private static Expr coerceQuietly(Expr e, ColumnType type) {
        return e instanceof Literal l && l.value() instanceof String s && type != ColumnType.TEXT ? parse(s, type) : e;
    }

    /** The type to compare operands in. A text literal adapts to the type of the others. */
    private static ColumnType common(Expr... exprs) {
        ColumnType result = null;
        for (Expr e : exprs) {
            if (e.type() == null || e instanceof Literal && e.type() == ColumnType.TEXT) {
                continue;
            }
            if (result == null) {
                result = e.type();
            } else if (result != e.type()) {
                if (result.isTemporal() && e.type().isTemporal()) {
                    result = ColumnType.DATETIME;
                } else {
                    throw new ExpressionException("Cannot combine " + result.name().toLowerCase() + " with "
                            + e.type().name().toLowerCase());
                }
            }
        }
        return result == null ? ColumnType.TEXT : result;
    }

    private static Expr coerce(Expr e, ColumnType type) {
        if (e.type() == null) {
            return new Literal(null, type);
        }
        if (e instanceof Literal l && l.type() == ColumnType.DATE && type == ColumnType.DATETIME) {
            return new Literal(((LocalDate) l.value()).atStartOfDay(), type);
        }
        return coerceQuietly(e, type);
    }
}
