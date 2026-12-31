package dev.nolanbetter.servermanagement.menu;

/** One screen of the menu. Drawn again whenever something on it changes. */
interface Page {
    void draw(Ui ui, MenuSession session);
}
