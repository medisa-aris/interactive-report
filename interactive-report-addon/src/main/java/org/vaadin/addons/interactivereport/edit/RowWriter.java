package org.vaadin.addons.interactivereport.edit;

import java.util.List;

/**
 * Stores what users changed in an interactive grid.
 *
 * @see SqlRowWriter
 * @see ItemsRowWriter
 */
@FunctionalInterface
public interface RowWriter {

    /**
     * Saves all changes, or none of them.
     *
     * @throws RowWriteException when a row cannot be saved; the grid then shows the message at that row
     */
    void save(List<RowChange> changes);

    /** Whether a column is stored at all. The grid does not let users edit the others. */
    default boolean writes(String column) {
        return true;
    }
}
