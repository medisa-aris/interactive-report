package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.customfield.CustomField;
import com.vaadin.flow.component.details.Details;
import com.vaadin.flow.component.html.Code;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.data.value.ValueChangeMode;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.vaadin.addons.interactivereport.engine.ColumnInfo;
import org.vaadin.addons.interactivereport.engine.expr.Fn;

/** Edits an expression, with lists of columns and functions and a keypad that insert at the cursor. */
class ExpressionField extends CustomField<String> {
    private final TextArea text = new TextArea();

    ExpressionField(ReportContext ctx, String label, List<ColumnInfo> columns, boolean keypad, List<String> examples) {
        text.setLabel(label);
        text.setValueChangeMode(ValueChangeMode.EAGER);
        text.setWidthFull();
        text.setMinRows(3);
        text.getElement().setAttribute("spellcheck", "false");
        text.addClassName("ir-expression");
        Div columnList = items(columns.stream().map(c -> item(c.alias() + ". " + c.label(), c.alias())).toList());
        Div functionList = items(Stream.concat(
                Stream.of("=", "!=", "<", "<=", ">", ">=", "AND", "OR", "NOT", "LIKE", "IN", "BETWEEN", "IS NULL",
                        "CASE WHEN", "THEN", "ELSE", "END", "SYSDATE").map(s -> item(s, " " + s + " ")),
                Arrays.stream(Fn.values()).map(f -> {
                    Button b = item(f.name(), f.name() + "(");
                    b.setTooltipText(f.signature());
                    return b;
                })).toList());
        Div tools = Ui.div("ir-expression-tools", panel(ctx.t("columns"), columnList));
        if (keypad) {
            Div keys = Ui.div("ir-keypad");
            for (String k : "( ) ' || 7 8 9 - 4 5 6 + 1 2 3 * 0 . , /".split(" ")) {
                keys.add(item(k, k));
            }
            tools.add(panel(ctx.t("keypad"), keys));
        }
        tools.add(panel(ctx.t("functions"), functionList));
        Div sample = new Div();
        examples.forEach(e -> sample.add(new Div(new Code(e))));
        add(text, new Details(ctx.t("examples"), sample), tools);
    }

    private static Div panel(String title, Div content) {
        return Ui.div("ir-panel", new Span(title), content);
    }

    private static Div items(List<Button> buttons) {
        Div d = Ui.div("ir-items");
        buttons.forEach(d::add);
        return d;
    }

    private Button item(String label, String insert) {
        Button b = new Button(label, e -> insert(insert));
        b.addThemeVariants(com.vaadin.flow.component.button.ButtonVariant.TERTIARY);
        return b;
    }

    private void insert(String s) {
        text.getElement().executeJs("""
                const i = this.inputElement;
                i.setRangeText($0, i.selectionStart, i.selectionEnd, 'end');
                i.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
                i.focus();""", s);
    }

    String read() {
        return text.getValue();
    }

    @Override
    protected String generateModelValue() {
        return text.getValue();
    }

    @Override
    protected void setPresentationValue(String value) {
        text.setValue(value == null ? "" : value);
    }
}
