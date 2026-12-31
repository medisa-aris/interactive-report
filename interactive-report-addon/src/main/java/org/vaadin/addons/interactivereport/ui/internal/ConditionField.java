package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.combobox.MultiSelectComboBox;
import com.vaadin.flow.component.customfield.CustomField;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.datetimepicker.DateTimePicker;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.IntegerField;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.Condition;
import org.vaadin.addons.interactivereport.model.Operator;

/** Edits a {@link Condition}: column, operator and as many values as the operator needs. */
class ConditionField extends CustomField<Condition> {
    private static final int SUGGESTIONS = 500;

    private final transient ReportContext ctx;
    private final ComboBox<ColumnInfo> column;
    private final Select<Operator> operator;
    private final Div values = Ui.div("ir-values");
    private transient List<Editor> editors = List.of();

    /** One input for a value, as text. */
    private record Editor(Component component, Supplier<String> get, Consumer<String> set) {
    }

    ConditionField(ReportContext ctx) {
        this.ctx = ctx;
        column = Ui.columnBox(ctx.t("column"), ctx.columns(), ColumnInfo::filterable);
        operator = Ui.select(ctx.t("operator"), List.of(), ctx.messages()::operator);
        column.addValueChangeListener(e -> {
            Operator before = operator.getValue();
            List<Operator> list = column.getValue() == null ? List.of() : Operator.forType(column.getValue().type());
            operator.setItems(list);
            operator.setValue(before != null && list.contains(before) ? before : list.isEmpty() ? null : list.getFirst());
            buildValues();
        });
        operator.addValueChangeListener(e -> {
            if (e.isFromClient()) {
                List<String> old = editors.stream().map(x -> x.get().get()).toList();
                buildValues();
                if (old.size() == editors.size() && !operator.getValue().isRelativeTime()) {
                    for (int i = 0; i < old.size(); i++) {
                        editors.get(i).set().accept(old.get(i));
                    }
                }
            }
        });
        add(Ui.div("ir-condition", column, operator, values));
        List<ColumnInfo> all = column.getListDataView().getItems().toList();
        if (!all.isEmpty()) {
            column.setValue(all.stream().filter(c -> ctx.state().columns().contains(c.id())).findFirst()
                    .orElse(all.getFirst()));
        }
    }

    private void buildValues() {
        values.removeAll();
        ColumnInfo c = column.getValue();
        Operator o = operator.getValue();
        List<Editor> list = new ArrayList<>();
        if (c != null && o != null) {
            if (o.isRelativeTime()) {
                list.add(amount());
                list.add(unit());
            } else if (o == Operator.IN || o == Operator.NOT_IN) {
                list.add(many(c));
            } else {
                for (int i = 0; i < o.operands(); i++) {
                    list.add(single(c, o, i == 0 ? "expression" : "and"));
                }
            }
        }
        editors = list;
        editors.forEach(e -> values.add(e.component()));
    }

    private Editor amount() {
        IntegerField f = new IntegerField(ctx.t("amount"));
        f.setMin(1);
        f.setValue(1);
        f.setStepButtonsVisible(true);
        return new Editor(f, () -> f.getValue() == null ? null : f.getValue().toString(),
                v -> f.setValue(Integer.valueOf(v)));
    }

    private Editor unit() {
        Select<Operator.TimeUnit> s = Ui.select(ctx.t("unit"), List.of(Operator.TimeUnit.values()),
                u -> ctx.t("unit." + u));
        s.setValue(Operator.TimeUnit.DAYS);
        return new Editor(s, () -> s.getValue().name(), v -> s.setValue(Operator.TimeUnit.valueOf(v)));
    }

    private Editor single(ColumnInfo c, Operator o, String labelKey) {
        String label = ctx.t(labelKey);
        switch (c.type()) {
            case BOOLEAN: {
                Select<String> s = Ui.select(label, List.of("true", "false"), v -> ctx.t("value." + v));
                s.setValue("true");
                return new Editor(s, s::getValue, s::setValue);
            }
            case DATE: {
                DatePicker p = new DatePicker(label);
                p.setLocale(ctx.messages().locale());
                return new Editor(p, () -> p.getValue() == null ? null : p.getValue().toString(),
                        v -> p.setValue(v == null ? null : LocalDate.parse(v.substring(0, 10))));
            }
            case DATETIME: {
                DateTimePicker p = new DateTimePicker(label);
                p.setLocale(ctx.messages().locale());
                return new Editor(p, () -> p.getValue() == null ? null : p.getValue().toString(),
                        v -> p.setValue(v == null ? null : v.length() <= 10 ? LocalDate.parse(v).atStartOfDay()
                                : LocalDateTime.parse(v)));
            }
            default: {
                ComboBox<String> box = new ComboBox<>(label);
                box.setAllowCustomValue(true);
                boolean suggest = c.type() == ColumnType.NUMBER || o == Operator.EQ || o == Operator.NE;
                box.setItems(suggest ? suggestions(c) : List.of());
                box.addCustomValueSetListener(e -> box.setValue(e.getDetail()));
                return new Editor(box, box::getValue, box::setValue);
            }
        }
    }

    private Editor many(ColumnInfo c) {
        MultiSelectComboBox<String> box = new MultiSelectComboBox<>(ctx.t("values"));
        box.setItems(suggestions(c));
        box.setAllowCustomValue(true);
        box.addCustomValueSetListener(e -> {
            LinkedHashSet<String> next = new LinkedHashSet<>(box.getValue());
            next.add(e.getDetail());
            box.setValue(next);
        });
        // The values are read directly in read(), because they may contain any separator.
        return new Editor(box, () -> null, v -> { });
    }

    private List<String> suggestions(ColumnInfo c) {
        return ctx.engine().distinctValues(ctx.state(), c.id(), SUGGESTIONS).stream().filter(Objects::nonNull)
                .map(v -> v instanceof BigDecimal n ? n.toPlainString() : v.toString()).filter(s -> !s.isEmpty())
                .toList();
    }

    /** The condition, or an exception that says what is missing. */
    Condition read() {
        if (column.getValue() == null || operator.getValue() == null) {
            throw new ReportException(ctx.t("error.column"));
        }
        List<String> list = new ArrayList<>();
        for (Editor e : editors) {
            if (e.component() instanceof MultiSelectComboBox<?> box) {
                box.getValue().forEach(v -> list.add((String) v));
            } else {
                list.add(e.get().get());
            }
        }
        if (list.stream().anyMatch(v -> v == null || v.isEmpty()) || list.isEmpty()
                && operator.getValue().operands() != 0) {
            throw new ReportException(ctx.t("error.value"));
        }
        return new Condition(column.getValue().id(), operator.getValue(), list);
    }

    @Override
    protected Condition generateModelValue() {
        try {
            return read();
        } catch (ReportException e) {
            return null;
        }
    }

    @Override
    protected void setPresentationValue(Condition c) {
        if (c == null) {
            return;
        }
        Ui.select(column, c.column());
        operator.setValue(c.operator());
        buildValues();
        if (!editors.isEmpty() && editors.getFirst().component() instanceof MultiSelectComboBox<?> box) {
            @SuppressWarnings("unchecked")
            MultiSelectComboBox<String> strings = (MultiSelectComboBox<String>) box;
            strings.setValue(new LinkedHashSet<>(c.values()));
        } else {
            for (int i = 0; i < editors.size(); i++) {
                editors.get(i).set().accept(c.values().get(i));
            }
        }
    }
}
