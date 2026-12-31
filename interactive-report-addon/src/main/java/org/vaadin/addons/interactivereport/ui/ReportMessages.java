package org.vaadin.addons.interactivereport.ui;

import java.io.Serializable;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.Condition;
import org.vaadin.addons.interactivereport.model.Operator;

/** Texts of the user interface. English and Indonesian are included; other languages fall back to English. */
public final class ReportMessages implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final String BUNDLE = "org.vaadin.addons.interactivereport.messages";

    private final Locale locale;

    public ReportMessages(Locale locale) {
        this.locale = locale;
    }

    public Locale locale() {
        return locale;
    }

    /** The text for a key, with {0}, {1} … replaced by the arguments. */
    public String get(String key, Object... args) {
        String text;
        try {
            text = ResourceBundle.getBundle(BUNDLE, locale,
                    ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES))
                    .getString(key);
        } catch (MissingResourceException e) {
            return key;
        }
        for (int i = 0; i < args.length; i++) {
            Object a = args[i] instanceof Number n ? java.text.NumberFormat.getInstance(locale).format(n) : args[i];
            text = text.replace("{" + i + "}", String.valueOf(a));
        }
        return text;
    }

    public String function(AggregateFunction f) {
        return get("function." + f);
    }

    public String operator(Operator o) {
        return get("operator." + o);
    }

    /** "Sum of Cost" */
    public String measure(AggregateFunction f, String column) {
        return f == null ? column : column == null ? function(f) : get("measure", function(f), column);
    }

    /** "Status = 'Open'" */
    public String condition(Condition c, String columnLabel) {
        String values = c.operator().isRelativeTime()
                ? c.values().get(0) + " " + get("unit." + c.values().get(1))
                : c.operator() == Operator.BETWEEN ? c.values().get(0) + " " + get("and") + " " + c.values().get(1)
                        : String.join(", ", c.values().stream().map(v -> "'" + v + "'").toList());
        return (columnLabel + " " + operator(c.operator()) + " " + values).strip();
    }
}
