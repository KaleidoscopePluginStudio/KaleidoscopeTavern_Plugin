package ict.minesunshineone.tavern.block.entity;

import java.util.ArrayList;
import java.util.Arrays;

/** Only the visible copy is wrapped; the editor, item and saved board keep the original text. */
public record BoardTextLayout(int width, int maximumLines, float pixel, String text, int lines) {
    private static final int BOARD_WIDTH = 55, BOARD_ROWS = 8;
    private static final String MARGIN = "   ";
    private static final String BORDER = " ".repeat(BOARD_WIDTH / 5 + 2 * MARGIN.length());

    public static BoardTextLayout of(String text, boolean sandwich, boolean large) {
        if (!sandwich) {
            String[] split = text.split("\n", -1);
            int lines = Math.min(11, split.length);
            return new BoardTextLayout(large ? 232 : 63, 11, .012f, String.join("\n", Arrays.copyOf(split, lines)), lines);
        }

        text = text.replace("\r\n", "\n").replace('\r', '\n');
        var rows = new ArrayList<String>(BOARD_ROWS);
        for (int start = 0; rows.size() < BOARD_ROWS; ) {
            int end = start, space = -1;
            float used = 0;
            while (end < text.length() && text.charAt(end) != '\n') {
                int cp = text.codePointAt(end);
                if (cp == ' ') space = end;
                used += boldAdvance(cp);
                if (used > BOARD_WIDTH) {
                    if (space > start) end = space;
                    break;
                }
                end += Character.charCount(cp);
            }
            rows.add(text.substring(start, end));
            if (end == text.length()) break;
            start = end + (text.charAt(end) == '\n' || text.charAt(end) == ' ' ? 1 : 0);
        }
        // All flower overlays leave a 6 x 9 model-pixel window. Ten font pixels per model pixel.
        return new BoardTextLayout(BOARD_WIDTH, BOARD_ROWS, 1f / 160, String.join("\n", rows), rows.size());
    }

    // Bold vanilla advances; allow for uniform-font i, full-width CJK and wider accented bitmaps.
    private static float boldAdvance(int cp) {
        if (cp < 32 || cp > 126) return cp >= 0x3000 && cp <= 0x9fff ? 10 : 11;
        return switch (cp) {
            case '!', '\'', ',', '.', ':', ';', '|' -> 3;
            case 'i' -> 3.5f;
            case '`', 'l' -> 4;
            case ' ', '"', '(', ')', '*', 'I', '[', ']', 't', '{', '}' -> 5;
            case '<', '>', 'f', 'k' -> 6;
            case '@', '~' -> 8;
            default -> 7;
        };
    }

    public double chalkboardBottom() {
        return 1.535 + 19 * pixel - (lines * 10 - 1) * pixel;
    }

    // The item UV includes sample lettering. Size the same display's background to 86 x 120 px
    // with blank margins, so even a short message covers it without another entity. Bold spaces are 5 px.
    public String sandwichPanel() {
        if (text.isBlank()) return "";
        return BORDER + "\n\n" + MARGIN + text.replace("\n", MARGIN + "\n" + MARGIN) + MARGIN
                + "\n".repeat(BOARD_ROWS + 2 - lines) + BORDER;
    }
}
