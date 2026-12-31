package org.vaadin.addons.interactivereport.engine.expr;

/** The functions users may call. Anything else is rejected by the parser. */
public enum Fn {
    UPPER(1, 1, "UPPER(text)"), LOWER(1, 1, "LOWER(text)"), LENGTH(1, 1, "LENGTH(text)"),
    SUBSTR(2, 3, "SUBSTR(text, start, length)"), INSTR(2, 2, "INSTR(text, search)"),
    REPLACE(3, 3, "REPLACE(text, from, to)"),
    TRIM(1, 1, "TRIM(text)"), LTRIM(1, 1, "LTRIM(text)"), RTRIM(1, 1, "RTRIM(text)"),
    LPAD(2, 3, "LPAD(text, length, fill)"), RPAD(2, 3, "RPAD(text, length, fill)"),
    ABS(1, 1, "ABS(number)"), ROUND(1, 2, "ROUND(number, decimals)"),
    TRUNC(1, 2, "TRUNC(number or date, decimals)"),
    CEIL(1, 1, "CEIL(number)"), FLOOR(1, 1, "FLOOR(number)"), MOD(2, 2, "MOD(number, divisor)"),
    POWER(2, 2, "POWER(number, exponent)"), SQRT(1, 1, "SQRT(number)"), SIGN(1, 1, "SIGN(number)"),
    COALESCE(2, 10, "COALESCE(value, value, …)"), NVL(2, 2, "NVL(value, if_null)"),
    NULLIF(2, 2, "NULLIF(value, value)"),
    GREATEST(2, 10, "GREATEST(value, value, …)"), LEAST(2, 10, "LEAST(value, value, …)"),
    TO_CHAR(1, 2, "TO_CHAR(date, 'YYYY-MM')"), TO_NUMBER(1, 1, "TO_NUMBER(text)"),
    TO_DATE(1, 1, "TO_DATE('2026-12-31')"),
    ADD_MONTHS(2, 2, "ADD_MONTHS(date, months)"), LAST_DAY(1, 1, "LAST_DAY(date)"),
    YEAR(1, 1, "YEAR(date)"), MONTH(1, 1, "MONTH(date)"), DAY(1, 1, "DAY(date)"),
    REGEXP_LIKE(2, 2, "REGEXP_LIKE(text, 'pattern')");

    final int minArgs;
    final int maxArgs;
    private final String signature;

    Fn(int minArgs, int maxArgs, String signature) {
        this.minArgs = minArgs;
        this.maxArgs = maxArgs;
        this.signature = signature;
    }

    /** How to call the function, for help texts. */
    public String signature() {
        return signature;
    }
}
