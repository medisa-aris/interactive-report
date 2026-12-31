package org.vaadin.addons.interactivereport.export;

import java.awt.Color;
import java.io.OutputStream;
import java.util.List;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfWriter;
import org.vaadin.addons.interactivereport.model.ColumnType;

/** A landscape PDF with repeated headings and page numbers. */
final class PdfLayout implements ExportLayout {
    private static final Color RULE = new Color(0xDD, 0xDD, 0xDD);
    private static final int FLUSH_EVERY = 200;

    private final OutputStream out;
    private final Document document = new Document(PageSize.A4.rotate(), 28, 28, 28, 36);
    private List<Heading> headings;
    private PdfPTable table;
    private float size;
    private int pending;

    PdfLayout(OutputStream out) {
        this.out = out;
    }

    private Font font(int style, Color color) {
        return FontFactory.getFont(FontFactory.HELVETICA, BaseFont.CP1252, size, style, color);
    }

    @Override
    public void begin(String title, List<Heading> columns) {
        headings = columns;
        size = columns.size() > 12 ? 6 : columns.size() > 8 ? 7.5f : 8.5f;
        PdfWriter writer = PdfWriter.getInstance(document, out);
        writer.setCloseStream(false);
        writer.setPageEvent(new PdfPageEventHelper() {
            @Override
            public void onEndPage(PdfWriter w, Document d) {
                ColumnText.showTextAligned(w.getDirectContent(), Element.ALIGN_RIGHT,
                        new Phrase(String.valueOf(w.getPageNumber()), font(Font.NORMAL, Color.GRAY)),
                        d.right(), d.bottom() - 16, 0);
            }
        });
        document.addTitle(title);
        document.open();
        document.add(new Paragraph(title, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14)));
        table = new PdfPTable(columns.size());
        table.setWidthPercentage(100);
        table.setSpacingBefore(10);
        table.setComplete(false);
        boolean groups = columns.stream().anyMatch(h -> h.group() != null);
        if (groups) {
            for (int i = 0; i < columns.size();) {
                String g = columns.get(i).group();
                int span = 1;
                while (g != null && i + span < columns.size() && g.equals(columns.get(i + span).group())) {
                    span++;
                }
                PdfPCell c = cell(g == null ? "" : g, font(Font.BOLD, Color.BLACK), Element.ALIGN_CENTER, null);
                c.setColspan(span);
                table.addCell(c);
                i += span;
            }
        }
        for (Heading h : columns) {
            table.addCell(cell(h.label(), font(Font.BOLD, Color.BLACK), align(h), new Color(0xF0, 0xF0, 0xF0)));
        }
        table.setHeaderRows(groups ? 2 : 1);
    }

    private static int align(Heading h) {
        return h.type() == ColumnType.NUMBER ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT;
    }

    private static PdfPCell cell(String text, Font font, int align, Color background) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(RULE);
        c.setPadding(3.5f);
        c.setHorizontalAlignment(align);
        if (background != null) {
            c.setBackgroundColor(background);
        }
        return c;
    }

    private void full(String text) {
        PdfPCell c = cell(text, font(Font.BOLD, Color.BLACK), Element.ALIGN_LEFT, null);
        c.setColspan(headings.size());
        c.setPaddingTop(9);
        table.addCell(c);
    }

    @Override
    public void breakHeading(String text) {
        full(text);
    }

    @Override
    public void row(RowKind kind, List<Cell> cells) {
        for (int i = 0; i < cells.size(); i++) {
            Cell c = cells.get(i);
            Color background = kind == RowKind.TOTAL ? new Color(0xF6, 0xF6, 0xF6)
                    : c.highlight() == null || c.highlight().background() == null ? null
                            : Color.decode(c.highlight().background());
            Color color = c.highlight() == null || c.highlight().color() == null ? Color.BLACK
                    : Color.decode(c.highlight().color());
            table.addCell(cell(c.text(), font(kind == RowKind.TOTAL ? Font.BOLD : Font.NORMAL, color),
                    align(headings.get(i)), background));
        }
        if (++pending == FLUSH_EVERY) {
            document.add(table);
            pending = 0;
        }
    }

    @Override
    public void note(String text) {
        full(text);
    }

    @Override
    public void end() {
        table.setComplete(true);
        document.add(table);
        document.close();
    }
}
