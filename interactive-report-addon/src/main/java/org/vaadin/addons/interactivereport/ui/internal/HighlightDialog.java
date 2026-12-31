package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Input;
import com.vaadin.flow.component.html.NativeLabel;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import java.util.List;
import org.vaadin.addons.interactivereport.model.Condition;
import org.vaadin.addons.interactivereport.model.Highlight;

/** Actions &gt; Format &gt; Highlight. */
public class HighlightDialog extends ReportDialog {
    private final Highlight edited;
    private final IntegerField sequence;
    private final TextField name;
    private final Select<Boolean> wholeRow;
    private final Checkbox enabled;
    private final Input background = color("#fff5ce");
    private final Input text = color("#000000");
    private final Div preview = Ui.div("ir-preview", new Span("Aa"));
    private final Span contrast = new Span();
    private final ConditionField condition;

    /** @param edited the highlight to change, or null for a new one */
    public HighlightDialog(ReportContext ctx, Highlight edited) {
        super(ctx, "dialog.highlight");
        this.edited = edited;
        sequence = new IntegerField(ctx.t("sequence"));
        name = new TextField(ctx.t("name"));
        wholeRow = Ui.select(ctx.t("highlight.type"), List.of(true, false),
                r -> ctx.t(r ? "highlight.row" : "highlight.cell"));
        enabled = new Checkbox(ctx.t("enabled"));
        condition = new ConditionField(ctx);
        sequence.setValue(ctx.state().highlights().stream().mapToInt(Highlight::sequence).max().orElse(0) + 10);
        wholeRow.setValue(true);
        enabled.setValue(true);
        if (edited != null) {
            sequence.setValue(edited.sequence());
            name.setValue(edited.name());
            wholeRow.setValue(edited.wholeRow());
            enabled.setValue(edited.enabled());
            background.setValue(edited.background());
            text.setValue(edited.color());
            condition.setValue(edited.condition());
            deleteButton(() -> ctx.change(s -> s.removeHighlight(edited.id())));
        }
        background.addValueChangeListener(e -> updatePreview());
        text.addValueChangeListener(e -> updatePreview());
        updatePreview();
        content(Ui.div("ir-form", Ui.div("ir-highlight-head", sequence, name, wholeRow, enabled),
                Ui.div("ir-highlight-colors", labelled(ctx.t("highlight.background"), background),
                        labelled(ctx.t("highlight.text"), text), preview, contrast),
                condition));
        setWidth("720px");
    }

    private static Input color(String value) {
        Input i = new Input();
        i.setType("color");
        i.setValue(value);
        return i;
    }

    private static Div labelled(String label, Input input) {
        NativeLabel l = new NativeLabel(label);
        l.add(input);
        return Ui.div("ir-color", l);
    }

    private void updatePreview() {
        String b = background.getValue();
        String t = text.getValue();
        if (!b.matches("#[0-9a-fA-F]{6}") || !t.matches("#[0-9a-fA-F]{6}")) {
            return;
        }
        preview.getStyle().setBackgroundColor(b).setColor(t);
        double ratio = contrast(b, t);
        contrast.setText("%s %.1f %s".formatted(ctx.t("contrast"), ratio, ratio >= 7 ? "AAA ✓" : ratio >= 4.5 ? "AA ✓"
                : ctx.t("contrast.low")));
    }

    /** WCAG contrast ratio of two #rrggbb colours. */
    static double contrast(String a, String b) {
        double x = luminance(a);
        double y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double luminance(String hex) {
        double[] weights = {0.2126, 0.7152, 0.0722};
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double c = Integer.parseInt(hex.substring(1 + 2 * i, 3 + 2 * i), 16) / 255.0;
            sum += weights[i] * (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
        }
        return sum;
    }

    @Override
    protected void apply() {
        Condition c = condition.read();
        String title = Ui.blankToNull(name.getValue());
        int order = sequence.getValue() == null ? 10 : sequence.getValue();
        ctx.change(s -> s.putHighlight(new Highlight(edited == null ? null : edited.id(), order,
                title != null ? title : ctx.messages().condition(c, ctx.label(c.column())), wholeRow.getValue(),
                background.getValue(), text.getValue(), c, enabled.getValue())));
    }
}
