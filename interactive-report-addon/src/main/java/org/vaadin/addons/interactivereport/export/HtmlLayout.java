package org.vaadin.addons.interactivereport.export;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.Highlight;

/** A self-contained page that also prints well. */
final class HtmlLayout implements ExportLayout {
    private final Writer out;
    private final Locale locale;
    private List<Heading> headings;

    HtmlLayout(OutputStream out, Locale locale) {
        this.out = new java.io.BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
        this.locale = locale;
    }

    @Override
    public void begin(String title, List<Heading> columns) throws IOException {
        headings = columns;
        out.write("""
                <!DOCTYPE html>
                <html lang="%s"><head><meta charset="utf-8"><title>%s</title><style>
                body{font:14px system-ui,sans-serif;margin:24px;color:#1a1a1a}
                table{border-collapse:collapse;width:100%%}
                th,td{padding:6px 10px;border-bottom:1px solid #ddd;text-align:left;vertical-align:top}
                th{border-bottom:2px solid #999}.n{text-align:right;font-variant-numeric:tabular-nums}
                .b td{font-weight:600;padding-top:18px}.t td{font-weight:600;background:#f3f3f3}
                thead{display:table-header-group}tr{break-inside:avoid}@media print{body{margin:0}}
                </style></head><body><h1>%s</h1><table><thead>
                """.formatted(escape(locale.toLanguageTag()), escape(title), escape(title)));
        if (columns.stream().anyMatch(h -> h.group() != null)) {
            out.write("<tr>");
            for (int i = 0; i < columns.size();) {
                String g = columns.get(i).group();
                int span = 1;
                while (g != null && i + span < columns.size() && g.equals(columns.get(i + span).group())) {
                    span++;
                }
                out.write("<th colspan=\"" + span + "\">" + escape(g == null ? "" : g) + "</th>");
                i += span;
            }
            out.write("</tr>\n");
        }
        out.write("<tr>");
        for (Heading h : columns) {
            out.write("<th" + align(h) + ">" + escape(h.label()) + "</th>");
        }
        out.write("</tr></thead><tbody>\n");
    }

    private static String align(Heading h) {
        return h.type() == ColumnType.NUMBER ? " class=\"n\"" : "";
    }

    @Override
    public void breakHeading(String text) throws IOException {
        full("b", text);
    }

    private void full(String style, String text) throws IOException {
        out.write("<tr class=\"" + style + "\"><td colspan=\"" + headings.size() + "\">" + escape(text)
                + "</td></tr>\n");
    }

    @Override
    public void row(RowKind kind, List<Cell> cells) throws IOException {
        out.write(kind == RowKind.TOTAL ? "<tr class=\"t\">" : "<tr>");
        for (int i = 0; i < cells.size(); i++) {
            Cell c = cells.get(i);
            Highlight h = c.highlight();
            // Highlight only accepts #rrggbb colours.
            out.write("<td" + align(headings.get(i)) + (h == null ? "" : " style=\""
                    + (h.background() == null ? "" : "background:" + h.background() + ";")
                    + (h.color() == null ? "" : "color:" + h.color()) + "\"") + ">" + escape(c.text()) + "</td>");
        }
        out.write("</tr>\n");
    }

    @Override
    public void note(String text) throws IOException {
        full("b", text);
    }

    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    @Override
    public void end() throws IOException {
        out.write("</tbody></table></body></html>\n");
        out.flush();
    }
}
