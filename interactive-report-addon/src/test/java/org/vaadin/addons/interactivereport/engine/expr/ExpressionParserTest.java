package org.vaadin.addons.interactivereport.engine.expr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.vaadin.addons.interactivereport.model.ColumnType;

class ExpressionParserTest {
    private static final List<ColumnRef> COLUMNS = List.of(new ColumnRef("n", "Number", ColumnType.NUMBER, "A"),
            new ColumnRef("t", "Some Text", ColumnType.TEXT, "B"), new ColumnRef("d", "Day", ColumnType.DATE, "D"));

    private static Object eval(String text) {
        Map<String, Object> row = Map.of("n", BigDecimal.valueOf(5), "t", "abc");
        return new Evaluator().eval(ExpressionParser.parseValue(text, COLUMNS, LocalDateTime.now()), row::get);
    }

    @Test
    void followsPrecedence() {
        assertEquals(new BigDecimal("11"), eval("1 + A * 2"));
        assertEquals(new BigDecimal("12"), eval("(1 + n) * 2"));
        assertEquals(new BigDecimal("-3"), eval("2 - n"));
        assertEquals("abc!", eval("\"Some Text\" || '!'"));
        assertEquals("it's", eval("'it''s'"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "A +", "A = 1", "unknown", "DROP TABLE x", "SLEEP(5)", "A; B", "'open", "B * 2",
        "UPPER()", "A + D + D", "NULL", "TO_CHAR(d, 'YYYY'', evil')", "(select 1)", "A -- x", "1..2",
        "LPAD('x', 100000000)", "CASE WHEN 1 THEN 2 END"})
    void rejectsInvalidValues(String text) {
        assertThrows(ExpressionException.class, () -> eval(text));
    }

    @Test
    void rejectsDeepNestingAndCostlyPatterns() {
        assertThrows(ExpressionException.class, () -> eval("(".repeat(500) + "1" + ")".repeat(500)));
        Expr e = ExpressionParser.parseCondition("REGEXP_LIKE(B, '^(a+)+\\1$')", COLUMNS, LocalDateTime.now());
        assertThrows(ExpressionException.class, () -> new Evaluator().test(e, c -> "a".repeat(40) + "!"));
    }
}
