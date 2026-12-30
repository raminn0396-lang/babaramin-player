package com.babaramin.sub;

import android.content.Context;
import android.graphics.Color;

/**
 * 2050 Spatial Luxury Themes — zero generic neon-purple gradients.
 * Clean matte surfaces, hairline titanium borders, surgical high-contrast accents.
 */
public class AppTheme {
    private static final String PREFS = "babaramin_player_ui_v2";
    private static final String KEY_THEME = "app_theme_2050";

    public enum ThemeId {
        OBSIDIAN_2050(
                "تیتانیوم مشکی (۲۰۵۰)",
                false,
                "#060608", "#0C0D10",
                "#111216", "#181A20", "#1E2028", "#262933",
                "#F4F4F0", "#08080A",
                "#E5C07B", "#30D158",
                "#F5F5F2", "#8E93A2", "#1F222B"
        ),
        CERAMIC_LIGHT(
                "سرامیک سفید (روز)",
                true,
                "#F4F3EE", "#ECEAE3",
                "#FFFFFF", "#F8F7F4", "#EFECE4", "#DFDCD3",
                "#111215", "#FFFFFF",
                "#B88635", "#16A34A",
                "#121316", "#6B6F7B", "#E2DFD7"
        ),
        OLIVE_TITANIUM(
                "تیتانیوم زیتونی",
                false,
                "#080B09", "#0E1310",
                "#131915", "#1B231E", "#222C25", "#2B372F",
                "#E8E2D0", "#090C0A",
                "#D4B475", "#4ADE80",
                "#F2F0E8", "#8B988F", "#202A23"
        ),
        ABYSSAL_SLATE(
                "اسلیت یخی",
                false,
                "#060A0F", "#0B111A",
                "#101721", "#17212F", "#1D2A3C", "#263549",
                "#E6F1FA", "#070B11",
                "#7CC4FA", "#34D399",
                "#F0F6FC", "#8AA0B8", "#1C293B"
        );

        public final String label;
        public final boolean isLight;
        public final int bgTop, bgBottom;
        public final int surface, card, cardActive, border;
        public final int primaryBg, primaryFg;
        public final int accent, success;
        public final int text, muted, track;

        ThemeId(String label, boolean isLight,
                String bgTop, String bgBottom,
                String surface, String card, String cardActive, String border,
                String primaryBg, String primaryFg,
                String accent, String success,
                String text, String muted, String track) {
            this.label = label;
            this.isLight = isLight;
            this.bgTop = Color.parseColor(bgTop);
            this.bgBottom = Color.parseColor(bgBottom);
            this.surface = Color.parseColor(surface);
            this.card = Color.parseColor(card);
            this.cardActive = Color.parseColor(cardActive);
            this.border = Color.parseColor(border);
            this.primaryBg = Color.parseColor(primaryBg);
            this.primaryFg = Color.parseColor(primaryFg);
            this.accent = Color.parseColor(accent);
            this.success = Color.parseColor(success);
            this.text = Color.parseColor(text);
            this.muted = Color.parseColor(muted);
            this.track = Color.parseColor(track);
        }
    }

    public static ThemeId get(Context ctx) {
        String name = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_THEME, ThemeId.OBSIDIAN_2050.name());
        try {
            return ThemeId.valueOf(name);
        } catch (Exception e) {
            return ThemeId.OBSIDIAN_2050;
        }
    }

    public static void set(Context ctx, ThemeId theme) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_THEME, theme.name()).apply();
    }
}
