package subvoid.sim.light;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * How a light shines, and the orders that change it.
 *
 * @param color red, green and blue from 0 to 255, like 0xFF8000
 * @param brightness from 0 to 100
 */
public record Glow(boolean on, int color, int brightness) {
    public static final int FULL = 100;
    /** What the glass of a light looks like while it is off. */
    public static final int DARK = 0x767C80;
    /** Colors that people can call by their name. */
    public static final Map<String, Integer> COLORS = colors();

    private static Map<String, Integer> colors() {
        Map<String, Integer> all = new LinkedHashMap<>();
        all.put("white", 0xF2F7FF);
        all.put("warm", 0xFFD9A0);
        all.put("red", 0xFF2A1E);
        all.put("orange", 0xFF6A14);
        all.put("amber", 0xFFA81C);
        all.put("yellow", 0xFFE234);
        all.put("green", 0x2EF25A);
        all.put("cyan", 0x2EDCFF);
        all.put("blue", 0x2C5CFF);
        all.put("purple", 0xA03CFF);
        all.put("magenta", 0xFF38C8);
        all.put("pink", 0xFF86AE);
        return Collections.unmodifiableMap(all);
    }

    /**
     * Follows an order such as {@code 1}, {@code 0}, {@code red}, {@code ff8000}, {@code 255 128 0}, {@code 40%} or {@code amber 40%}.
     * A color or a brightness also switches the light on, except for 0%. Something it does not understand changes nothing.
     */
    public Glow told(String order) {
        String text = order.strip().toLowerCase(Locale.ROOT);
        switch (text) {
            case "", "0", "off" -> { return new Glow(false, color, brightness); }
            case "1", "on" -> { return new Glow(true, color, brightness); }
            default -> {}
        }
        String[] words = text.split("[\\s,]+");
        int newColor = color, newBrightness = brightness, at = 0;
        if (words.length >= 3 && plain(words[0]) && plain(words[1]) && plain(words[2])) {
            newColor = 0;
            for (; at < 3; at++) newColor = newColor << 8 | Math.min(Integer.parseInt(words[at]), 255);
        }
        for (; at < words.length; at++) {
            String word = words[at];
            if (word.endsWith("%") && plain(word.substring(0, word.length() - 1))) newBrightness = Math.min(Integer.parseInt(word.substring(0, word.length() - 1)), FULL);
            else {
                int found = color(word);
                if (found < 0) return this;
                newColor = found;
            }
        }
        // Dark for now, but the next color or 1 brings back the brightness it had
        return newBrightness == 0 ? new Glow(false, newColor, brightness) : new Glow(true, newColor, newBrightness);
    }

    private static boolean plain(String word) { return word.matches("\\d{1,3}"); }

    /** A color by its name or as six digits, with or without a # in front, or -1. */
    public static int color(String word) {
        String text = word.toLowerCase(Locale.ROOT);
        if (COLORS.containsKey(text)) return COLORS.get(text);
        return text.matches("#?[0-9a-f]{6}") ? Integer.parseInt(text.replace("#", ""), 16) : -1;
    }

    /** What glass in front of it looks like. Even a dim light is bright to look at. */
    public int tint() {
        float share = 0.4f + 0.6f * brightness / FULL;
        return (int) ((color >> 16) * share) << 16 | (int) ((color >> 8 & 255) * share) << 8 | (int) ((color & 255) * share);
    }

    /** What people call this color, or its six digits. */
    public String name() {
        for (Map.Entry<String, Integer> known : COLORS.entrySet()) if (known.getValue() == color) return known.getKey();
        return String.format(Locale.ROOT, "%06x", color);
    }

    /** How far it shines, from 0 to the most that the light can do. Dark colors do not shine as far. */
    public int level(int most) {
        int peak = Math.max(color >> 16 & 255, Math.max(color >> 8 & 255, color & 255));
        return on && peak > 0 ? Math.max(1, Math.round((float) most * brightness / FULL * peak / 255)) : 0;
    }
}
