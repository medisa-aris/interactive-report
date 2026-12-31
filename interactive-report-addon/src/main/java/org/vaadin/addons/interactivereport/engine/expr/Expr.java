package org.vaadin.addons.interactivereport.engine.expr;

import java.util.List;
import java.util.function.UnaryOperator;
import org.vaadin.addons.interactivereport.model.ColumnType;

/**
 * Typed syntax tree shared by both engines: the Java engine evaluates it with {@link Evaluator}, the SQL engine
 * renders it with bind parameters. Build nodes with {@link Exprs}, which checks the types.
 */
public sealed interface Expr {

    /** Result type; null only for the NULL literal. */
    ColumnType type();

    /** Copy of this node with each direct child replaced. */
    Expr mapChildren(UnaryOperator<Expr> f);

    /** Replaces every column reference in the tree. */
    default Expr replaceColumns(java.util.function.Function<Column, Expr> f) {
        return this instanceof Column c ? f.apply(c) : mapChildren(e -> e.replaceColumns(f));
    }

    private static List<Expr> map(List<Expr> list, UnaryOperator<Expr> f) {
        return list.stream().map(f).toList();
    }

    record Literal(Object value, ColumnType type) implements Expr {
        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return this;
        }
    }

    record Column(String id, ColumnType type) implements Expr {
        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return this;
        }
    }

    /** op is one of + - * / */
    record Arithmetic(char op, Expr left, Expr right, ColumnType type) implements Expr {
        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return new Arithmetic(op, f.apply(left), f.apply(right), type);
        }
    }

    /** Text concatenation; null counts as empty text, as in Oracle. */
    record Concat(Expr left, Expr right) implements Expr {
        @Override
        public ColumnType type() {
            return ColumnType.TEXT;
        }

        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return new Concat(f.apply(left), f.apply(right));
        }
    }

    record Call(Fn fn, List<Expr> args, ColumnType type) implements Expr {
        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return new Call(fn, map(args, f), type);
        }
    }

    record Case(List<When> whens, Expr otherwise, ColumnType type) implements Expr {
        /** WHEN condition THEN result */
        public record When(Expr condition, Expr result) {
        }

        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return new Case(whens.stream().map(w -> new When(f.apply(w.condition), f.apply(w.result))).toList(),
                    otherwise == null ? null : f.apply(otherwise), type);
        }
    }

    /** Nodes that are true, false or unknown (null). */
    sealed interface Predicate extends Expr {
        @Override
        default ColumnType type() {
            return ColumnType.BOOLEAN;
        }
    }

    /** op is one of = &lt;&gt; &lt; &lt;= &gt; &gt;= */
    record Compare(String op, Expr left, Expr right) implements Predicate {
        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return new Compare(op, f.apply(left), f.apply(right));
        }
    }

    record Like(Expr value, Expr pattern) implements Predicate {
        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return new Like(f.apply(value), f.apply(pattern));
        }
    }

    record In(Expr value, List<Expr> options) implements Predicate {
        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return new In(f.apply(value), map(options, f));
        }
    }

    record IsNull(Expr value) implements Predicate {
        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return new IsNull(f.apply(value));
        }
    }

    record Not(Expr value) implements Predicate {
        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return new Not(f.apply(value));
        }
    }

    record And(List<Expr> terms) implements Predicate {
        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return new And(map(terms, f));
        }
    }

    record Or(List<Expr> terms) implements Predicate {
        @Override
        public Expr mapChildren(UnaryOperator<Expr> f) {
            return new Or(map(terms, f));
        }
    }
}
