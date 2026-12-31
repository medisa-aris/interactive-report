package org.vaadin.addons.interactivereport.engine.expr;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.vaadin.addons.interactivereport.model.ColumnType;

/**
 * Parses the expression language of row filters and computations: a small subset of SQL. Columns are named by alias
 * ({@code F}), id ({@code status}) or quoted label ({@code "Assigned To"}).
 */
public final class ExpressionParser {
    private static final int MAX_LENGTH = 4000;
    private static final int MAX_DEPTH = 60;

    private final List<Token> tokens;
    private final Map<String, ColumnRef> columns = new HashMap<>();
    private final LocalDateTime now;
    private int pos;
    private int depth;

    private enum Kind {
        NUMBER, STRING, NAME, QUOTED, SYMBOL, END
    }

    private record Token(Kind kind, String text) {
    }

    private ExpressionParser(String source, Collection<ColumnRef> refs, LocalDateTime now) {
        if (source == null || source.isBlank()) {
            throw new ExpressionException("Enter an expression");
        }
        if (source.length() > MAX_LENGTH) {
            throw new ExpressionException("The expression is too long");
        }
        this.tokens = tokenize(source);
        this.now = now;
        // Later entries win: an id is more specific than a label, and an alias yields to a real column id.
        refs.forEach(c -> columns.put(c.label().toUpperCase(Locale.ROOT), c));
        refs.forEach(c -> columns.put(c.alias().toUpperCase(Locale.ROOT), c));
        refs.forEach(c -> columns.put(c.id().toUpperCase(Locale.ROOT), c));
    }

    /** Parses a condition for a row filter. */
    public static Expr parseCondition(String source, Collection<ColumnRef> columns, LocalDateTime now) {
        Expr e = new ExpressionParser(source, columns, now).parseAll();
        if (e.type() != ColumnType.BOOLEAN) {
            throw new ExpressionException("A filter must be a condition, for example F = 'Closed'");
        }
        return e;
    }

    /** Parses the value of a computed column. */
    public static Expr parseValue(String source, Collection<ColumnRef> columns, LocalDateTime now) {
        Expr e = new ExpressionParser(source, columns, now).parseAll();
        if (e.type() == ColumnType.BOOLEAN) {
            throw new ExpressionException("The result must be text, a number or a date. Use CASE WHEN … THEN … END");
        }
        if (e.type() == null) {
            throw new ExpressionException("The result cannot be just NULL");
        }
        return e;
    }

    private Expr parseAll() {
        Expr e = or();
        if (peek().kind != Kind.END) {
            throw unexpected();
        }
        return e;
    }

    private Expr or() {
        if (++depth > MAX_DEPTH) {
            throw new ExpressionException("The expression is nested too deeply");
        }
        List<Expr> terms = new ArrayList<>(List.of(and()));
        while (acceptWord("OR")) {
            terms.add(and());
        }
        depth--;
        return terms.size() == 1 ? terms.getFirst() : Exprs.or(terms);
    }

    private Expr and() {
        List<Expr> terms = new ArrayList<>(List.of(not()));
        while (acceptWord("AND")) {
            terms.add(not());
        }
        return terms.size() == 1 ? terms.getFirst() : Exprs.and(terms);
    }

    private Expr not() {
        boolean negate = false;
        while (acceptWord("NOT")) {
            negate = !negate;
        }
        Expr e = predicate();
        return negate ? Exprs.not(e) : e;
    }

    private Expr predicate() {
        Expr left = additive();
        Token t = peek();
        if (t.kind == Kind.SYMBOL && List.of("=", "!=", "<>", "<", "<=", ">", ">=").contains(t.text)) {
            pos++;
            return Exprs.compare(t.text.equals("!=") ? "<>" : t.text, left, additive());
        }
        if (acceptWord("IS")) {
            boolean negate = acceptWord("NOT");
            expectWord("NULL");
            Expr e = new Expr.IsNull(left);
            return negate ? Exprs.not(e) : e;
        }
        boolean negate = acceptWord("NOT");
        Expr result;
        if (acceptWord("LIKE")) {
            result = Exprs.like(left, additive());
        } else if (acceptWord("BETWEEN")) {
            Expr low = additive();
            expectWord("AND");
            result = Exprs.between(left, low, additive());
        } else if (acceptWord("IN")) {
            expect("(");
            List<Expr> options = new ArrayList<>();
            do {
                options.add(additive());
            } while (accept(","));
            expect(")");
            result = Exprs.in(left, options);
        } else if (negate) {
            throw unexpected();
        } else {
            return left;
        }
        return negate ? Exprs.not(result) : result;
    }

    private Expr additive() {
        Expr left = multiplicative();
        while (true) {
            if (accept("+")) {
                left = Exprs.arithmetic('+', left, multiplicative());
            } else if (accept("-")) {
                left = Exprs.arithmetic('-', left, multiplicative());
            } else if (accept("||")) {
                left = Exprs.concat(left, multiplicative());
            } else {
                return left;
            }
        }
    }

    private Expr multiplicative() {
        Expr left = unary();
        while (true) {
            if (accept("*")) {
                left = Exprs.arithmetic('*', left, unary());
            } else if (accept("/")) {
                left = Exprs.arithmetic('/', left, unary());
            } else {
                return left;
            }
        }
    }

