package org.vaadin.addons.interactivereport.export;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.Highlight;

/** An .xlsx workbook with real numbers and dates. Rows are streamed, so memory use stays low. */
final class ExcelLayout implements ExportLayout {
    private static final int MAX_WIDTH = 60;

    private final OutputStream out;
    private final SXSSFWorkbook workbook = new SXSSFWorkbook(200);
    private final Map<List<Object>, CellStyle> styles = new HashMap<>();
    private SXSSFSheet sheet;
    private List<Heading> headings;
    private int[] widths;
    private int next;

    ExcelLayout(OutputStream out) {
        this.out = out;
    }

    @Override
    public void begin(String title, List<Heading> columns) {
        headings = columns;
        widths = new int[columns.size()];
        sheet = workbook.createSheet(WorkbookUtil.createSafeSheetName(title));
        if (columns.stream().anyMatch(h -> h.group() != null)) {
            Row row = sheet.createRow(next++);
            for (int i = 0; i < columns.size();) {
                String g = columns.get(i).group();
                int end = i;
                while (g != null && end + 1 < columns.size() && g.equals(columns.get(end + 1).group())) {
                    end++;
                }
                if (g != null) {
                    var cell = row.createCell(i);
                    cell.setCellValue(g);
                    cell.setCellStyle(style("General", true, null, HorizontalAlignment.CENTER));
                    if (end > i) {
                        sheet.addMergedRegion(new CellRangeAddress(row.getRowNum(), row.getRowNum(), i, end));
                    }
                }
                i = end + 1;
            }
        }
        Row row = sheet.createRow(next++);
        for (int i = 0; i < columns.size(); i++) {
            var cell = row.createCell(i);
            cell.setCellValue(columns.get(i).label());
            cell.setCellStyle(style("General", true, null, columns.get(i).type() == ColumnType.NUMBER
                    ? HorizontalAlignment.RIGHT : HorizontalAlignment.LEFT));
            widths[i] = columns.get(i).label().length();
        }
        sheet.createFreezePane(0, next);
    }

    @Override
    public void breakHeading(String text) {
        var cell = sheet.createRow(next++).createCell(0);
        cell.setCellValue(text);
        cell.setCellStyle(style("General", true, null, HorizontalAlignment.LEFT));
    }

    @Override
    public void row(RowKind kind, List<Cell> cells) {
        Row row = sheet.createRow(next++);
        for (int i = 0; i < cells.size(); i++) {
            Cell c = cells.get(i);
            widths[i] = Math.max(widths[i], Math.min(c.text().length(), MAX_WIDTH));
            if (c.value() == null && c.highlight() == null) {
                continue;
            }
            var cell = row.createCell(i);
            String format = "General";
            switch (c.value()) {
                case BigDecimal n -> {
                    cell.setCellValue(n.doubleValue());
                    // DecimalFormat patterns are mostly valid in Excel; quotes around symbols are kept.
                    String f = headings.get(i).format();
                    format = f == null || f.isBlank() ? n.scale() > 0 ? "#,##0.00" : "#,##0" : f.replace("¤", "$");
                }
                case LocalDate d -> {
                    cell.setCellValue(d);
                    format = "yyyy-mm-dd";
                }
                case LocalDateTime t -> {
                    cell.setCellValue(t);
                    format = "yyyy-mm-dd hh:mm";
                }
                case Boolean b -> cell.setCellValue(b);
                case null -> cell.setBlank();
                // Stored as text, so a leading = is not a formula.
                default -> cell.setCellValue(clip(c.text()));
            }
            cell.setCellStyle(style(format, kind == RowKind.TOTAL, c.highlight(), HorizontalAlignment.GENERAL));
        }
    }

    private static String clip(String s) {
        return s.length() > 32_000 ? s.substring(0, 32_000) : s;
    }

    private CellStyle style(String format, boolean bold, Highlight h, HorizontalAlignment align) {
        String background = h == null ? null : h.background();
        String color = h == null ? null : h.color();
        return styles.computeIfAbsent(Arrays.asList(format, bold, background, color, align), k -> {
            XSSFCellStyle s = (XSSFCellStyle) workbook.createCellStyle();
            s.setDataFormat(workbook.createDataFormat().getFormat(format));
            s.setAlignment(align);
            if (background != null) {
                s.setFillForegroundColor(color(background));
                s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            if (bold || color != null) {
                XSSFFont font = (XSSFFont) workbook.createFont();
                font.setBold(bold);
                if (color != null) {
                    font.setColor(color(color));
                }
                s.setFont(font);
            }
            return s;
        });
    }

    private static XSSFColor color(String hex) {
        return new XSSFColor(java.util.HexFormat.of().parseHex(hex.substring(1)), null);
    }

    @Override
    public void note(String text) {
        breakHeading(text);
    }

    @Override
    public void end() throws IOException {
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, (widths[i] + 3) * 256);
        }
        try (workbook) {
            workbook.write(out);
        }
    }
}
