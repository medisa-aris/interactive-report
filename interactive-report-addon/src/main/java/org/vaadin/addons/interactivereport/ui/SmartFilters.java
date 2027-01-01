package org.vaadin.addons.interactivereport.ui;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.HasSize;
import com.vaadin.flow.component.HasStyle;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.CheckboxGroup;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dependency.CssImport;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.component.popover.PopoverPosition;
import com.vaadin.flow.data.provider.DataProvider;
import com.vaadin.flow.data.renderer.LitRenderer;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.vaadin.addons.interactivereport.engine.Parallel;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.engine.Restriction;
import org.vaadin.addons.interactivereport.engine.SmartFilterEngine;
import org.vaadin.addons.interactivereport.engine.SmartFilterEngine.Choice;
import org.vaadin.addons.interactivereport.engine.ValueFormatter;
import org.vaadin.addons.interactivereport.filter.FilterOption;
import org.vaadin.addons.interactivereport.filter.SmartFilter;
import org.vaadin.addons.interactivereport.filter.SmartFilterState;
import org.vaadin.addons.interactivereport.model.ColumnType;

/**
 * One search field that suggests filters from the data, modelled on the smart filters of Oracle APEX. Chips below the
 * field suggest the most useful choice for each column, with the number of rows; chosen filters move into the field.
 *
 * <pre>{@code
 * var report = new InteractiveReport(definition);
 * var filters = new SmartFilters(definition, "project", "status", "cost").connect(report);
 * filters.filter("cost").ranges(200, 1000);
 * add(filters, report);
 * }</pre>
 */
@CssImport("./ir/interactive-report.css")
public class SmartFilters extends Composite<Div> implements HasSize, HasStyle {
    private static final int CHOICES = 50;
    private static final int MATCHES_PER_COLUMN = 5;

    private final transient SmartFilterEngine engine;
    private final transient Map<String, SmartFilter> filters = new LinkedHashMap<>();
    private final transient List<Consumer<List<Restriction>>> listeners = new ArrayList<>();
    private final Div tokens = new Div();
    private final Div suggestions = new Div();
    private final Div field = new Div();
    private final ComboBox<Suggestion> input = new ComboBox<>();
    private final Button clear = new Button(new Icon(VaadinIcon.CLOSE_SMALL));
    private final Popover chooser = new Popover();
    private transient SmartFilterState state = SmartFilterState.EMPTY;
    private transient ReportMessages messages;
    private transient ValueFormatter formatter;
    private transient String lastText;
    private transient List<Suggestion> lastMatches = List.of();
    private int maxSuggestions = 10;

    private enum Type {
        TEXT, COLUMN, OPTION
    }

    /** An entry in the list below the field. */
    private record Suggestion(Type type, String column, String key, String label, Long count) {
    }

