package dev.nolanbetter.servermanagement.menu;

/** Letter widths of Minecraft's own font, so text can be lined up and shortened. */
final class FontWidth {
    /** Space to ~, each including the one pixel gap after the letter. */
    private static final String ASCII = "42466662444626266666666666225656766666666466666666666666666464663666665662653666666646666664247";

    private FontWidth() {}

    static int of(String text) {
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            char letter = text.charAt(i);
            width += letter >= ' ' && letter <= '~' ? ASCII.charAt(letter - ' ') - '0' : 6;
        }
        return width;
    }

    /** Cuts the text and adds "..." when it is wider than the space. */
    static String fit(String text, float space) {
        if (of(text) <= space) return text;
        int end = text.length();
        while (end > 0 && of(text.substring(0, end)) + of("...") > space) end--;
        return text.substring(0, end).stripTrailing() + "...";
    }
}
