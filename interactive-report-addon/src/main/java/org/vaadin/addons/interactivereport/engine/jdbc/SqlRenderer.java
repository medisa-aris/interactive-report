package org.vaadin.addons.interactivereport.engine.jdbc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import org.vaadin.addons.interactivereport.engine.expr.Expr;
import org.vaadin.addons.interactivereport.engine.expr.Exprs;
import org.vaadin.addons.interactivereport.engine.expr.Fn;
import org.vaadin.addons.interactivereport.model.ColumnType;

/**
 * Builds SQL text and its bind parameters. Values coming from users are only ever added as parameters; the text
 * consists of fixed fragments and quoted names of known columns.
 */
final class SqlRenderer {
    private static final BigDecimal SMALL = BigDecimal.valueOf(1_000_000);

    private final StringBuilder sql = new StringBuilder();
    private final List<Object> params = new ArrayList<>();
    private final SqlDialect dialect;
    private final BiConsumer<SqlRenderer, String> columnSql;

    SqlRenderer(SqlDialect dialect, BiConsumer<SqlRenderer, String> columnSql) {
        this.dialect = dialect;
        this.columnSql = columnSql;
    }

    String sql() {
        return sql.toString();
    }

    List<Object> params() {
        return params;
    }

    SqlRenderer raw(String text) {
        sql.append(text);
        return this;
    }

    SqlRenderer param(Object value) {
        params.add(value);
        return this;
    }

    SqlRenderer column(String id) {
        columnSql.accept(this, id);
        return this;
    }

    private SqlRenderer all(List<Expr> list, String separator) {
        for (int i = 0; i < list.size(); i++) {
            raw(i == 0 ? "" : separator).expr(list.get(i));
        }
        return this;
    }

    /** The parts are SQL fragments and expressions, in order. */
    private SqlRenderer parts(Object... parts) {
        for (Object p : parts) {
            if (p instanceof Expr e) {
                expr(e);
            } else {
                raw((String) p);
            }
        }
        return this;
    }

    /**
     * In H2 numbers are converted to get the same results as in Java and Oracle. A comparison with a fixed value does
     * not need that, and without it the database can use an index.
     */
    SqlRenderer expr(Expr e) {
        boolean h2 = dialect == SqlDialect.H2;
        return switch (e) {
            case Expr.Literal l -> literal(l);
            case Expr.Column c -> h2 && c.type() == ColumnType.NUMBER
                    ? raw("cast(").column(c.id()).raw(" as decfloat(34))") : column(c.id());
            case Expr.Arithmetic a -> arithmetic(a);
            case Expr.Concat c -> h2
                    ? parts("(coalesce(", c.left(), ", '') || coalesce(", c.right(), ", ''))")
                    : parts("(", c.left(), " || ", c.right(), ")");
            case Expr.Case c -> {
                raw("(case");
                c.whens().forEach(w -> parts(" when ", w.condition(), " then ", w.result()));
                if (c.otherwise() != null) {
                    parts(" else ", c.otherwise());
                }
                yield raw(" end)");
            }
            // Text search runs on every row, so do not convert the position to a decimal number each time.
            case Expr.Compare c when c.left() instanceof Expr.Call f && f.fn() == Fn.INSTR
                    && c.right() instanceof Expr.Literal l && BigDecimal.ZERO.equals(l.value()) ->
                textSearch(f, c.op());
            case Expr.Compare c -> c.left() instanceof Expr.Column x && c.right() instanceof Expr.Literal
                    ? raw("(").column(x.id()).raw(" " + c.op() + " ").bound((Expr.Literal) c.right()).raw(")")
                    : parts("(", c.left(), " " + c.op() + " ", c.right(), ")");
            // H2 treats backslash as an escape by default; Oracle does not.
            case Expr.Like l -> parts("(", l.value(), " like ", l.pattern(), h2 ? " escape '')" : ")");
            case Expr.In in -> (in.value() instanceof Expr.Column x && in.options().stream()
                    .allMatch(Expr.Literal.class::isInstance) ? raw("(").column(x.id()) : parts("(", in.value()))
                            .raw(" in (").all(in.options(), ", ").raw("))");
            case Expr.IsNull n -> n.value() instanceof Expr.Column x ? raw("(").column(x.id()).raw(" is null)")
                    : parts("(", n.value(), " is null)");
            case Expr.Not n -> parts("(not ", n.value(), ")");
            case Expr.And a -> raw("(").all(a.terms(), " and ").raw(")");
            case Expr.Or o -> raw("(").all(o.terms(), " or ").raw(")");
            case Expr.Call c -> call(c);
        };
    }

