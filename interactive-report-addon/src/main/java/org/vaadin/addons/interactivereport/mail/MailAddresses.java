package org.vaadin.addons.interactivereport.mail;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.vaadin.addons.interactivereport.engine.ReportException;

/** Reads the address fields of the dialogs. */
public final class MailAddresses {
    private static final Pattern ADDRESS = Pattern.compile("[^\\s@<>,;\"]+@[^\\s@<>,;\"]+\\.[^\\s@<>,;\"]+");

    private MailAddresses() {
    }

    /** Splits on commas, semicolons and spaces, and rejects anything that is not a plain address. */
    public static List<String> parse(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<String> list = Arrays.stream(text.strip().split("[,;\\s]+")).filter(s -> !s.isEmpty()).toList();
        for (String a : list) {
            if (!ADDRESS.matcher(a).matches()) {
                throw new ReportException("'" + a + "' is not an email address");
            }
        }
        return list;
    }
}