    private Expr unary() {
        boolean negate = false;
        while (true) {
            if (accept("-")) {
                negate = !negate;
            } else if (!accept("+")) {
                break;
            }
        }
        Expr e = primary();
        return negate ? Exprs.arithmetic('-', Exprs.literal(BigDecimal.ZERO), e) : e;
    }

    private Expr primary() {
        Token t = next();
        switch (t.kind) {
            case NUMBER:
                return Exprs.parse(t.text, ColumnType.NUMBER);
            case STRING:
                return Exprs.literal(t.text);
            case QUOTED:
                return column(t.text);
            case SYMBOL:
                if (t.text.equals("(")) {
                    Expr e = or();
                    expect(")");
                    return e;
                }
                break;
            case NAME:
                return name(t.text);
            default:
        }
        pos--;
        throw unexpected();
    }

    private Expr name(String name) {
        String upper = name.toUpperCase(Locale.ROOT);
        if (accept("(")) {
            Fn fn;
            try {
                fn = Fn.valueOf(upper);
            } catch (IllegalArgumentException e) {
                throw new ExpressionException("Unknown function " + name);
            }
            List<Expr> args = new ArrayList<>();
            if (!accept(")")) {
                do {
                    args.add(or());
                } while (accept(","));
                expect(")");
            }
            return Exprs.call(fn, args);
        }
        if (columns.containsKey(upper)) {
            return column(name);
        }
        return switch (upper) {
            case "NULL" -> new Expr.Literal(null, null);
            case "TRUE" -> Exprs.literal(Boolean.TRUE);
            case "FALSE" -> Exprs.literal(Boolean.FALSE);
            case "SYSDATE" -> Exprs.literal(now);
            case "CASE" -> caseWhen();
            default -> throw new ExpressionException("Unknown column " + name);
        };
    }

    private Expr caseWhen() {
        List<Expr.Case.When> whens = new ArrayList<>();
        expectWord("WHEN");
        do {
            Expr condition = or();
            expectWord("THEN");
            whens.add(new Expr.Case.When(condition, additive()));
        } while (acceptWord("WHEN"));
        Expr otherwise = acceptWord("ELSE") ? additive() : null;
        expectWord("END");
        return Exprs.caseWhen(whens, otherwise);
    }

    private Expr column(String name) {
        ColumnRef c = columns.get(name.toUpperCase(Locale.ROOT));
        if (c == null) {
            throw new ExpressionException("Unknown column " + name);
        }
        return new Expr.Column(c.id(), c.type());
    }

    private Token peek() {
        return tokens.get(pos);
    }

    private Token next() {
        Token t = tokens.get(pos);
        if (t.kind == Kind.END) {
            throw unexpected();
        }
        pos++;
        return t;
    }

    private boolean accept(String symbol) {
        boolean match = peek().kind == Kind.SYMBOL && peek().text.equals(symbol);
        pos += match ? 1 : 0;
        return match;
    }

    private boolean acceptWord(String word) {
        boolean match = peek().kind == Kind.NAME && peek().text.equalsIgnoreCase(word);
        pos += match ? 1 : 0;
        return match;
    }

    private void expect(String symbol) {
        if (!accept(symbol)) {
            throw new ExpressionException("Expected " + symbol + at());
        }
    }

    private void expectWord(String word) {
        if (!acceptWord(word)) {
            throw new ExpressionException("Expected " + word + at());
        }
    }

    private ExpressionException unexpected() {
        return new ExpressionException(peek().kind == Kind.END ? "The expression is incomplete"
                : "Unexpected '" + peek().text + "'");
    }

    private String at() {
        return peek().kind == Kind.END ? " at the end" : " before '" + peek().text + "'";
    }

    private static List<Token> tokenize(String s) {
        List<Token> result = new ArrayList<>();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            int start = i;
            if (Character.isWhitespace(c)) {
                i++;
            } else if (c >= '0' && c <= '9' || c == '.') {
                while (i < s.length() && (s.charAt(i) >= '0' && s.charAt(i) <= '9' || s.charAt(i) == '.')) {
                    i++;
                }
                result.add(new Token(Kind.NUMBER, s.substring(start, i)));
            } else if (Character.isLetter(c) || c == '_') {
                while (i < s.length() && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_')) {
                    i++;
                }
                result.add(new Token(Kind.NAME, s.substring(start, i)));
            } else if (c == '\'' || c == '"') {
                StringBuilder text = new StringBuilder();
                i++;
                while (true) {
                    if (i >= s.length()) {
                        throw new ExpressionException("Missing closing " + c);
                    }
                    if (s.charAt(i) == c) {
                        if (i + 1 < s.length() && s.charAt(i + 1) == c) {
                            i++;
                        } else {
                            break;
                        }
                    }
                    text.append(s.charAt(i++));
                }
                i++;
                result.add(new Token(c == '"' ? Kind.QUOTED : Kind.STRING, text.toString()));
            } else {
                String two = i + 1 < s.length() ? s.substring(i, i + 2) : "";
                String symbol = List.of("!=", "<>", "<=", ">=", "||").contains(two) ? two : String.valueOf(c);
                if (symbol.length() == 1 && "=<>+-*/(),".indexOf(c) < 0) {
                    throw new ExpressionException("Unexpected '" + c + "'");
                }
                i += symbol.length();
                result.add(new Token(Kind.SYMBOL, symbol));
            }
        }
        result.add(new Token(Kind.END, ""));
        return result;
    }
}
