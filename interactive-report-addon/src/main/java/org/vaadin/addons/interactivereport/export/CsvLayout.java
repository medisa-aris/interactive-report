package org.vaadin.addons.interactivereport.export;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Comma separated values: numbers unformatted, everything else as displayed. */
final class CsvLayout implements ExportLayout {
    private final Writer out;

    CsvLayout(OutputStream out) {
        this.out = new java.io.BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
    }

    @Override
    public void begin(String title, List<Heading> headings) throws IOException {
        out.write('\uFEFF'); // lets Excel recognise UTF-8
        line(headings.stream().map(h -> text(h.group() == null ? h.label() : h.group() + " - " + h.label())).toList());
    }

    @Override
    public void breakHeading(String text) throws IOException {
        line(List.of(text(text)));
    }

    @Override
    public void row(RowKind kind, List<Cell> cells) throws IOException {
        List<String> values = new ArrayList<>();
        for (Cell c : cells) {
            values.add(kind == RowKind.DATA && c.value() instanceof BigDecimal n ? n.toPlainString() : text(c.text()));
        }
        line(values);
    }

    @Override
    public void note(String text) throws IOException {
        line(List.of(text(text)));
    }

    private void line(List<String> values) throws IOException {
        out.write(String.join(",", values));
        out.write("\r\n");
    }

    /** Quotes when needed. Text that a spreadsheet would run as a formula gets a leading apostrophe. */
    static String text(String value) {
        String s = value;
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        return s.matches("(?s).*[\",\\r\\n;].*") ? '"' + s.replace("\"", "\"\"") + '"' : s;
    }

    @Override
    public void end() throws IOException {
        out.flush();
    }
}
