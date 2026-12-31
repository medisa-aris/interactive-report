package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.customfield.CustomField;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.listbox.MultiSelectListBox;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;

/** Two lists to choose which columns are displayed, and in what order. The value holds the displayed ids. */
class ColumnShuttle extends CustomField<List<String>> {
    private final Map<String, String> labels = new LinkedHashMap<>();
    private final List<String> initial;
    private final MultiSelectListBox<String> hidden = new MultiSelectListBox<>();
    private final MultiSelectListBox<String> shown = new MultiSelectListBox<>();
    private List<String> value = new ArrayList<>();

    ColumnShuttle(ReportContext ctx) {
        for (ColumnInfo c : ctx.columns()) {
            labels.put(c.id(), c.label());
        }
        initial = ctx.state().columns();
        hidden.setItemLabelGenerator(labels::get);
        shown.setItemLabelGenerator(labels::get);
        Div move = Ui.div("ir-shuttle-buttons",
                Ui.iconButton(VaadinIcon.ROTATE_LEFT, ctx.t("shuttle.reset"), () -> change(new ArrayList<>(initial))),
                Ui.iconButton(VaadinIcon.ANGLE_DOUBLE_RIGHT, ctx.t("shuttle.addAll"), () -> add(hiddenIds())),
                Ui.iconButton(VaadinIcon.ANGLE_RIGHT, ctx.t("shuttle.add"), () -> add(hidden.getSelectedItems())),
                Ui.iconButton(VaadinIcon.ANGLE_LEFT, ctx.t("shuttle.remove"),
                        () -> remove(shown.getSelectedItems())),
                Ui.iconButton(VaadinIcon.ANGLE_DOUBLE_LEFT, ctx.t("shuttle.removeAll"),
                        () -> remove(Set.copyOf(value))));
        Div order = Ui.div("ir-shuttle-buttons",
                Ui.iconButton(VaadinIcon.ANGLE_DOUBLE_UP, ctx.t("shuttle.top"), () -> move(-1, true)),
                Ui.iconButton(VaadinIcon.ANGLE_UP, ctx.t("shuttle.up"), () -> move(-1, false)),
                Ui.iconButton(VaadinIcon.ANGLE_DOWN, ctx.t("shuttle.down"), () -> move(1, false)),
                Ui.iconButton(VaadinIcon.ANGLE_DOUBLE_DOWN, ctx.t("shuttle.bottom"), () -> move(1, true)));
        add(Ui.div("ir-shuttle", list(ctx.t("shuttle.hidden"), hidden), move, list(ctx.t("shuttle.shown"), shown),
                order));
        setValue(initial);
    }

    private static Div list(String title, MultiSelectListBox<String> box) {
        box.getElement().setAttribute("aria-label", title);
        return Ui.div("ir-shuttle-list", new Span(title), Ui.div("ir-shuttle-items", box));
    }

    private List<String> hiddenIds() {
        return labels.keySet().stream().filter(id -> !value.contains(id)).toList();
    }

    private void add(Iterable<String> ids) {
        List<String> next = new ArrayList<>(value);
        // Keep the source order, whatever order the items were clicked in.
        Set<String> wanted = new LinkedHashSet<>();
        ids.forEach(wanted::add);
        labels.keySet().stream().filter(wanted::contains).forEach(next::add);
        change(next);
        shown.setValue(wanted);
    }

    private void remove(Set<String> ids) {
        change(new ArrayList<>(value.stream().filter(id -> !ids.contains(id)).toList()));
        hidden.setValue(ids);
    }

    private void move(int direction, boolean toEnd) {
        Set<String> selected = Set.copyOf(shown.getSelectedItems());
        List<String> next = new ArrayList<>(value);
        if (toEnd) {
            List<String> moving = next.stream().filter(selected::contains).toList();
            next.removeAll(moving);
            next.addAll(direction < 0 ? 0 : next.size(), moving);
        } else {
            for (int n = 0; n < next.size(); n++) {
                int i = direction < 0 ? n : next.size() - 1 - n;
                int j = i + direction;
                if (selected.contains(next.get(i)) && j >= 0 && j < next.size() && !selected.contains(next.get(j))) {
                    java.util.Collections.swap(next, i, j);
                }
            }
        }
        change(next);
        shown.setValue(selected);
    }

    private void change(List<String> next) {
        show(next);
        updateValue();
    }

    private void show(List<String> next) {
        value = next;
        shown.setItems(value);
        hidden.setItems(hiddenIds());
    }

    @Override
    protected List<String> generateModelValue() {
        return List.copyOf(value);
    }

    @Override
    protected void setPresentationValue(List<String> ids) {
        show(new ArrayList<>(ids == null ? List.of() : ids.stream().filter(labels::containsKey).toList()));
    }
}
