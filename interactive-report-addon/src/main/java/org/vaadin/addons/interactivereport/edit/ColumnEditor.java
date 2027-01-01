package org.vaadin.addons.interactivereport.edit;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import org.vaadin.addons.interactivereport.engine.ReportColumn;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.ReportRow;

/** Developer settings for editing one column. */
public final class ColumnEditor {
    private final ReportColumn column;
    private boolean readOnly;
    private boolean readOnlyOnUpdate;
    private boolean required;
    private BigDecimal min;
    private BigDecimal max;
    private Integer maxLength;
    private Supplier<List<?>> options;
    private boolean otherValues;
    private Supplier<?> defaultValue = () -> null;
    private final List<Function<ReportRow, String>> validators = new ArrayList<>();

    public ColumnEditor(ReportColumn column) {
        this.column = column;
    }

    public ReportColumn column() {
        return column;
    }

    /** Shows the column without letting users change it. */
    public ColumnEditor readOnly() {
        readOnly = true;
        return this;
    }

    /** Lets users fill the column in a new row, but not change it later. */
    public ColumnEditor readOnlyOnUpdate() {
        readOnlyOnUpdate = true;
        return this;
    }

    public boolean isReadOnly(boolean newRow) {
        return readOnly || readOnlyOnUpdate && !newRow;
    }

    public ColumnEditor required() {
        required = true;
        return this;
    }

    public boolean isRequired() {
        return required;
    }

    /** Smallest allowed number. */
    public ColumnEditor min(double value) {
        min = BigDecimal.valueOf(value);
        return this;
    }

    public BigDecimal min() {
        return min;
    }

    /** Largest allowed number. */
    public ColumnEditor max(double value) {
        max = BigDecimal.valueOf(value);
        return this;
    }

    public BigDecimal max() {
        return max;
    }

    /** Most characters in a text. */
    public ColumnEditor maxLength(int value) {
        maxLength = value;
        return this;
    }

    public Integer maxLength() {
        return maxLength;
    }

    /** Lets users choose from a list. */
    public ColumnEditor options(Object... values) {
        List<Object> list = Arrays.asList(values);
        return options(() -> list);
    }

    /** Lets users choose from a list that is read each time it is needed. */
    public ColumnEditor options(Supplier<List<?>> values) {
        options = values;
        return this;
    }

    /** Accepts values outside the list of options too. */
    public ColumnEditor allowOtherValues() {
        otherValues = true;
        return this;
    }

    public boolean allowsOtherValues() {
        return otherValues;
    }

    /** The options, or null when any value can be typed. */
    public List<Object> options() {
        return options == null ? null : options.get().stream().map(column.type()::normalize).toList();
    }

    /** The value in a new row. */
    public ColumnEditor defaultValue(Supplier<?> value) {
        defaultValue = value;
        return this;
    }

    public Object defaultValue() {
        return normalize(defaultValue.get());
    }

    /** Adds a rule. It gets the whole row and returns a message for the user, or null when all is well. */
    public ColumnEditor validator(Function<ReportRow, String> rule) {
        validators.add(rule);
        return this;
    }

    List<Function<ReportRow, String>> validators() {
        return validators;
    }

    /** Blank text counts as no value. */
    Object normalize(Object value) {
        Object v = column.type().normalize(value);
        return column.type() == ColumnType.TEXT && v != null && ((String) v).isBlank() ? null : v;
    }
}
