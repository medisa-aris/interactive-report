package org.vaadin.addons.interactivereport.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.Operator;

class ReportMessagesTest {
    private static final Pattern KEY = Pattern.compile("(?:\\bt|messages(?:\\(\\))?\\.get)\\(\"([A-Za-z.]*[A-Za-z])\"");
    private static final Pattern FAMILY = Pattern
            .compile("\"((?:menu|dialog|sort|chart|save|value|highlight|column|chip)\\.[A-Za-z]+)\"");

    private static Properties load(String name) throws IOException {
        Properties p = new Properties();
        try (var in = new InputStreamReader(ReportMessages.class.getResourceAsStream(
                "/org/vaadin/addons/interactivereport/" + name), StandardCharsets.UTF_8)) {
            p.load(in);
        }
        return p;
    }

    @Test
    void bothLanguagesHaveTheSameKeys() throws IOException {
        assertEquals(new TreeSet<>(load("messages.properties").keySet()),
                new TreeSet<>(load("messages_id.properties").keySet()));
    }

    @Test
    void everyKeyUsedInTheCodeExists() throws IOException {
        Set<Object> known = load("messages.properties").keySet();
        Set<String> missing = new TreeSet<>();
        try (var files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String code = Files.readString(p);
                for (Pattern pattern : List.of(KEY, FAMILY)) {
                    pattern.matcher(code).results().map(m -> m.group(1)).filter(k -> !known.contains(k))
                            .forEach(missing::add);
                }
            }
        }
        assertEquals(Set.of(), missing);
        for (Operator o : Operator.values()) {
            assertTrue(known.contains("operator." + o));
        }
        for (AggregateFunction f : AggregateFunction.values()) {
            assertTrue(known.contains("function." + f));
        }
    }

    @Test
    void usesTheLanguageOfTheUser() {
        assertEquals("1 - 15 dari 1.500", new ReportMessages(Locale.of("id")).get("page.rangeOf", 1, 15, 1500));
        assertEquals("1 - 15 of 1,500", new ReportMessages(Locale.GERMANY).get("page.rangeOf", 1, 15, 1500)
                .replace('.', ','));
    }
}