    /** instr(upper(x), TEXT) &gt; 0, which H2 finds about twice as fast with ilike. */
    private SqlRenderer textSearch(Expr.Call instr, String op) {
        if (dialect == SqlDialect.H2 && op.equals(">") && instr.args().get(1) instanceof Expr.Literal l
                && instr.args().get(0) instanceof Expr.Call upper && upper.fn() == Fn.UPPER
                // No wildcards, and no SS, which is also the upper case of one other letter.
                && l.value() instanceof String text && text.matches("[ -~&&[^%_]]+") && !text.contains("SS")) {
            return parts("(", upper.args().getFirst(), " ilike ? escape '')").param("%" + text + "%");
        }
        return parts("(", instr, " " + op + " 0)");
    }

    /** A value to compare a column with. H2 would repeat a cast for every row, and knows the type from the column. */
    private SqlRenderer bound(Expr.Literal l) {
        return dialect == SqlDialect.H2 && l.value() != null && l.type() != ColumnType.BOOLEAN
                ? raw("?").param(l.value()) : literal(l);
    }

    private SqlRenderer literal(Expr.Literal l) {
        ColumnType type = l.type() == null ? ColumnType.TEXT : l.type();
        if (type == ColumnType.BOOLEAN && l.value() != null) {
            return raw(dialect == SqlDialect.H2 ? l.value().toString() : (Boolean) l.value() ? "1" : "0");
        }
        boolean h2 = dialect == SqlDialect.H2;
        String sqlType = switch (type) {
            case NUMBER -> h2 ? "decfloat(34)" : "number";
            case DATE -> "date";
            case DATETIME -> "timestamp";
            case BOOLEAN -> h2 ? "boolean" : "number";
            case TEXT -> h2 ? "varchar" : "varchar2(4000)";
        };
        if (h2 && l.value() instanceof BigDecimal n && n.scale() <= 0 && n.abs().compareTo(SMALL) < 0) {
            // Digits only, so this is safe, and H2 converts it once instead of for every row.
            return raw("cast(" + n.toBigInteger() + " as " + sqlType + ")");
        }
        return raw("cast(? as " + sqlType + ")").param(l.value());
    }

    private SqlRenderer arithmetic(Expr.Arithmetic a) {
        Expr l = a.left();
        Expr r = a.right();
        if (!l.type().isTemporal()) {
            return a.op() == '/' ? parts("(", l, " / nullif(", r, ", 0))") : parts("(", l, " " + a.op() + " ", r, ")");
        }
        if (dialect == SqlDialect.ORACLE) {
            return a.type() == ColumnType.NUMBER ? parts("(cast(", l, " as date) - cast(", r, " as date))")
                    : a.type() == ColumnType.DATE ? parts("(", l, " " + a.op() + " trunc(", r, "))")
                            : parts("(", l, " " + a.op() + " numtodsinterval(", r, ", 'DAY'))");
        }
        if (a.type() == ColumnType.NUMBER) {
            return l.type() == ColumnType.DATE && r.type() == ColumnType.DATE
                    ? parts("cast(datediff(day, ", r, ", ", l, ") as decfloat(34))")
                    : parts("(cast(datediff(second, ", r, ", ", l, ") as decfloat(34)) / 86400)");
        }
        String sign = a.op() == '-' ? "-" : "";
        return a.type() == ColumnType.DATE
                ? parts("dateadd(day, cast(trunc(" + sign, r, ", 0) as bigint), ", l, ")")
                : parts("dateadd(second, cast(trunc(" + sign, r, " * 86400, 0) as bigint), ", l, ")");
    }