    /** @param columns the columns to offer, most important first */
    public SmartFilters(ReportDefinition definition, String... columns) {
        engine = new SmartFilterEngine(definition);
        for (String c : columns) {
            filters.put(c, new SmartFilter(definition.column(c)));
        }
        getContent().addClassName("ir-smart");
        field.addClassName("ir-smart-field");
        tokens.addClassName("ir-smart-tokens");
        suggestions.addClassName("ir-smart-suggestions");
        input.addClassName("ir-smart-input");
        input.setAllowCustomValue(true);
        input.setItemLabelGenerator(Suggestion::label);
        input.setRenderer(LitRenderer.<Suggestion>of("""
                <div class="ir-smart-item"><vaadin-icon icon=${item.icon}></vaadin-icon>
                <span><small>${item.column}</small> ${item.label}</span><small>${item.count}</small></div>""")
                .withProperty("icon", s -> switch (s.type()) {
                    case TEXT -> "vaadin:search";
                    case COLUMN -> "vaadin:filter";
                    case OPTION -> "vaadin:check-square-o";
                })
                .withProperty("column", s -> s.type() == Type.OPTION ? label(s.column()) : "")
                .withProperty("label", s -> s.type() == Type.TEXT ? messages.get("smart.searchFor", s.label())
                        : s.label())
                .withProperty("count", s -> s.count() == null ? "" : number(s.count())));
        input.setItems(DataProvider.fromFilteringCallbacks(
                q -> matches(q.getFilter().orElse("")).stream().skip(q.getOffset()).limit(q.getLimit()),
                q -> matches(q.getFilter().orElse("")).size()));
        input.addValueChangeListener(e -> {
            if (e.getValue() != null) {
                input.clear();
                choose(e.getValue());
            }
        });
        input.addCustomValueSetListener(e -> {
            input.clear();
            if (!e.getDetail().isBlank()) {
                change(state.withText(e.getDetail().strip()));
            }
        });
        clear.addThemeVariants(ButtonVariant.TERTIARY);
        clear.addClickListener(e -> change(SmartFilterState.EMPTY));
        Icon icon = new Icon(VaadinIcon.SEARCH);
        icon.addClassName("ir-smart-icon");
        field.add(icon, tokens, input, clear);
        chooser.addClassName("ir-smart-chooser");
        chooser.setPosition(PopoverPosition.BOTTOM_START);
        chooser.setOpenOnClick(false);
        chooser.setAutofocus(true);
        getContent().add(field, suggestions, chooser);
    }

    /** Settings of one offered column. */
    public SmartFilter filter(String column) {
        SmartFilter f = filters.get(column);
        if (f == null) {
            throw new IllegalArgumentException("No filter " + column + "; available: " + filters.keySet());
        }
        return f;
    }

    /** The most chips below the field; 0 for none. */
    public SmartFilters setMaxSuggestions(int value) {
        maxSuggestions = value;
        return this;
    }

    /** Applies the filters to a report or grid, on top of the filters set there. */
    public SmartFilters connect(InteractiveReport report) {
        report.setRestrictions(getRestrictions());
        return addChangeListener(report::setRestrictions);
    }

    /** Called with the new conditions after each change. Use it to filter something other than a report. */
    public SmartFilters addChangeListener(Consumer<List<Restriction>> listener) {
        listeners.add(listener);
        return this;
    }

    public List<Restriction> getRestrictions() {
        return engine.restrictions(state, null);
    }

    public SmartFilterState getState() {
        return state;
    }

    /** Replaces the chosen filters. Columns that are not offered are left out. */
    public void setState(SmartFilterState value) {
        Map<String, List<String>> known = new LinkedHashMap<>(value.selected());
        known.keySet().retainAll(filters.keySet());
        change(new SmartFilterState(value.texts(), known));
    }

    /** Counts again after the data changed. */
    public void refresh() {
        lastText = null;
        if (messages != null) {
            showState();
            showSuggestionsLater();
        }
    }

    @Override
    protected void onAttach(AttachEvent event) {
        super.onAttach(event);
        if (messages != null) {
            return;
        }
        messages = new ReportMessages(getLocale());
        formatter = new ValueFormatter(getLocale());
        input.setAriaLabel(messages.get("smart.label"));
        clear.setAriaLabel(messages.get("smart.clear"));
        clear.setTooltipText(messages.get("smart.clear"));
        refresh();
    }

    private void change(SmartFilterState next) {
        SmartFilterState before = state;
        state = next;
        try {
            List<Restriction> restrictions = getRestrictions();
            listeners.forEach(l -> l.accept(restrictions));
        } catch (ReportException e) {
            state = before;
            Notification.show(e.getMessage(), 6000, Notification.Position.MIDDLE);
        }
        refresh();
    }

    // ---- chosen filters ----

    private void showState() {
        tokens.removeAll();
        state.texts().forEach(t -> tokens.add(token(messages.get("smart.text", t), null,
                () -> change(state.withoutText(t)))));
        state.selected().forEach((column, keys) -> {
            List<String> names = keys.stream().map(k -> label(column, k)).toList();
            String text = names.size() > 2 ? messages.get("smart.several", names.getFirst(), names.size() - 1)
                    : String.join(", ", names);
            tokens.add(token(label(column) + ": " + text, target -> openChooser(column, target),
                    () -> change(state.withSelected(column, List.of()))));
        });
        clear.setVisible(!state.isEmpty());
        input.setPlaceholder(state.isEmpty() ? messages.get("smart.placeholder") : "");
    }

