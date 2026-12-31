package dev.nolanbetter.servermanagement.menu;

import java.util.List;

/** A list that shows a few rows at a time and scrolls with the mouse wheel. */
final class ScrollList {
    interface Row<T> {
        void draw(T item, float y);
    }

    private int first;

    <T> void draw(Ui ui, float x, float y, float width, float rowHeight, int visible, List<T> items, Row<T> row) {
        int last = Math.max(0, items.size() - visible);
        first = Math.clamp(first, 0, last);
        for (int i = 0; i < Math.min(visible, items.size()); i++) row.draw(items.get(first + i), y + i * rowHeight);
        ui.scrollable(x, y, width, rowHeight * visible, rows -> first = Math.clamp(first + rows, 0, last));
        ui.scrollbar(x + width - 3, y, rowHeight * visible, first, visible, items.size());
    }
}
