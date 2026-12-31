package org.vaadin.addons.interactivereport.mail;

/** Sends report emails, for example with JavaMail. Throw an exception when sending fails. */
@FunctionalInterface
public interface ReportMailer {
    void send(ReportMail mail);
}
