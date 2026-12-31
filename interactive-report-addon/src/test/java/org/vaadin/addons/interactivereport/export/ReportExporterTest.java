package org.vaadin.addons.interactivereport.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.engine.ReportEngine;
import org.vaadin.addons.interactivereport.engine.TaskData;
import org.vaadin.addons.interactivereport.engine.memory.ItemsReportSource;
import org.vaadin.addons.interactivereport.model.Aggregate;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.Condition;
import org.vaadin.addons.interactivereport.model.ControlBreak;
import org.vaadin.addons.interactivereport.model.GroupBy;
import org.vaadin.addons.interactivereport.model.Highlight;
import org.vaadin.addons.interactivereport.model.Measure;
import org.vaadin.addons.interactivereport.model.Operator;
import org.vaadin.addons.interactivereport.model.Pivot;
import org.vaadin.addons.interactivereport.model.ReportState;

class ReportExporterTest {
    record Item(String name, BigDecimal amount) {
    }

    private final ReportEngine engine = new ReportEngine(TaskData.items());
    private final ReportExporter exporter = new ReportExporter(engine, Locale.ENGLISH);
    private final BigDecimal sum = TaskData.TASKS.stream().map(TaskData.Task::budget)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

    private ReportState full() {
        return engine.definition().initialState().withBreaks(List.of(new ControlBreak("project", true)))
                .withAggregates(List.of(new Aggregate(AggregateFunction.SUM, "budget")))
                .putHighlight(new Highlight(null, 10, "Open", true, "#fff5ce", "#000000",
                        Condition.of("status", Operator.EQ, "Open"), true));
    }

    private static ReportExporter of(Item... items) {
        return new ReportExporter(new ReportEngine(new ReportDefinition("x", "A/B: <Report>",
                ItemsReportSource.of(Item.class, () -> List.of(items)))), Locale.ENGLISH);
    }

    private static ReportState plain() {
        return ReportState.of(List.of("name", "amount"));
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    @Test
    void excelHoldsNumbersAndTheRightTotal() throws Exception {
        try (var book = WorkbookFactory.create(new ByteArrayInputStream(exporter.toBytes(full(), ExportFormat.EXCEL)))) {
            Sheet sheet = book.getSheetAt(0);
            double data = 0;
            int rows = 0;
            int budget = -1;
            double last = 0;
            for (Row row : sheet) {
                if (budget < 0) {
                    for (var c : row) {
                        if (c.getCellType() == CellType.STRING && c.getStringCellValue().equals("Budget")) {
                            budget = c.getColumnIndex();
                        }
                    }
                    continue;
                }
                boolean dataRow = row.getCell(0) != null && row.getCell(0).getCellType() == CellType.NUMERIC;
                var c = row.getCell(budget);
                if (c != null && c.getCellType() == CellType.NUMERIC) {
                    last = c.getNumericCellValue();
                    if (dataRow) {
                        data += last;
                        rows++;
                    }
                }
            }
            assertEquals(200, rows);
            assertEquals(sum.doubleValue(), data, 0.001);
            assertEquals(sum.doubleValue(), last, 0.001);
        }
    }

    @Test
    void pdfShowsTheTotal() throws Exception {
        PdfReader reader = new PdfReader(exporter.toBytes(full(), ExportFormat.PDF));
        String last = new PdfTextExtractor(reader).getTextFromPage(reader.getNumberOfPages());
        String expected = java.text.NumberFormat.getInstance(Locale.ENGLISH).format(sum);
        assertTrue(last.replace(" ", "").contains(expected), last);
    }

    @ParameterizedTest
    @EnumSource(ExportFormat.class)
    void everyViewCanBeExported(ExportFormat format) {
        Measure m = new Measure(AggregateFunction.SUM, "budget", "Budget", null, true);
        ReportState groups = full().withGroupBy(new GroupBy(List.of("project"), List.of(m), List.of()));
        ReportState pivot = full().withPivot(new Pivot(List.of("status"), List.of("project"), List.of(m), List.of()));
        assertTrue(exporter.toBytes(groups, format).length > 100);
        assertTrue(exporter.toBytes(pivot, format).length > 100);
        assertTrue(of().toBytes(plain(), format).length > 0);
    }

    @Test
    void htmlIsEscapedAndCsvCannotRunFormulas() {
        ReportExporter e = of(new Item("<script>alert(1)</script>", BigDecimal.valueOf(-5)),
                new Item("=1+1", null), new Item("a \"b\", c", BigDecimal.ONE));
        String html = text(e.toBytes(plain(), ExportFormat.HTML));
        assertFalse(html.contains("<script>alert"));
        assertTrue(html.contains("&lt;script&gt;"));
        assertEquals("\uFEFFName,Amount\r\n<script>alert(1)</script>,-5\r\n'=1+1,\r\n\"a \"\"b\"\", c\",1\r\n",
                text(e.toBytes(plain(), ExportFormat.CSV)));
        assertEquals("AB_Report.csv", e.fileName(ExportFormat.CSV));
    }

    @Test
    void longResultsAreCutAndSaySo() {
        engine.definition().maxExportRows(20);
        String csv = text(exporter.toBytes(engine.definition().initialState(), ExportFormat.CSV));
        assertEquals(22, csv.lines().count());
        assertTrue(csv.contains("Only the first 20 of 200 rows are included."));
    }
}