    private Component token(String text, Consumer<Component> edit, Runnable remove) {
        Div token = new Div();
        token.addClassName("ir-smart-token");
        if (edit == null) {
            token.add(new Span(text));
        } else {
            Button b = new Button(text, e -> edit.accept(token));
            b.addThemeVariants(ButtonVariant.TERTIARY);
            token.add(b);
        }
        Button x = new Button(new Icon(VaadinIcon.CLOSE_SMALL), e -> remove.run());
        x.addThemeVariants(ButtonVariant.TERTIARY);
        x.setAriaLabel(messages.get("chip.remove", text));
        token.add(x);
        return token;
    }

    /** All choices of a column as checkboxes, with counts that ignore the filter on the column itself. */
    private void openChooser(String column, Component target) {
        chooser.removeAll();
        List<FilterOption> options = new ArrayList<>(options(filter(column), null, CHOICES));
        List<String> chosen = state.selected(column);
        chosen.stream().filter(k -> options.stream().noneMatch(o -> o.key().equals(k)))
                .forEach(k -> options.addFirst(new FilterOption(column, k, label(column, k), 0)));
        CheckboxGroup<FilterOption> boxes = new CheckboxGroup<>(label(column));
        boxes.setItems(options);
        boxes.setRenderer(new com.vaadin.flow.data.renderer.ComponentRenderer<>(o -> {
            Span count = new Span(number(o.count()));
            count.addClassName("ir-smart-count");
            Div row = new Div(new Span(o.label()), count);
            row.addClassName("ir-smart-choice");
            return row;
        }));
        boxes.setValue(new java.util.LinkedHashSet<>(options.stream().filter(o -> chosen.contains(o.key())).toList()));
        Button apply = new Button(messages.get("apply"), e -> {
            chooser.close();
            change(state.withSelected(column, options.stream().filter(boxes.getValue()::contains)
                    .map(FilterOption::key).toList()));
        });
        apply.addThemeVariants(ButtonVariant.PRIMARY);
        chooser.setAriaLabel(label(column));
        chooser.add(boxes, apply);
        chooser.setTarget(target);
        chooser.open();
    }

    private void choose(Suggestion s) {
        switch (s.type()) {
            case TEXT -> change(state.withText(s.label()));
            case OPTION -> change(state.add(s.column(), s.key()));
            case COLUMN -> openChooser(s.column(), field);
        }
    }

    // ---- suggestions ----

    /** The results come first; the chips follow in a second step, because counting can take a moment. */
    private void showSuggestionsLater() {
        suggestions.addClassName("ir-busy");
        SmartFilterState counted = state;
        getElement().executeJs("return true").then(ok -> {
            if (counted.equals(state)) {
                showSuggestions();
            }
        });
    }

    void showSuggestions() {
        List<SmartFilter> open = filters.values().stream()
                .filter(f -> f.suggested() && state.selected(f.column().id()).isEmpty()).limit(maxSuggestions).toList();
        List<FilterOption> best;
        try {
            best = Parallel.run(engine.definition().source(), open.stream().map(f ->
                    (Supplier<Optional<FilterOption>>) () -> best(f)).toList()).stream().flatMap(Optional::stream)
                    .toList();
        } catch (ReportException e) {
            best = List.of();
        }
        suggestions.removeAll();
        suggestions.removeClassName("ir-busy");
        for (FilterOption o : best) {
            Span count = new Span(number(o.count()));
            count.addClassName("ir-smart-count");
            Span column = new Span(label(o.column()));
            column.addClassName("ir-smart-column");
            Div text = new Div(column, new Span(o.label()), count);
            text.addClassName("ir-smart-chip");
            Button b = new Button(text, e -> change(state.add(o.column(), o.key())));
            b.setAriaLabel(label(o.column()) + " " + o.label() + ", " + messages.get("rows.count", o.count()));
            suggestions.add(b);
        }
    }

