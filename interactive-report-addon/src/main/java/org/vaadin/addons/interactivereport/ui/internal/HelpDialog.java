package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;

/** Actions &gt; Help. */
public class HelpDialog extends ReportDialog {
    public HelpDialog(ReportContext ctx) {
        super(ctx, "dialog.help");
        Div text = Ui.div("ir-help");
        for (String topic : new String[] {"search", "columns", "filter", "data", "format", "views", "report",
            "download"}) {
            text.add(new H3(ctx.t("help." + topic)), new Paragraph(ctx.t("help." + topic + ".text")));
        }
        content(text);
        setWidth("560px");
        applyButton.setVisible(false);
        cancelButton.setText(ctx.t("close"));
    }

    @Override
    protected void apply() {
        // nothing to apply
    }
}
