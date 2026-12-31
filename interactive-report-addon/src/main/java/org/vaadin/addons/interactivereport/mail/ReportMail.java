package org.vaadin.addons.interactivereport.mail;

import java.util.List;

/** A report sent as an attachment. */
public record ReportMail(List<String> to, List<String> cc, List<String> bcc, String subject, String body,
        String fileName, String contentType, byte[] content) {
}
