package org.vaadin.addons.interactivereport.engine;

import java.util.List;

/** Points to plot. */
public record ChartData(List<Point> points, boolean truncated) {

    /** @param key the label before formatting */
    public record Point(Object key, String label, double value) {
    }
}
