package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.AbstractField;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.datetimepicker.DateTimePicker;
import com.vaadin.flow.component.shared.HasValidationProperties;
import com.vaadin.flow.component.textfield.BigDecimalField;
import com.vaadin.flow.component.textfield.TextField;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.vaadin.addons.interactivereport.edit.ColumnEditor;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.ValueFormatter;
import org.vaadin.addons.interactivereport.model.ColumnType;

/** Creates the input that fits a column. */
final class CellFields {
    private CellFields() {
    }

    /** @param onChange called with each new value that the user enters */
    static Component create(ReportContext ctx, ColumnInfo c, ColumnEditor editor, Object value,
            Consumer<Object> onChange) {
        List<Object> options = editor.options();
        if (options != null) {
            return choice(ctx, c, editor, options, value, onChange);
        }
        return switch (c.type()) {
            case BOOLEAN -> ready(new Checkbox(), Boolean.TRUE.equals(value), onChange);
            case NUMBER -> {
                BigDecimalField f = new BigDecimalField();
                f.setLocale(ctx.messages().locale());
                yield ready(f, value == null ? null : plain((BigDecimal) value), onChange);
            }
            case DATE -> {
                DatePicker f = new DatePicker();
                f.setLocale(ctx.messages().locale());
                f.setAutoOpen(false);
                yield ready(f, (java.time.LocalDate) value, onChange);
            }
            case DATETIME -> {
                DateTimePicker f = new DateTimePicker();
                f.setLocale(ctx.messages().locale());
                f.setAutoOpen(false);
                yield ready(f, (java.time.LocalDateTime) value, onChange);
            }
            case TEXT -> {
                TextField f = new TextField();
                if (editor.maxLength() != null) {
                    f.setMaxLength(editor.maxLength());
                }
                yield ready(f, value == null ? "" : (String) value, onChange);
            }
        };
    }

    /** 1E+3 would be shown as such. */
    private static BigDecimal plain(BigDecimal n) {
        return n.scale() < 0 ? n.setScale(0) : n;
    }

    private static Component choice(ReportContext ctx, ColumnInfo c, ColumnEditor editor, List<Object> options,
            Object value, Consumer<Object> onChange) {
        ComboBox<Object> f = new ComboBox<>();
        List<Object> all = new ArrayList<>(options);
        if (value != null && !all.contains(value)) {
            all.addFirst(value);
        }
        ValueFormatter formatter = ctx.formatter();
        f.setItemLabelGenerator(v -> v instanceof Boolean ? ctx.t("value." + v) : formatter.format(v, c.format()));
        f.setItems(all);
        f.setClearButtonVisible(!editor.isRequired());
        if (editor.allowsOtherValues() && c.type() == ColumnType.TEXT) {
            f.setAllowCustomValue(true);
            f.addCustomValueSetListener(e -> {
                all.add(e.getDetail());
                f.setItems(all);
                f.setValue(e.getDetail());
                onChange.accept(e.getDetail());
            });
        }
        return ready(f, value, onChange);
    }

    private static <V, C extends AbstractField<C, V>> Component ready(C field, V value, Consumer<Object> onChange) {
        field.setValue(value == null ? field.getEmptyValue() : value);
        field.addValueChangeListener(e -> {
            if (e.isFromClient()) {
                onChange.accept(e.getValue());
            }
        });
        return field;
    }

    /** Shows or clears a message at a field. */
    static void error(Component field, String message) {
        if (field instanceof HasValidationProperties v) {
            v.setErrorMessage(message);
            v.setInvalid(message != null);
        }
    }
}