    /** The most frequent choice; for dates the shortest period, because a longer one always has more rows. */
    private Optional<FilterOption> best(SmartFilter f) {
        List<FilterOption> all = options(f, null, 1);
        return f.kind() == SmartFilter.Kind.PERIODS ? all.stream().findFirst()
                : all.stream().max(Comparator.comparingLong(FilterOption::count));
    }

    /** What fits the typed text: the text itself, columns with that name and values that contain it. */
    private List<Suggestion> matches(String typed) {
        String text = typed.strip();
        if (text.equals(lastText)) {
            return lastMatches;
        }
        String wanted = text.toLowerCase(Locale.ROOT);
        List<Suggestion> result = new ArrayList<>();
        if (!text.isEmpty()) {
            result.add(new Suggestion(Type.TEXT, null, null, text, null));
        }
        filters.keySet().stream().filter(c -> label(c).toLowerCase(Locale.ROOT).contains(wanted))
                .forEach(c -> result.add(new Suggestion(Type.COLUMN, c, null, label(c), null)));
        if (!text.isEmpty()) {
            try {
                Parallel.run(engine.definition().source(), filters.values().stream().map(f ->
                        (Supplier<List<FilterOption>>) () -> options(f, text, MATCHES_PER_COLUMN)).toList())
                        .forEach(list -> list.stream()
                                .filter(o -> o.label().toLowerCase(Locale.ROOT).contains(wanted)
                                        && !state.selected(o.column()).contains(o.key()))
                                .forEach(o -> result.add(new Suggestion(Type.OPTION, o.column(), o.key(), o.label(),
                                        o.count()))));
            } catch (ReportException e) {
                // Typing goes on without suggestions; searching for the text still works.
                lastText = null;
                return result;
            }
        }
        lastText = text;
        lastMatches = result;
        return result;
    }

    private List<FilterOption> options(SmartFilter f, String containing, int limit) {
        String column = f.column().id();
        List<Choice> choices = switch (f.kind()) {
            case VALUES -> engine.values(state, column, containing, limit);
            case RANGES -> engine.ranges(state, column, f.ranges());
            case PERIODS -> engine.periods(state, column);
        };
        ValueFormatter own = new ValueFormatter(messages.locale());
        return choices.stream().map(c -> new FilterOption(column, c.key(), label(column, c.key(), own), c.count()))
                .toList();
    }

    // ---- texts ----

    private String number(long value) {
        return java.text.NumberFormat.getInstance(messages.locale()).format(value);
    }

    private String label(String column) {
        return engine.definition().column(column).label();
    }

    private String label(String column, String key) {
        return label(column, key, formatter);
    }

    private String label(String column, String key, ValueFormatter f) {
        ColumnType type = engine.definition().column(column).type();
        String format = engine.definition().column(column).format();
        if (key.startsWith("=")) {
            return type == ColumnType.BOOLEAN ? messages.get("value." + key.substring(1))
                    : f.format(type.normalize(key.substring(1)), format);
        }
        int dots = key.indexOf("..");
        if (dots < 0) {
            return messages.get("value.empty");
        }
        String from = key.substring(0, dots);
        String to = key.substring(dots + 2);
        if (type.isTemporal()) {
            return from.equals("0") ? messages.get("smart.next", Integer.parseInt(to) + 1)
                    : messages.get("smart.last", 1 - Integer.parseInt(from));
        }
        return from.isEmpty() ? "< " + f.format(new BigDecimal(to), format)
                : to.isEmpty() ? "≥ " + f.format(new BigDecimal(from), format)
                        : Stream.of(from, to).map(v -> f.format(new BigDecimal(v), format))
                                .collect(java.util.stream.Collectors.joining(" – "));
    }
}
