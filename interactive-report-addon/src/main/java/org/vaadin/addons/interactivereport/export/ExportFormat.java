package org.vaadin.addons.interactivereport.export;

/** File formats for downloads and emails. */
public enum ExportFormat {
    CSV("csv", "text/csv;charset=UTF-8", "CSV"),
    HTML("html", "text/html;charset=UTF-8", "HTML"),
    EXCEL("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "Excel"),
    PDF("pdf", "application/pdf", "PDF");

    private final String extension;
    private final String contentType;
    private final String label;

    ExportFormat(String extension, String contentType, String label) {
        this.extension = extension;
        this.contentType = contentType;
        this.label = label;
    }

    public String extension() {
        return extension;
    }

    public String contentType() {
        return contentType;
    }

    public String label() {
        return label;
    }
}