    private SqlRenderer call(Expr.Call c) {
        boolean h2 = dialect == SqlDialect.H2;
        List<Expr> a = c.args();
        Expr x = a.getFirst();
        Expr y = a.size() > 1 ? a.get(1) : null;
        return switch (c.fn()) {
            case UPPER, LOWER, LTRIM, RTRIM, TRIM, INSTR, ABS, CEIL, FLOOR, SIGN, REPLACE, COALESCE, NULLIF ->
                raw(c.fn().name().toLowerCase() + "(").all(a, ", ").raw(")");
            case NVL -> raw("coalesce(").all(a, ", ").raw(")");
            case LENGTH -> h2 ? parts("char_length(", x, ")") : parts("length(", x, ")");
            case SUBSTR -> substr(a, h2);
            case LPAD, RPAD -> h2 ? padH2(c.fn() == Fn.LPAD, x, y, a.get(2))
                    : raw(c.fn().name().toLowerCase() + "(").all(a, ", ").raw(")");
            case ROUND, TRUNC -> y == null ? h2 ? parts("cast(", x, " as date)") : parts("trunc(", x, ")")
                    : parts(c.fn().name().toLowerCase() + "(", x, ", ", h2 ? "cast(" : "", y, h2 ? " as integer))" : ")");
            case MOD -> parts("mod(", x, ", nullif(", y, ", 0))");
            case POWER -> parts("power(", x, ", ", y, ")");
            case SQRT -> parts("sqrt(case when ", x, " >= 0 then ", x, " end)");
            case GREATEST, LEAST -> {
                raw("(case when ");
                for (int i = 0; i < a.size(); i++) {
                    parts(i == 0 ? "" : " or ", a.get(i), " is null");
                }
                yield raw(" then null else " + c.fn().name().toLowerCase() + "(").all(a, ", ").raw(") end)");
            }
            case TO_CHAR -> y != null ? parts("to_char(", h2 ? "cast(" : "", x, h2 ? " as timestamp), " : ", ", y, ")")
                    : h2 ? numberText(x) : parts("to_char(", x, ", 'TM9', 'NLS_NUMERIC_CHARACTERS=''.,''')");
            case TO_NUMBER -> h2 ? parts("cast(", x, " as decfloat(34))") : parts("to_number(", x, ")");
            case TO_DATE -> h2 ? parts("cast(", x, " as date)") : parts("to_date(", x, ", 'YYYY-MM-DD')");
            case ADD_MONTHS -> h2 ? parts("dateadd(month, cast(trunc(", y, ", 0) as bigint), ", x, ")")
                    : parts("add_months(", x, ", ", y, ")");
            case LAST_DAY -> h2
                    ? parts("cast(dateadd(day, -1, dateadd(month, 1, date_trunc(month, ", x, "))) as date)")
                    : parts("trunc(last_day(", x, "))");
            case YEAR, MONTH, DAY -> parts("extract(" + c.fn().name().toLowerCase() + " from ", x, ")");
            case REGEXP_LIKE -> parts("regexp_like(", x, ", ", y, ")");
        };
    }

    /** H2 pads with the first character of the fill text only, so the padding is built here. */
    private SqlRenderer padH2(boolean left, Expr text, Expr length, Expr fill) {
        parts("(case when char_length(", text, ") >= ", length, " then substring(", text, ", 1, cast(", length,
                " as integer)) else ");
        if (!left) {
            parts(text, " || ");
        }
        parts("substring(repeat(", fill, ", cast(", length, " as integer)), 1, cast(", length, " - char_length(", text,
                ") as integer))");
        if (left) {
            parts(" || ", text);
        }
        return raw(" end)");
    }

    /** Plain decimal text without trailing zeros or exponent. */
    private SqlRenderer numberText(Expr x) {
        return parts("regexp_replace(regexp_replace(cast(cast(", x,
                " as decimal(60, 20)) as varchar), '(\\.\\d*?)0+$', '$1'), '\\.$', '')");
    }

    private SqlRenderer substr(List<Expr> a, boolean h2) {
        if (!h2) {
            return raw("substr(").all(a, ", ").raw(")");
        }
        Expr text = a.get(0);
        Expr start = a.get(1);
        // H2 counts a start of zero or below differently from Oracle.
        Expr zero = Exprs.literal(BigDecimal.ZERO);
        Expr one = Exprs.literal(BigDecimal.ONE);
        Expr length = Exprs.call(Fn.LENGTH, List.of(text));
        Expr fromEnd = Exprs.arithmetic('+', Exprs.arithmetic('+', length, start), one);
        parts("(case when ", start, " < 0 and ", fromEnd, " < 1 then '' else substring(", text, ", cast(case when ",
                start, " < 0 then ", fromEnd, " else greatest(", start, ", 1) end as integer)");
        if (a.size() > 2) {
            parts(", cast(greatest(", a.get(2), ", ", zero, ") as integer)");
        }
        return raw(") end)");
    }
}
