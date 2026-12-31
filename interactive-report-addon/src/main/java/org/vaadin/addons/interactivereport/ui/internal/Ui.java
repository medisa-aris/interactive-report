package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.select.Select;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;

/** Small building blocks shared by the dialogs. */
final class Ui {
    private Ui() {
    }

    /** An icon button with a tooltip that also serves as its accessible name. */
    static Button iconButton(VaadinIcon icon, String text, Runnable onClick) {
        Button b = new Button(new Icon(icon), e -> onClick.run());
        b.addThemeVariants(ButtonVariant.TERTIARY);
        b.addClassName("ir-icon-button");
        b.setAriaLabel(text);
        b.setTooltipText(text);
        return b;
    }

    static ComboBox<ColumnInfo> columnBox(String label, List<ColumnInfo> columns) {
        ComboBox<ColumnInfo> box = new ComboBox<>(label);
        box.setItemLabelGenerator(ColumnInfo::label);
        box.setItems(columns);
        return box;
    }

    static ComboBox<ColumnInfo> columnBox(String label, List<ColumnInfo> columns, Predicate<ColumnInfo> filter) {
        return columnBox(label, columns.stream().filter(filter).toList());
    }

    static void select(ComboBox<ColumnInfo> box, String id) {
        box.setValue(box.getListDataView().getItems().filter(c -> c.id().equals(id)).findFirst().orElse(null));
    }

    static String id(ComboBox<ColumnInfo> box) {
        return box.getValue() == null ? null : box.getValue().id();
    }

    static <T> Select<T> select(String label, List<T> items, Function<T, String> text) {
        Select<T> s = new Select<>();
        s.setLabel(label);
        s.setItemLabelGenerator(i -> i == null ? "" : text.apply(i));
        s.setItems(items);
        return s;
    }

    static Div div(String className, Component... children) {
        Div d = new Div(children);
        d.addClassName(className);
        return d;
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
