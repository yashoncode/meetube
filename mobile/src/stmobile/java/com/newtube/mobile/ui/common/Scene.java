package com.newtube.mobile.ui.common;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.LruCache;

import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import java.util.Random;

/**
 * MEETUBE(themes): the picture behind a theme's pages, drawn in code, and the rest of what makes the
 * theme: what moves over the picture ({@link HomeEffect}), the font, the corners, the loader and the
 * card style. Every large area is painted in a colour {@link #mix} let through, so the theme's text can
 * be read anywhere on it, whatever colours the user puts in.
 */
final class Scene {
    /** Scenes follow Look's plain patterns; a theme's {@code pattern} is one of either. */
    static final int COAST = 10;
    static final int DISTRICT = 11;
    static final int SEA = 12;
    static final int LAVA = 13;
    static final int WOODS = 14;
    static final int TOWN = 15;
    static final int ARCADE = 16;
    static final int MAINFRAME = 17;
    static final int ORBIT = 18;
    static final int AURORA = 19;
    static final int TORII = 20;
    static final int CINEMA = 21;
    static final int BLOSSOM = 22;
    static final int MANGA = 23;
    static final int CANDY = 24;
    static final int CLOUDS = 25;
    static final int BAUHAUS = 26;
    static final int NOTEBOOK = 27;

    /** What a theme sets besides its colours. */
    static final class Kit {
        final int motion;
        final String font;
        /** Of the videos, in dp. */
        final int corner;
        final String loader;
        final int card;

        Kit(int motion, String font, int corner, String loader, int card) {
            this.motion = motion;
            this.font = font;
            this.corner = corner;
            this.loader = loader;
            this.card = card;
        }
    }

    private static final Kit[] KITS = {
            new Kit(HomeEffect.STARS, "outfit", 10, Loader.NEON, AccentCard.LIT_RIM),
            new Kit(HomeEffect.RAIN, "geist_mono", 4, Loader.LIQUID_RING, AccentCard.DUAL_LIGHT),
            new Kit(HomeEffect.BUBBLES, "nunito", 28, Loader.GLASS_ORB, AccentCard.FROSTED_GLASS),
            new Kit(HomeEffect.EMBERS, "urbanist", 12, Loader.MORPHING_BLOB, AccentCard.CORNER_EMBER),
            new Kit(HomeEffect.FIREFLIES, "fraunces", 18, Loader.GLASS_ORBIT, AccentCard.ACCENT_MIST),
            new Kit(HomeEffect.STARS, "fraunces", 16, Loader.GLASS_ORBIT, AccentCard.ACCENT_MIST),
            new Kit(HomeEffect.STARS, "minecraft", 0, Loader.NEON, AccentCard.MINIMAL),
            new Kit(HomeEffect.CODE, "geist_mono", 0, Loader.NEON, AccentCard.MINIMAL),
            new Kit(HomeEffect.STARS, "geist_mono", 6, Loader.GLASS_ORBIT, AccentCard.LIT_RIM),
            new Kit(HomeEffect.SNOW, "manrope", 22, Loader.LIQUID_RING, AccentCard.DUAL_LIGHT),
            new Kit(HomeEffect.SNOW, "fraunces", 8, Loader.FROSTED, AccentCard.CORNER_EMBER),
            new Kit(HomeEffect.FIREFLIES, "fraunces", 6, Loader.NEON, AccentCard.LIT_RIM),
            new Kit(HomeEffect.SAKURA, "fraunces", 20, Loader.FROSTED_COOKIE, AccentCard.ACCENT_MIST),
            new Kit(HomeEffect.OFF, "urbanist", 0, Loader.COOKIE, AccentCard.MINIMAL),
            new Kit(HomeEffect.BUBBLES, "nunito", 30, Loader.COOKIE, AccentCard.ACCENT_MIST),
            new Kit(HomeEffect.OFF, "nunito", 24, Loader.GLASS_ORB, AccentCard.FROSTED_GLASS),
            new Kit(HomeEffect.OFF, "outfit", 0, Loader.COOKIE, AccentCard.PLAIN),
            new Kit(HomeEffect.OFF, "fraunces", 14, Loader.FROSTED, AccentCard.PLAIN),
    };

    /** Null for a plain pattern, which leaves all that as the user has it. */
    @Nullable
    static Kit kit(int pattern) {
        return is(pattern) ? KITS[pattern - COAST] : null;
    }

    static boolean is(int pattern) {
        return pattern >= COAST && pattern < COAST + KITS.length;
    }

    /** Pages of a few sizes are open at once (Home runs under the bars, others stop at them). */
    private static final LruCache<String, Bitmap> PAGES = new LruCache<>(3);
    /** Wide enough to look sharp behind a page, a third of a big phone's pixels. */
    private static final int MAX_WIDTH = 720;

    /** The picture for a page of this size; the screens share it. */
    static Bitmap page(Look look, int width, int height) {
        String key = look.pattern + "," + look.page + "," + look.text + "," + look.accent + "," + width + "x" + height;
        Bitmap page = PAGES.get(key);
        if (page == null) {
            long start = android.os.SystemClock.uptimeMillis();
            float scale = Math.min(1f, MAX_WIDTH / (float) Math.min(width, height));
            page = draw(look, Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
            PAGES.put(key, page);
            android.util.Log.d("MeeTubeLook", "look scene " + look.pattern + " drawn in " + (android.os.SystemClock.uptimeMillis() - start) + " ms");
        }
        return page;
    }

    static Bitmap draw(Look look, int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        new Scene(look, new Canvas(bitmap), width, height).draw();
        return bitmap;
    }

    private final Look look;
    private final Canvas c;
    private final float w;
    private final float h;
    /** A 400th of the page's short side. */
    private final float u;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path path = new Path();
    private final Random random;

    private Scene(Look look, Canvas canvas, float w, float h) {
        this.look = look;
        c = canvas;
        this.w = w;
        this.h = h;
        u = Math.min(w, h) / 400f;
        random = new Random(look.pattern * 71L);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    private void draw() {
        c.drawColor(look.page);
        switch (look.pattern) {
            case COAST: coast(); break;
            case DISTRICT: district(); break;
            case SEA: sea(); break;
            case LAVA: lava(); break;
            case WOODS: woods(); break;
            case TOWN: town(); break;
            case ARCADE: arcade(); break;
            case MAINFRAME: mainframe(); break;
            case ORBIT: orbit(); break;
            case AURORA: aurora(); break;
            case TORII: torii(); break;
            case CINEMA: cinema(); break;
            case BLOSSOM: blossom(); break;
            case MANGA: manga(); break;
            case CANDY: candy(); break;
            case CLOUDS: clouds(); break;
            case BAUHAUS: bauhaus(); break;
            case NOTEBOOK: notebook(); break;
        }
        // The strips behind the system bars are the plain page colour on some screens.
        shade(0, 0, 0, h * 0.05f, look.page, clear(look.page));
        rect(0, 0, w, h * 0.05f);
        shade(0, h * 0.965f, 0, h, clear(look.page), look.page);
        rect(0, h * 0.965f, w, h);
    }

    // ---- the pictures: dark ----

    /** A striped sun going down behind palms, over a neon grid. */
    private void coast() {
        float sea = h * 0.60f;
        sky(0, sea, look.page, mix(0x5B1A8C, 0.75f), mix(0xD62B86, 0.95f), mix(0xFF7A4A, 0.9f));
        stars(50, 0.04f, 0.34f);
        float r = 125 * u;
        float cy = sea - 70 * u;
        glow(w / 2, cy, r * 1.9f, mix(0xFF4FA0, 0.9f), 0.6f);
        c.save();
        c.clipRect(0, 0, w, sea);
        for (int i = 0; i < 6; i++) { // the gaps widen towards the sea
            float y = cy - 5 * u + i * 21 * u;
            c.clipOutRect(0, y, w, y + (3 + i * 1.7f) * u);
        }
        shade(0, cy - r, 0, cy + r, mix(0xFFC53D, 1f), mix(0xFF2E88, 1f));
        c.drawCircle(w / 2, cy, r, p);
        c.restore();
        ridge(sea, 60 * u, 30 * u, mix(0x3A0F5E, 0.8f), true);
        shade(0, sea, 0, h, mix(0x3B0A6B, 0.9f), mix(0x0C0420, 1f));
        rect(0, sea, w, h);
        ink(mix(0x19D3FF, 0.75f), 1.3f);
        for (int i = -16; i <= 16; i++) {
            c.drawLine(w / 2 + i * 9 * u, sea, w / 2 + i * 75 * u, h, p);
        }
        ink(mix(0xFF3FA4, 0.95f), 1.5f);
        for (float y = 0, step = 4 * u; sea + y < h; y += step, step *= 1.3f) {
            c.drawLine(0, sea + y, w, sea + y, p);
        }
        palm(48 * u, h * 0.80f, 330 * u, 26 * u);
        palm(w - 30 * u, h * 0.76f, 240 * u, -34 * u);
    }

    private void palm(float x, float foot, float tall, float lean) {
        int dark = mix(0x0A0216, 1f);
        ink(dark, 8);
        path.reset();
        path.moveTo(x, foot);
        path.quadTo(x - lean * 0.2f, foot - tall * 0.55f, x + lean, foot - tall);
        c.drawPath(path, p);
        float tx = x + lean;
        float ty = foot - tall;
        for (int i = 0; i < 9; i++) {
            double a = Math.PI * (1.12 - 1.24 * i / 8);
            float len = tall * (0.30f + 0.05f * (i % 3));
            float ex = tx + (float) Math.cos(a) * len;
            float ey = ty - (float) Math.sin(a) * len * 0.45f + len * 0.42f;
            float mx = tx + (float) Math.cos(a) * len * 0.6f;
            float my = ty - Math.abs((float) Math.sin(a)) * len * 0.75f - len * 0.12f;
            path.reset();
            path.moveTo(tx, ty);
            path.quadTo(mx, my, ex, ey);
            path.quadTo(mx, my + len * 0.26f, tx, ty + 3 * u);
            fill(dark);
        }
    }

    /** A city in the rain: haze, lit windows, neon signs, and their light on the wet street. */
    private void district() {
        float street = h * 0.86f;
        sky(0, street, look.page, mix(0x12205A, 0.9f), mix(0x0E6C8C, 0.85f), mix(0xC01F7A, 0.7f));
        glow(w * 0.75f, h * 0.42f, 190 * u, mix(0xFF2E9A, 0.8f), 0.5f);
        glow(w * 0.15f, h * 0.6f, 200 * u, mix(0x00D9FF, 0.7f), 0.5f);
        int[] walls = {mix(0x1D3F78, 0.8f), mix(0x12244E, 0.9f), mix(0x060A18, 1f)};
        int[] lights = {0xF5EE30, 0x3FE8FF, 0xFF4FB0};
        for (int layer = 0; layer < 3; layer++) {
            float wide = (44 + layer * 22) * u;
            for (float x = -random.nextFloat() * wide; x < w; ) {
                float bw = wide * (0.75f + random.nextFloat() * 0.6f);
                float top = h * (0.20f + layer * 0.17f) + random.nextFloat() * h * 0.20f;
                p.setColor(walls[layer]);
                rect(x, top, x + bw - 2 * u, street);
                if (random.nextInt(3) == 0) {
                    ink(walls[layer], 2);
                    c.drawLine(x + bw / 2, top, x + bw / 2, top - 34 * u, p);
                    dot(x + bw / 2, top - 34 * u, 2.2f * u, mix(0xFF3040, 1f));
                }
                float cell = (7 + layer * 3) * u;
                int lit = lights[random.nextInt(3)];
                for (float wy = top + cell; wy < street - cell; wy += cell * 1.7f) {
                    for (float wx = x + cell * 0.8f; wx < x + bw - cell * 1.4f; wx += cell * 1.5f) {
                        if (random.nextFloat() < 0.33f) {
                            p.setColor(mix(random.nextInt(4) == 0 ? lights[random.nextInt(3)] : lit, 0.35f + 0.5f * random.nextFloat()));
                            rect(wx, wy, wx + cell * 0.7f, wy + cell * 0.85f);
                        }
                    }
                }
                x += bw;
            }
        }
        sign(w * 0.10f, h * 0.60f, 24 * u, 110 * u, 0xFF2E9A);
        sign(w * 0.83f, h * 0.55f, 28 * u, 140 * u, 0x00D9FF);
        sign(w * 0.47f, h * 0.68f, 90 * u, 26 * u, look.accent);
        shade(0, street, 0, h, mix(0x0B1A38, 1f), look.page);
        rect(0, street, w, h);
        for (int i = 0; i < 46; i++) {
            ink(mix(lights[random.nextInt(3)], 0.35f + 0.4f * random.nextFloat()), 1.6f);
            float x = random.nextFloat() * w;
            float y = street + 4 * u + random.nextFloat() * (h - street) * 0.7f;
            c.drawLine(x, y, x + (8 + 26 * random.nextFloat()) * u, y, p);
        }
    }

    private void sign(float x, float y, float sw, float sh, int color) {
        int neon = mix(color, 1f);
        glow(x + sw / 2, y + sh / 2, Math.max(sw, sh), neon, 0.55f);
        p.setColor(mix(0x05060C, 1f));
        c.drawRoundRect(x, y, x + sw, y + sh, 4 * u, 4 * u, p);
        ink(neon, 2.4f);
        c.drawRoundRect(x, y, x + sw, y + sh, 4 * u, 4 * u, p);
        boolean tall = sh > sw;
        float side = Math.min(sw, sh);
        for (float at = side * 0.5f; at < Math.max(sw, sh) - side * 0.3f; at += side * 0.85f) { // letters of no language
            float cx = tall ? x + sw / 2 : x + at;
            float cy = tall ? y + at : y + sh / 2;
            float s = side * 0.24f;
            c.drawLine(cx - s, cy - s, cx + s, cy - s, p);
            c.drawLine(random.nextBoolean() ? cx - s : cx + s, cy - s, cx, cy + s, p);
            if (random.nextBoolean()) {
                c.drawLine(cx - s, cy + s * 0.2f, cx + s, cy + s * 0.2f, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** Light from above, a whale, fish, and a reef on the sea floor. */
    private void sea() {
        sky(0, h, look.page, mix(0x1593C9, 0.85f), mix(0x0C5C94, 0.9f), mix(0x06304F, 1f), mix(0x03182A, 1f));
        for (int i = 0; i < 6; i++) {
            float x = w * (0.08f + 0.17f * i);
            path.reset();
            path.moveTo(x, 0);
            path.lineTo(x + 26 * u, 0);
            path.lineTo(x + (95 - i * 40) * u, h * 0.62f);
            path.lineTo(x + (10 - i * 46) * u, h * 0.62f);
            path.close();
            int ray = mix(0x7FE3FF, 0.8f);
            shade(0, 0, 0, h * 0.62f, ColorUtils.setAlphaComponent(ray, 110), clear(ray));
            c.drawPath(path, p);
            p.setShader(null);
        }
        whale(w * 0.60f, h * 0.30f, 120 * u);
        for (int i = 0; i < 17; i++) {
            fish(w * 0.10f + random.nextFloat() * w * 0.46f, h * (0.48f + 0.12f * random.nextFloat()),
                    (7 + 5 * random.nextFloat()) * u, mix(0xFFB03A, 0.95f));
        }
        for (int i = 0; i < 9; i++) {
            fish(w * 0.60f + random.nextFloat() * w * 0.36f, h * (0.62f + 0.07f * random.nextFloat()),
                    (5 + 4 * random.nextFloat()) * u, mix(0x2EC4F0, 0.9f));
        }
        ridge(h * 0.86f, 34 * u, 90 * u, mix(0x0A3F63, 1f), false);
        for (int i = 0; i < 9; i++) {
            kelp(w * (0.02f + 0.125f * i) + random.nextFloat() * 14 * u, h, (120 + 130 * random.nextFloat()) * u,
                    mix(i % 2 == 0 ? 0x0F7F6A : 0x0B5E5A, 1f));
        }
        coral(w * 0.24f, h * 0.93f, 34 * u, -90, 4, mix(0xFF5C7F, 0.95f));
        coral(w * 0.80f, h * 0.94f, 42 * u, -90, 4, mix(0xFF8A3D, 0.95f));
        coral(w * 0.55f, h * 0.95f, 26 * u, -90, 4, mix(0xB45CFF, 0.95f));
        ridge(h * 0.95f, 12 * u, 70 * u, mix(0x05263C, 1f), false);
    }

    private void whale(float x, float y, float s) {
        path.reset();
        path.moveTo(x - s, y);
        path.cubicTo(x - s * 0.95f, y - s * 0.55f, x + s * 0.15f, y - s * 0.55f, x + s * 0.75f, y - s * 0.05f);
        path.cubicTo(x + s * 0.88f, y - s * 0.18f, x + s * 0.95f, y - s * 0.36f, x + s * 1.22f, y - s * 0.40f);
        path.cubicTo(x + s * 1.18f, y - s * 0.22f, x + s * 1.10f, y - s * 0.12f, x + s * 0.98f, y - s * 0.02f);
        path.cubicTo(x + s * 1.12f, y + s * 0.02f, x + s * 1.22f, y + s * 0.12f, x + s * 1.26f, y + s * 0.26f);
        path.cubicTo(x + s * 1.04f, y + s * 0.24f, x + s * 0.90f, y + s * 0.14f, x + s * 0.76f, y + s * 0.08f);
        path.cubicTo(x + s * 0.35f, y + s * 0.42f, x - s * 0.75f, y + s * 0.42f, x - s, y);
        fill(mix(0x06263F, 1f));
        path.reset(); // the pale throat
        path.moveTo(x - s * 0.99f, y + s * 0.03f);
        path.cubicTo(x - s * 0.7f, y + s * 0.13f, x - s * 0.3f, y + s * 0.14f, x + s * 0.12f, y + s * 0.27f);
        path.cubicTo(x - s * 0.3f, y + s * 0.38f, x - s * 0.85f, y + s * 0.34f, x - s * 0.99f, y + s * 0.03f);
        fill(mix(0x3E88AE, 0.9f));
        path.reset(); // the fin
        path.moveTo(x - s * 0.30f, y + s * 0.18f);
        path.quadTo(x - s * 0.14f, y + s * 0.52f, x + s * 0.18f, y + s * 0.62f);
        path.quadTo(x + s * 0.12f, y + s * 0.34f, x - s * 0.02f, y + s * 0.16f);
        path.close();
        fill(mix(0x041C30, 1f));
        dot(x - s * 0.66f, y - s * 0.03f, 2.4f * u, mix(0xBFEFFF, 1f));
    }

    private void fish(float x, float y, float s, int color) {
        p.setColor(color);
        c.drawOval(x - s, y - s * 0.45f, x + s, y + s * 0.45f, p);
        path.reset();
        path.moveTo(x + s * 0.8f, y);
        path.lineTo(x + s * 1.6f, y - s * 0.5f);
        path.lineTo(x + s * 1.6f, y + s * 0.5f);
        path.close();
        fill(color);
    }

    private void kelp(float x, float foot, float tall, int color) {
        ink(color, 6);
        path.reset();
        path.moveTo(x, foot);
        float bend = 12 * u;
        for (float y = 0; y < tall; y += 30 * u, bend = -bend) {
            path.quadTo(x + bend, foot - y - 15 * u, x, foot - y - 30 * u);
        }
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        for (float y = 20 * u; y < tall; y += 18 * u) {
            c.save();
            c.rotate((y / (18 * u)) % 2 < 1 ? 35 : -35, x, foot - y);
            c.drawOval(x - 3.5f * u, foot - y - 20 * u, x + 3.5f * u, foot - y, p);
            c.restore();
        }
    }

    private void coral(float x, float y, float len, float angle, int depth, int color) {
        float ex = x + (float) Math.cos(Math.toRadians(angle)) * len;
        float ey = y + (float) Math.sin(Math.toRadians(angle)) * len;
        ink(color, 2 + depth * 1.7f);
        c.drawLine(x, y, ex, ey, p);
        p.setStyle(Paint.Style.FILL);
        if (depth > 0) {
            for (int turn = -30; turn <= 30; turn += 30) {
                if (turn != 0 || depth % 2 == 0) {
                    coral(ex, ey, len * 0.72f, angle + turn + random.nextInt(14) - 7, depth - 1, color);
                }
            }
        }
    }

    /** A volcano erupting over a river of lava. */
    private void lava() {
        float foot = h * 0.74f;
        sky(0, foot, look.page, mix(0x4A0E0A, 0.95f), mix(0xA32A0C, 0.95f), mix(0xE8560F, 0.9f));
        float cx = w * 0.56f;
        float top = h * 0.36f;
        for (int i = 0; i < 26; i++) { // smoke, lit from below
            float up = i / 26f;
            dot(cx + (float) Math.sin(i * 1.7f) * 26 * u * (0.5f + up) - up * 110 * u, top - up * h * 0.25f,
                    (22 + 44 * up) * u, mix(up < 0.3f ? 0x8A2A12 : 0x3A1512, 0.95f - up * 0.35f));
        }
        glow(cx, top, 170 * u, mix(0xFF8A1F, 1f), 0.85f);
        ink(mix(0xFFA62B, 1f), 3.2f);
        for (int i = 0; i < 15; i++) { // the fountain
            float a = (i - 7) * 0.13f;
            path.reset();
            path.moveTo(cx, top);
            path.quadTo(cx + a * 90 * u, top - (150 - Math.abs(i - 7) * 11) * u, cx + a * 230 * u, top - (70 - Math.abs(i - 7) * 16) * u);
            c.drawPath(path, p);
        }
        path.reset();
        path.moveTo(cx - 34 * u, top);
        path.lineTo(cx + 36 * u, top + 3 * u);
        path.cubicTo(cx + 80 * u, top + h * 0.14f, cx + 170 * u, foot - h * 0.06f, cx + 330 * u, foot + 10 * u);
        path.lineTo(cx - 350 * u, foot + 10 * u);
        path.cubicTo(cx - 170 * u, foot - h * 0.07f, cx - 90 * u, top + h * 0.15f, cx - 34 * u, top);
        path.close();
        shade(0, top, 0, foot, mix(0x5C1A10, 1f), mix(0x200A08, 1f));
        c.drawPath(path, p);
        p.setShader(null);
        float[][] flows = {{-16, -70, -40, -150}, {4, 20, -10, 34}, {24, 70, 60, 170}};
        for (float[] flow : flows) {
            path.reset();
            path.moveTo(cx + flow[0] * u, top + 2 * u);
            path.cubicTo(cx + flow[1] * u, top + h * 0.12f, cx + flow[2] * u, top + h * 0.22f, cx + flow[3] * u, foot + 6 * u);
            ink(mix(0xC22A08, 1f), 13);
            c.drawPath(path, p);
            ink(mix(0xFF8A1F, 1f), 5);
            c.drawPath(path, p);
        }
        shade(0, foot, 0, h, mix(0xFF7A18, 1f), mix(0x8E1D06, 1f));
        rect(0, foot, w, h);
        for (int i = 0; i < 40; i++) {
            ink(mix(i % 2 == 0 ? 0xFFB53A : 0x7A1505, 0.9f), 2.5f);
            float x = random.nextFloat() * w;
            float y = foot + random.nextFloat() * (h - foot);
            c.drawLine(x, y, x + (18 + 40 * random.nextFloat()) * u, y + 2 * u, p);
        }
        rocks(foot + 14 * u, -1);
        rocks(foot + 14 * u, 1);
    }

    /** A bank of black rock from the {@code side} edge, narrowing up the river. */
    private void rocks(float top, int side) {
        float edge = side < 0 ? 0 : w;
        path.reset();
        path.moveTo(edge, top - 24 * u);
        for (float y = top - 10 * u; y < h + 20 * u; y += 26 * u) {
            float reach = (24 + (y - top) * 0.42f / u + random.nextFloat() * 34) * u;
            path.lineTo(edge - side * reach, y);
        }
        path.lineTo(edge, h);
        path.close();
        fill(mix(0x120605, 1f));
        ink(mix(0x7A2410, 1f), 1.6f);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Pines in the mist under a big moon. */
    private void woods() {
        sky(0, h, look.page, mix(0x1C4A3E, 0.95f), mix(0x3E8066, 0.85f), mix(0x17402F, 1f), mix(0x071A12, 1f));
        stars(36, 0.05f, 0.28f);
        glow(w * 0.68f, h * 0.24f, 180 * u, mix(0xE9F6C8, 0.7f), 0.7f);
        dot(w * 0.68f, h * 0.24f, 62 * u, mix(0xEAF2CB, 0.85f));
        dot(w * 0.64f, h * 0.225f, 11 * u, mix(0xB7C79A, 0.6f));
        dot(w * 0.72f, h * 0.262f, 15 * u, mix(0xB7C79A, 0.6f));
        ridge(h * 0.44f, 60 * u, 60 * u, mix(0x3A7862, 0.75f), true);
        int[] greens = {0x2C6650, 0x1C4C3A, 0x103427, 0x061A12};
        for (int layer = 0; layer < 4; layer++) {
            float foot = h * (0.60f + 0.145f * layer);
            int green = mix(greens[layer], 1f);
            for (float x = -10 * u; x < w + 20 * u; x += (20 + layer * 13) * u * (0.7f + random.nextFloat() * 0.6f)) {
                pine(x, foot, (84 + layer * 40) * u * (0.7f + 0.6f * random.nextFloat()), green);
            }
            p.setColor(green);
            rect(0, foot - (8 + 3 * layer) * u, w, h); // up to the lowest branches
            if (layer < 3) { // mist between the rows
                int mist = mix(0x7FBFA0, 0.55f);
                shade(0, foot - 10 * u, 0, foot + h * 0.145f, clear(mist), ColorUtils.setAlphaComponent(mist, 120));
                rect(0, foot - 10 * u, w, foot + h * 0.145f); // down to the next row, which hides its edge
            }
        }
    }

    private void pine(float x, float foot, float tall, int color) {
        p.setColor(color);
        rect(x - tall * 0.02f, foot - tall * 0.2f, x + tall * 0.02f, foot);
        path.reset();
        for (int i = 0; i < 5; i++) {
            float top = foot - tall + i * tall * 0.17f;
            float half = tall * (0.07f + 0.045f * i);
            path.moveTo(x, top);
            path.lineTo(x + half, top + tall * 0.27f);
            path.lineTo(x - half, top + tall * 0.27f);
            path.close();
        }
        fill(color);
    }

    /** A brushed, swirling sky over a village with its lamps lit. */
    private void town() {
        sky(0, h, look.page, mix(0x1B3FA0, 0.9f), mix(0x2E6BC4, 0.85f), mix(0x12235E, 1f), mix(0x0A1130, 1f));
        float[][] whirls = {{0.30f, 0.26f, 92}, {0.72f, 0.42f, 74}, {0.16f, 0.52f, 48}};
        int[] blues = {0x5FA8F0, 0x2C57C8, 0x9AD0F5, 0x1B2F86, 0xE8C95A};
        for (int i = 0; i < 760; i++) { // brush strokes, bent around the whirls
            float x = random.nextFloat() * w;
            float y = h * (0.06f + 0.64f * random.nextFloat());
            float dx = 1;
            float dy = 0.18f * (float) Math.sin(x / (40 * u));
            for (float[] whirl : whirls) {
                float ox = x - whirl[0] * w;
                float oy = y - whirl[1] * h;
                float d = (float) Math.hypot(ox, oy) / (whirl[2] * u);
                float pull = 3f / (1 + d * d * d);
                dx += -oy / (whirl[2] * u) / Math.max(d, 0.2f) * pull;
                dy += ox / (whirl[2] * u) / Math.max(d, 0.2f) * pull;
            }
            float len = (9 + 13 * random.nextFloat()) * u / (float) Math.hypot(dx, dy);
            ink(mix(blues[random.nextInt(12) == 0 ? 4 : random.nextInt(4)], 0.45f + 0.4f * random.nextFloat()), 3.6f);
            c.drawLine(x - dx * len, y - dy * len, x + dx * len, y + dy * len, p);
        }
        float[][] lights = {{0.86f, 0.15f, 30}, {0.52f, 0.14f, 13}, {0.10f, 0.14f, 11}, {0.50f, 0.36f, 12}, {0.90f, 0.33f, 10}, {0.38f, 0.56f, 9}};
        for (float[] star : lights) {
            float x = star[0] * w;
            float y = star[1] * h;
            for (int ring = 4; ring > 0; ring--) {
                p.setStyle(Paint.Style.FILL);
                dot(x, y, star[2] * u * (0.8f + ring * 0.45f), ColorUtils.setAlphaComponent(mix(0xFFD23F, 0.9f), 60));
            }
            dot(x, y, star[2] * u, mix(0xFFDE59, 1f));
        }
        dot(w * 0.86f - 13 * u, h * 0.15f - 8 * u, 25 * u, mix(0xB99228, 0.75f)); // the moon's dark side
        ridge(h * 0.70f, 60 * u, 90 * u, mix(0x1A3A8A, 1f), false);
        ridge(h * 0.77f, 34 * u, 70 * u, mix(0x10235C, 1f), false);
        for (int row = 0; row < 3; row++) {
            for (float x = -14 * u; x < w; x += (34 + 22 * random.nextFloat()) * u) {
                house(x, h * (0.83f + 0.06f * row) + random.nextFloat() * 8 * u, (24 + 6 * row) * u, row);
            }
        }
        path.reset(); // the cypress
        float x = w * 0.13f;
        path.moveTo(x - 26 * u, h);
        path.cubicTo(x - 46 * u, h * 0.84f, x - 14 * u, h * 0.72f, x - 4 * u, h * 0.56f);
        path.cubicTo(x + 10 * u, h * 0.70f, x + 40 * u, h * 0.82f, x + 30 * u, h);
        path.close();
        fill(mix(0x081127, 1f));
        ink(mix(0x1E4A4A, 1f), 2.4f);
        for (int i = 0; i < 9; i++) {
            float at = h * (0.66f + 0.036f * i);
            c.drawLine(x - (4 + i * 2) * u, at + 22 * u, x + (i % 2 == 0 ? 2 : -3) * u, at, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void house(float x, float foot, float s, int row) {
        p.setColor(mix(row == 0 ? 0x24408E : row == 1 ? 0x1B2F70 : 0x131F50, 1f));
        rect(x, foot - s * 0.8f, x + s * 1.1f, foot + h * 0.10f);
        path.reset();
        path.moveTo(x - s * 0.1f, foot - s * 0.8f);
        path.lineTo(x + s * 0.55f, foot - s * 1.4f);
        path.lineTo(x + s * 1.2f, foot - s * 0.8f);
        path.close();
        fill(mix(row == 0 ? 0x2F5F9A : 0x0C1538, 1f));
        for (int i = 0; i < 2; i++) {
            if (random.nextInt(4) > 0) {
                p.setColor(mix(0xFFC93C, 1f));
                rect(x + s * (0.2f + 0.45f * i), foot - s * 0.55f, x + s * (0.42f + 0.45f * i), foot - s * 0.25f);
            }
        }
    }

    private static final String[][] SPRITES = {
            {"  X     X  ", "   X   X   ", "  XXXXXXX  ", " XX XXX XX ", "XXXXXXXXXXX", "X XXXXXXX X", "X X     X X", "   XX XX   "},
            {"   XX   ", "  XXXX  ", " XXXXXX ", "XX XX XX", "XXXXXXXX", "  X  X  ", " X XX X ", "X X  X X"},
            {"    XXXX    ", " XXXXXXXXXX ", "XXXXXXXXXXXX", "XXX  XX  XXX", "XXXXXXXXXXXX", "   XX  XX   ", "  XX XX XX  ", "XX        XX"},
            {"     X     ", "    XXX    ", "    XXX    ", " XXXXXXXXX ", "XXXXXXXXXXX", "XXXXXXXXXXX", "XXXXXXXXXXX"},
            {" XX XX ", "XXXXXXX", "XXXXXXX", " XXXXX ", "  XXX  ", "   X   "},
    };

    /** An arcade cabinet's screen: invaders above, brick and pipe below. */
    private void arcade() {
        float px = 5 * u;
        p.setAntiAlias(false);
        sky(0, h, look.page, mix(0x3A0A78, 0.9f), mix(0x5A12A0, 0.8f), mix(0x260552, 1f));
        for (int i = 0; i < 70; i++) {
            p.setColor(mix(i % 3 == 0 ? 0xFFE066 : 0xB58CFF, 0.5f + 0.5f * random.nextFloat()));
            float x = Math.round(random.nextFloat() * w / px) * px;
            float y = Math.round(random.nextFloat() * h * 0.75f / px) * px;
            rect(x, y, x + px * 0.8f, y + px * 0.8f);
        }
        int[] inks = {0xFF2E88, 0x19E3FF, 0x7CFF4F};
        for (int row = 0; row < 5; row++) {
            for (int i = 0; i < 5; i++) {
                sprite(SPRITES[(row + 1) % 3], w * (0.12f + 0.19f * i) + (row % 2) * 4 * u, h * (0.13f + 0.105f * row), px, mix(inks[row % 3], 0.95f));
            }
        }
        p.setColor(mix(0xFFE066, 1f));
        for (int i = 0; i < 4; i++) {
            float x = w * (0.2f + 0.21f * i);
            rect(x, h * (0.67f + 0.02f * (i % 3)), x + px, h * (0.685f + 0.02f * (i % 3)));
        }
        sprite(SPRITES[3], w * 0.50f, h * 0.755f, px * 1.1f, mix(0x19E3FF, 1f));
        for (int i = 0; i < 3; i++) {
            sprite(SPRITES[4], w * 0.80f + i * 9 * px * 0.8f, h * 0.09f, px * 0.7f, mix(0xFF2E55, 1f));
        }
        float ground = h * 0.86f;
        float brick = 8 * px;
        int row = 0;
        for (float y = ground; y < h; y += brick * 0.5f, row++) {
            for (float x = row % 2 == 0 ? 0 : -brick / 2; x < w; x += brick) {
                p.setColor(mix(row == 0 ? 0x1FBF5A : 0xC2491D, row == 0 ? 0.95f : 0.85f));
                rect(x, y, x + brick - px * 0.6f, y + brick * 0.5f - px * 0.6f);
            }
        }
        float pipe = w * 0.80f; // the pipe
        p.setColor(mix(0x18A84C, 1f));
        rect(pipe, ground - 12 * px, pipe + 9 * px, ground);
        rect(pipe - px, ground - 15 * px, pipe + 10 * px, ground - 11 * px);
        p.setColor(mix(0x6BFF9A, 0.7f));
        rect(pipe + px, ground - 14 * px, pipe + 2 * px, ground);
        for (int i = 0; i < 3; i++) { // the blocks
            float x = w * 0.10f + i * 7 * px;
            p.setColor(mix(0xFFB020, 1f));
            rect(x, h * 0.70f, x + 6.4f * px, h * 0.70f + 6.4f * px);
            p.setColor(mix(0x7A3A00, 1f));
            rect(x + 2 * px, h * 0.70f + px, x + 4.4f * px, h * 0.70f + 2 * px);
            rect(x + 3.4f * px, h * 0.70f + 2 * px, x + 4.4f * px, h * 0.70f + 3.4f * px);
            rect(x + 2.6f * px, h * 0.70f + 4.4f * px, x + 3.6f * px, h * 0.70f + 5.4f * px);
        }
        p.setAntiAlias(true);
    }

    private void sprite(String[] rows, float cx, float top, float px, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        for (int y = 0; y < rows.length; y++) {
            float left = cx - rows[y].length() * px / 2;
            for (int x = 0; x < rows[y].length(); x++) {
                if (rows[y].charAt(x) == 'X') {
                    rect(left + x * px, top + y * px, left + (x + 1) * px + 0.5f, top + (y + 1) * px + 0.5f);
                }
            }
        }
    }

    static final String GLYPHS = "01<>[]{}#$%&*+=/ABCDEF23456789";

    /** Code raining down an old green tube. */
    private void mainframe() {
        glow(w / 2, h * 0.45f, h * 0.55f, mix(0x0E7A38, 0.9f), 0.8f);
        p.setTypeface(Typeface.MONOSPACE);
        float size = 13 * u;
        p.setTextSize(size);
        for (float x = 4 * u; x < w; x += size * 0.95f) {
            float head = random.nextFloat() * h * 1.3f;
            float tail = (120 + 340 * random.nextFloat()) * u;
            for (float y = Math.max(size, head - tail); y < Math.min(h, head); y += size) {
                float near = 1 - (head - y) / tail;
                p.setColor(mix(head - y < size ? 0xD8FFE0 : 0x2FE06A, 0.12f + 0.75f * near * near));
                int glyph = random.nextInt(GLYPHS.length());
                c.drawText(GLYPHS, glyph, glyph + 1, x, y, p);
            }
        }
        p.setColor(ColorUtils.setAlphaComponent(look.page, 90));
        for (float y = 0; y < h; y += 4 * u) {
            rect(0, y, w, y + 1.4f * u);
        }
        ink(mix(0x2FAE5A, 0.8f), 1.4f);
        for (int i = 0; i < 3; i++) { // windows of a system no one remembers
            float x = w * (i == 1 ? 0.36f : 0.07f);
            float y = h * (0.17f + 0.27f * i);
            p.setStyle(Paint.Style.FILL);
            p.setColor(mix(0x04140A, 1f));
            rect(x, y, x + w * 0.56f, y + 96 * u);
            ink(mix(0x2FAE5A, 0.8f), 1.4f);
            rect(x, y, x + w * 0.56f, y + 96 * u);
            c.drawLine(x, y + 15 * u, x + w * 0.56f, y + 15 * u, p);
            path.reset();
            for (int k = 0; k <= 40; k++) {
                float at = x + 8 * u + k * (w * 0.56f - 16 * u) / 40;
                float beat = i == 0 ? (k % 13 == 6 ? -26 : k % 13 == 7 ? 20 : 0) : i == 1 ? -24 * random.nextFloat() : (float) Math.sin(k * 0.6f) * 22;
                if (k == 0) path.moveTo(at, y + 56 * u + beat * u);
                else path.lineTo(at, y + 56 * u + beat * u);
            }
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** A ringed planet on a flight plan. */
    private void orbit() {
        sky(0, h, look.page, mix(0x0A2B44, 0.9f), mix(0x0E4A63, 0.8f), mix(0x061620, 1f));
        glow(w * 0.2f, h * 0.22f, 190 * u, mix(0x7A3FE0, 0.8f), 0.55f);
        glow(w * 0.9f, h * 0.45f, 170 * u, mix(0x0090D0, 0.8f), 0.5f);
        stars(120, 0.04f, 0.96f);
        ink(mix(0x00D1FF, 0.22f), 1);
        for (float x = 0; x < w; x += 40 * u) {
            c.drawLine(x, 0, x, h, p);
        }
        for (float y = 0; y < h; y += 40 * u) {
            c.drawLine(0, y, w, y, p);
        }
        float px = w * 0.60f;
        float py = h * 0.62f;
        float r = 104 * u;
        c.save();
        c.rotate(-22, px, py);
        ink(mix(0xE8C08A, 0.75f), 11);
        RectF ring = new RectF(px - r * 1.75f, py - r * 0.42f, px + r * 1.75f, py + r * 0.42f);
        c.drawArc(ring, 180, 180, false, p);
        ink(mix(0x9A6BE0, 0.8f), 5);
        RectF outer = new RectF(px - r * 1.98f, py - r * 0.52f, px + r * 1.98f, py + r * 0.52f);
        c.drawArc(outer, 180, 180, false, p);
        p.setStyle(Paint.Style.FILL);
        glow(px, py, r * 1.35f, mix(0x35C8FF, 1f), 0.7f);
        c.save();
        path.reset();
        path.addCircle(px, py, r, Path.Direction.CW);
        c.clipPath(path);
        shade(0, py - r, 0, py + r, mix(0x2FB8E8, 1f), mix(0x123C7A, 1f));
        rect(px - r, py - r, px + r, py + r);
        for (int i = 0; i < 6; i++) {
            p.setColor(ColorUtils.setAlphaComponent(mix(i % 2 == 0 ? 0x7FE8FF : 0x0C2F66, 1f), 120));
            float y = py - r * 0.75f + i * r * 0.27f;
            c.drawOval(px - r * 1.2f, y, px + r * 1.2f, y + r * 0.13f, p);
        }
        p.setColor(ColorUtils.setAlphaComponent(look.page, 150)); // the night side
        path.reset();
        path.addCircle(px, py, r * 1.02f, Path.Direction.CW);
        path.addCircle(px - r * 0.42f, py - r * 0.25f, r * 1.12f, Path.Direction.CCW);
        path.setFillType(Path.FillType.EVEN_ODD);
        c.drawPath(path, p);
        path.setFillType(Path.FillType.WINDING);
        c.restore();
        ink(mix(0xE8C08A, 0.95f), 11);
        c.drawArc(ring, 0, 180, false, p);
        ink(mix(0x9A6BE0, 1f), 5);
        c.drawArc(outer, 0, 180, false, p);
        c.restore();
        ink(mix(0x00D1FF, 0.7f), 1.5f); // the flight plan
        p.setPathEffect(new android.graphics.DashPathEffect(new float[] {7 * u, 7 * u}, 0));
        path.reset();
        path.moveTo(-10 * u, h * 0.90f);
        path.cubicTo(w * 0.2f, h * 0.70f, w * 0.05f, h * 0.36f, w * 0.72f, h * 0.24f);
        c.drawPath(path, p);
        c.drawCircle(w * 0.25f, h * 0.22f, 58 * u, p);
        p.setPathEffect(null);
        c.drawCircle(w * 0.25f, h * 0.22f, 34 * u, p);
        c.drawLine(w * 0.25f - 70 * u, h * 0.22f, w * 0.25f + 70 * u, h * 0.22f, p);
        c.drawLine(w * 0.25f, h * 0.22f - 70 * u, w * 0.25f, h * 0.22f + 70 * u, p);
        p.setStyle(Paint.Style.FILL);
        dot(w * 0.25f, h * 0.22f, 15 * u, mix(0xFF7A3D, 1f));
        c.save(); // the rocket at its end
        c.translate(w * 0.75f, h * 0.234f);
        c.rotate(72);
        path.reset();
        path.moveTo(0, -30 * u);
        path.quadTo(13 * u, -10 * u, 9 * u, 14 * u);
        path.lineTo(-9 * u, 14 * u);
        path.quadTo(-13 * u, -10 * u, 0, -30 * u);
        fill(mix(0xE6F4FA, 1f));
        path.reset();
        path.moveTo(-9 * u, 2 * u);
        path.lineTo(-18 * u, 19 * u);
        path.lineTo(18 * u, 19 * u);
        path.lineTo(9 * u, 2 * u);
        path.close();
        fill(mix(0xFF4F3A, 1f));
        dot(0, -7 * u, 4.4f * u, mix(0x0A6FA8, 1f));
        path.reset();
        path.moveTo(-6 * u, 20 * u);
        path.lineTo(0, 46 * u);
        path.lineTo(6 * u, 20 * u);
        path.close();
        fill(mix(0xFFB03A, 1f));
        c.restore();
    }

    /** Northern lights over snowy peaks and a still lake. */
    private void aurora() {
        float lake = h * 0.74f;
        sky(0, lake, look.page, mix(0x0D2350, 0.9f), mix(0x12506A, 0.85f));
        stars(80, 0.04f, 0.5f);
        curtain(h * 0.22f, 150 * u, 0x2BE08C, 0.0f);
        curtain(h * 0.32f, 190 * u, 0x7C4DFF, 1.9f);
        curtain(h * 0.40f, 170 * u, 0x1FD6C0, 3.4f);
        ridge(lake, 190 * u, 62 * u, mix(0x24406E, 1f), true);
        peak(w * 0.30f, lake, 210 * u);
        peak(w * 0.78f, lake, 165 * u);
        peak(w * 0.02f, lake, 130 * u);
        for (float x = 0; x < w; x += 9 * u) {
            pine(x + random.nextFloat() * 6 * u, lake + 4 * u, (26 + 26 * random.nextFloat()) * u, mix(0x071226, 1f));
        }
        shade(0, lake, 0, h, mix(0x1B7F78, 0.85f), mix(0x0A1838, 1f));
        rect(0, lake, w, h);
        for (int i = 0; i < 70; i++) {
            float down = random.nextFloat();
            ink(mix(i % 3 == 0 ? 0x7C4DFF : 0x2BE08C, 0.65f * (1 - down * 0.7f)), 2);
            float x = random.nextFloat() * w;
            c.drawLine(x, lake + 6 * u + down * (h - lake), x + (14 + 40 * random.nextFloat()) * u, lake + 6 * u + down * (h - lake), p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void curtain(float y, float tall, int color, float phase) {
        int light = mix(color, 0.95f);
        float step = Math.max(1, 2 * u);
        for (float x = 0; x < w; x += step) {
            float at = x / w * 6.2832f;
            float foot = y + tall * 0.6f + (float) (Math.sin(at * 0.9f + phase) * 44 + Math.sin(at * 2.3f + phase * 2) * 16) * u;
            float bright = 0.55f + 0.45f * (float) Math.sin(at * 5 + phase * 3) * (float) Math.sin(at * 1.7f + phase);
            float up = tall * (0.75f + 0.35f * (float) Math.sin(at * 3.1f + phase));
            p.setShader(new LinearGradient(0, foot - up, 0, foot, new int[] {clear(light),
                    ColorUtils.setAlphaComponent(light, Math.round(120 * bright)), ColorUtils.setAlphaComponent(light, Math.round(235 * bright)), clear(light)},
                    new float[] {0, 0.55f, 0.9f, 1}, Shader.TileMode.CLAMP));
            p.setColor(0xFF000000);
            c.drawRect(x, foot - up, x + step + 0.5f, foot, p);
        }
        p.setShader(null);
    }

    /** One mountain with a snow cap and a dark side. */
    private void peak(float x, float foot, float tall) {
        float half = tall * 0.92f;
        triangle(x, foot - tall, x + half, foot, x - half, foot, mix(0x2C4C82, 1f));
        triangle(x, foot - tall, x + half, foot, x + half * 0.1f, foot, mix(0x162B55, 1f));
        path.reset();
        path.moveTo(x, foot - tall);
        path.lineTo(x + half * 0.34f, foot - tall * 0.66f);
        path.lineTo(x + half * 0.18f, foot - tall * 0.71f);
        path.lineTo(x + half * 0.06f, foot - tall * 0.60f);
        path.lineTo(x - half * 0.10f, foot - tall * 0.72f);
        path.lineTo(x - half * 0.22f, foot - tall * 0.62f);
        path.lineTo(x - half * 0.36f, foot - tall * 0.64f);
        path.close();
        fill(mix(0xDCEBFF, 1f));
    }

    /** A red gate before a red sun, in falling snow. */
    private void torii() {
        sky(0, h, look.page, mix(0x2A2A32, 1f), mix(0x5A4A54, 0.8f), mix(0x33323A, 1f), mix(0x1C1C22, 1f));
        float cx = w * 0.5f;
        float cy = h * 0.40f;
        glow(cx, cy, 230 * u, mix(0xE02838, 0.8f), 0.5f);
        dot(cx, cy, 132 * u, mix(0xE0202F, 1f));
        ridge(h * 0.58f, 90 * u, 80 * u, mix(0x5C5A66, 0.9f), true);
        ridge(h * 0.66f, 64 * u, 60 * u, mix(0x3E3D47, 1f), true);
        int mist = mix(0xB9B4BE, 0.5f);
        shade(0, h * 0.56f, 0, h * 0.74f, clear(mist), mist);
        rect(0, h * 0.56f, w, h * 0.74f);
        shade(0, h * 0.74f, 0, h, mist, mix(0x4A4953, 0.9f));
        rect(0, h * 0.74f, w, h);
        int red = mix(0xB3121F, 1f);
        int dark = mix(0x17090B, 1f);
        float foot = h * 0.86f;
        float top = h * 0.52f;
        p.setColor(red);
        for (int side = -1; side <= 1; side += 2) {
            path.reset();
            path.moveTo(cx + side * 96 * u, top);
            path.lineTo(cx + side * 114 * u, top);
            path.lineTo(cx + side * 128 * u, foot);
            path.lineTo(cx + side * 104 * u, foot);
            path.close();
            fill(red);
            p.setColor(dark);
            rect(cx + side * 116 * u - 16 * u, foot - 22 * u, cx + side * 116 * u + 16 * u, foot + 2 * u);
        }
        p.setColor(red);
        rect(cx - 138 * u, top + 52 * u, cx + 138 * u, top + 68 * u);
        rect(cx - 12 * u, top, cx + 12 * u, top + 56 * u);
        path.reset(); // the curved lintel
        path.moveTo(cx - 172 * u, top - 34 * u);
        path.quadTo(cx, top - 8 * u, cx + 172 * u, top - 34 * u);
        path.lineTo(cx + 160 * u, top + 4 * u);
        path.quadTo(cx, top + 16 * u, cx - 160 * u, top + 4 * u);
        path.close();
        fill(red);
        path.reset();
        path.moveTo(cx - 180 * u, top - 46 * u);
        path.quadTo(cx, top - 18 * u, cx + 180 * u, top - 46 * u);
        path.lineTo(cx + 174 * u, top - 28 * u);
        path.quadTo(cx, top - 2 * u, cx - 174 * u, top - 28 * u);
        path.close();
        fill(dark);
        branch(w + 6 * u, h * 0.10f, 78 * u, 158, 6, dark, 0);
        branch(-6 * u, h * 0.70f, 52 * u, -40, 5, dark, 0);
    }

    /** A bare branch; {@code flower} blooms on its twigs unless 0. */
    private void branch(float x, float y, float len, float angle, int depth, int color, int flower) {
        float ex = x + (float) Math.cos(Math.toRadians(angle)) * len;
        float ey = y + (float) Math.sin(Math.toRadians(angle)) * len;
        ink(color, 0.8f + depth * depth * 0.28f);
        c.drawLine(x, y, ex, ey, p);
        p.setStyle(Paint.Style.FILL);
        if (depth > 0) {
            branch(ex, ey, len * 0.80f, angle - 8 + random.nextInt(26) - 13, depth - 1, color, flower);
            branch(ex, ey, len * 0.58f, angle + (random.nextBoolean() ? 38 : -42), depth - 1, color, flower);
        }
        if (flower != 0 && depth < 4) {
            for (int i = 0; i < 2; i++) {
                bloom(ex + (random.nextFloat() - 0.5f) * 26 * u, ey + (random.nextFloat() - 0.5f) * 26 * u,
                        (5 + 5 * random.nextFloat()) * u, mix(flower, 0.55f + 0.45f * random.nextFloat()));
            }
        }
    }

    private void bloom(float x, float y, float r, int color) {
        p.setColor(color);
        for (int i = 0; i < 5; i++) {
            double a = i * Math.PI * 2 / 5 + r;
            c.drawCircle(x + (float) Math.cos(a) * r * 0.62f, y + (float) Math.sin(a) * r * 0.62f, r * 0.52f, p);
        }
        dot(x, y, r * 0.28f, mix(0xC02A55, 0.9f));
    }

    /** The curtains open, the projector on, and the back of the stalls. */
    private void cinema() {
        sky(0, h, look.page, mix(0x3A0A10, 1f), mix(0x260609, 1f));
        float left = w * 0.17f;
        float top = h * 0.17f;
        float foot = h * 0.60f;
        glow(w / 2, (top + foot) / 2, 280 * u, mix(0xF0C878, 0.8f), 0.6f);
        p.setColor(mix(0x4A2A16, 1f)); // the screen, lit
        rect(left, top, w - left, foot);
        shade(0, top, 0, foot, mix(0xE8B96A, 0.75f), mix(0x8A3A1E, 0.9f));
        rect(left + 6 * u, top + 6 * u, w - left - 6 * u, foot - 6 * u);
        dot(w / 2, (top + foot) / 2, 62 * u, mix(0x5A1A12, 1f));
        ink(mix(0xF3D38C, 1f), 2.2f);
        c.drawCircle(w / 2, (top + foot) / 2, 62 * u, p);
        c.drawCircle(w / 2, (top + foot) / 2, 74 * u, p);
        c.drawLine(left + 6 * u, (top + foot) / 2, w - left - 6 * u, (top + foot) / 2, p);
        c.drawLine(w / 2, top + 6 * u, w / 2, foot - 6 * u, p);
        p.setStyle(Paint.Style.FILL);
        triangle(w / 2 - 17 * u, (top + foot) / 2 - 27 * u, w / 2 - 17 * u, (top + foot) / 2 + 27 * u, w / 2 + 31 * u, (top + foot) / 2, mix(0xF3D38C, 1f));
        for (int side = -1; side <= 1; side += 2) { // the curtains' folds
            for (int i = 0; i < 6; i++) {
                float x0 = side < 0 ? i * 17 * u : w - i * 17 * u;
                float x1 = x0 - side * 17 * u;
                float swing = -side * (18 - i * 5) * u;
                path.reset();
                path.moveTo(x0, 0);
                path.lineTo(x1, 0);
                path.quadTo(x1 + swing, h * 0.35f, x1 - swing * 0.6f, h * 0.68f);
                path.lineTo(x0 - swing * 0.6f, h * 0.68f);
                path.quadTo(x0 + swing, h * 0.35f, x0, 0);
                p.setShader(new LinearGradient(x0, 0, x1, 0, new int[] {mix(0x4A060C, 1f), mix(0xC4182A, 1f), mix(0x5A0810, 1f)}, null, Shader.TileMode.MIRROR));
                p.setColor(0xFF000000);
                c.drawPath(path, p);
                p.setShader(null);
            }
        }
        for (int i = 0; i < 9; i++) { // the pelmet's swags
            float x = (i + 0.5f) * w / 9;
            p.setShader(new RadialGradient(x, h * 0.05f, 58 * u, mix(0xD02034, 1f), mix(0x5A0810, 1f), Shader.TileMode.CLAMP));
            p.setColor(0xFF000000);
            c.drawOval(x - w / 14, h * 0.02f, x + w / 14, h * 0.125f, p);
            p.setShader(null);
            ink(mix(0xE8B04B, 1f), 2.6f);
            c.drawArc(new RectF(x - w / 14, h * 0.02f, x + w / 14, h * 0.125f), 20, 140, false, p);
            p.setStyle(Paint.Style.FILL);
        }
        p.setColor(mix(0x2A1008, 1f)); // the stage
        rect(0, h * 0.66f, w, h * 0.70f);
        p.setColor(mix(0xE8B04B, 0.9f));
        rect(0, h * 0.66f, w, h * 0.664f);
        for (int row = 0; row < 4; row++) {
            float size = (34 + row * 10) * u;
            int seat = mix(row % 2 == 0 ? 0x7A101C : 0x5C0A14, 1f);
            for (float x = row % 2 == 0 ? -size * 0.2f : -size * 0.8f; x < w; x += size * 1.16f) {
                float y = h * (0.71f + 0.068f * row);
                p.setColor(seat);
                c.drawRoundRect(x, y, x + size, y + size * 1.9f, size * 0.34f, size * 0.34f, p);
                ink(mix(0xD9323F, 0.8f), 1.8f);
                c.drawArc(new RectF(x + 2 * u, y + 2 * u, x + size - 2 * u, y + size), 200, 140, false, p);
                p.setStyle(Paint.Style.FILL);
            }
        }
    }

    // ---- the pictures: light ----

    /** Mount Fuji across the water, through cherry blossom. */
    private void blossom() {
        float shore = h * 0.68f;
        sky(0, shore, look.page, mix(0xFFC2D4, 0.9f), mix(0xFFD9B8, 0.9f));
        dot(w * 0.30f, h * 0.30f, 58 * u, mix(0xFF6F7D, 0.85f));
        ridge(shore, 60 * u, 90 * u, mix(0xC7B6DE, 0.9f), false);
        float x = w * 0.60f;
        float top = h * 0.40f;
        path.reset();
        path.moveTo(x - 24 * u, top);
        path.lineTo(x + 24 * u, top);
        path.quadTo(x + 70 * u, shore - 70 * u, x + 260 * u, shore);
        path.lineTo(x - 260 * u, shore);
        path.quadTo(x - 70 * u, shore - 70 * u, x - 24 * u, top);
        shade(0, top, 0, shore, mix(0x6F7FC4, 0.95f), mix(0xC9A7D8, 0.9f));
        c.drawPath(path, p);
        p.setShader(null);
        c.save();
        c.clipPath(path);
        path.reset();
        path.moveTo(x - 90 * u, top - 4 * u);
        path.lineTo(x + 90 * u, top - 4 * u);
        path.lineTo(x + 70 * u, top + 62 * u);
        for (int i = 0; i < 8; i++) {
            path.lineTo(x + (56 - i * 17) * u, top + (i % 2 == 0 ? 40 : 74) * u);
        }
        path.close();
        fill(mix(0xFFFFFF, 1f));
        c.restore();
        for (int i = 0; i < 5; i++) {
            cloud(w * (0.05f + 0.24f * i), shore - (14 + 22 * (i % 2)) * u, 26 * u, mix(0xFFFFFF, 1f));
        }
        shade(0, shore, 0, h, mix(0xAFCFEA, 0.95f), mix(0xFFD3DF, 0.95f));
        rect(0, shore, w, h);
        for (int i = 0; i < 60; i++) {
            ink(i % 3 == 0 ? mix(0xFF9DB5, 0.9f) : mix(0xFFFFFF, 1f), 2.2f);
            float lx = random.nextFloat() * w;
            float y = shore + 8 * u + random.nextFloat() * (h - shore);
            c.drawLine(lx, y, lx + (12 + 40 * random.nextFloat()) * u, y, p);
        }
        int bark = mix(0x7A4A48, 0.9f);
        branch(w + 8 * u, h * 0.13f, 76 * u, 160, 6, bark, 0xFF7FA6);
        branch(-8 * u, h * 0.53f, 58 * u, -12, 5, bark, 0xFF7FA6);
        branch(w + 8 * u, h * 0.84f, 60 * u, 196, 5, bark, 0xFF6F9A);
    }

    /** A page of a comic: speed lines, halftone, a burst and a rumble. */
    private void manga() {
        float cx = w * 0.62f;
        float cy = h * 0.33f;
        for (int i = 0; i < 150; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            float from = (120 + 70 * random.nextFloat()) * u;
            float spread = 0.004f + 0.012f * random.nextFloat();
            path.reset();
            path.moveTo(cx + (float) Math.cos(a) * from, cy + (float) Math.sin(a) * from);
            path.lineTo(cx + (float) Math.cos(a - spread) * h, cy + (float) Math.sin(a - spread) * h);
            path.lineTo(cx + (float) Math.cos(a + spread) * h, cy + (float) Math.sin(a + spread) * h);
            path.close();
            fill(mix(0x000000, 0.55f));
        }
        burst(cx, cy, 108 * u, 74 * u, 18, mix(0x111111, 1f));
        burst(cx, cy, 98 * u, 68 * u, 18, mix(0xF2303F, 1f));
        burst(cx, cy, 66 * u, 44 * u, 14, mix(0xFFD23F, 1f));
        p.setColor(look.page); // the second panel, cut on the slant
        path.reset();
        path.moveTo(0, h * 0.60f);
        path.lineTo(w, h * 0.53f);
        path.lineTo(w, h);
        path.lineTo(0, h);
        path.close();
        fill(look.page);
        c.save();
        path.reset();
        path.moveTo(12 * u, h * 0.625f);
        path.lineTo(w - 12 * u, h * 0.56f);
        path.lineTo(w - 12 * u, h * 0.95f);
        path.lineTo(12 * u, h * 0.95f);
        path.close();
        c.clipPath(path);
        float gap = 9 * u;
        for (int row = 0; row * gap < h * 0.42f; row++) { // halftone, heavier towards the foot
            float y = h * 0.95f - row * gap;
            float r = gap * 0.66f * (1 - row * gap / (h * 0.42f));
            for (float x = row % 2 == 0 ? 0 : gap / 2; x < w; x += gap) {
                dot(x, y, r, mix(0x3A3A3A, 0.8f));
            }
        }
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(88 * u);
        String rumble = "\u30B4\u30B4\u30B4";
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < 3; i++) {
                c.save();
                c.translate(w * (0.10f + 0.27f * i), h * (0.775f - 0.022f * i));
                c.rotate(-12 + i * 5);
                p.setStyle(pass == 0 ? Paint.Style.STROKE : Paint.Style.FILL);
                p.setStrokeWidth(9 * u);
                p.setColor(pass == 0 ? look.page : mix(0x111111, 1f));
                c.drawText(rumble, i, i + 1, 0, 0, p);
                c.restore();
            }
        }
        c.restore();
        ink(mix(0x000000, 1f), 5);
        c.drawPath(path, p);
        c.drawLine(0, h * 0.60f, w, h * 0.53f, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void burst(float x, float y, float out, float in, int points, int color) {
        path.reset();
        for (int i = 0; i < points * 2; i++) {
            double a = Math.PI * i / points;
            float r = i % 2 == 0 ? out * (0.86f + 0.28f * random.nextFloat()) : in;
            if (i == 0) path.moveTo(x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r);
            else path.lineTo(x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r);
        }
        path.close();
        fill(color);
    }

    /** Sweets: a rainbow, lollipops, hearts and sprinkles on candy hills. */
    private void candy() {
        sky(0, h, look.page, mix(0xFFC1DE, 1f), mix(0xD9C7FF, 1f), mix(0xBFE9FF, 1f));
        int[] bow = {0xFF6F91, 0xFFA45C, 0xFFE066, 0x7FE0A0, 0x6FC3FF, 0xB48CFF};
        for (int i = 0; i < bow.length; i++) {
            ink(mix(bow[i], 0.85f), 15.5f);
            float r = (210 - i * 15) * u;
            c.drawArc(new RectF(w * 0.5f - r, h * 0.42f - r, w * 0.5f + r, h * 0.42f + r), 180, 180, false, p);
        }
        p.setStyle(Paint.Style.FILL);
        for (int side = 0; side < 2; side++) {
            cloud(side == 0 ? w * 0.10f : w * 0.90f, h * 0.43f, 38 * u, mix(0xFFFFFF, 1f));
        }
        for (int i = 0; i < 70; i++) {
            ink(mix(bow[random.nextInt(6)], 0.95f), 4.4f);
            float x = random.nextFloat() * w;
            float y = h * (0.05f + 0.66f * random.nextFloat());
            double a = random.nextDouble() * Math.PI;
            c.drawLine(x, y, x + (float) Math.cos(a) * 9 * u, y + (float) Math.sin(a) * 9 * u, p);
        }
        p.setStyle(Paint.Style.FILL);
        heart(w * 0.22f, h * 0.55f, 26 * u, mix(0xFF4F8B, 0.9f), -14);
        heart(w * 0.80f, h * 0.52f, 19 * u, mix(0xB05CFF, 0.8f), 16);
        heart(w * 0.52f, h * 0.20f, 15 * u, mix(0xFF4F8B, 0.8f), 8);
        ridge(h * 0.80f, 40 * u, 80 * u, mix(0xFF9CC6, 1f), false);
        lolly(w * 0.24f, h * 0.70f, 50 * u, 0xFF4F8B);
        lolly(w * 0.76f, h * 0.67f, 62 * u, 0x8F6BFF);
        lolly(w * 0.51f, h * 0.76f, 36 * u, 0x2FB9A0);
        ridge(h * 0.91f, 26 * u, 60 * u, mix(0xFF7FB3, 1f), false);
        for (int i = 0; i < 40; i++) {
            ink(i % 2 == 0 ? mix(0xFFFFFF, 1f) : mix(0xFFE066, 1f), 4);
            float x = random.nextFloat() * w;
            float y = h * (0.92f + 0.07f * random.nextFloat());
            c.drawLine(x, y, x + 7 * u, y + (random.nextFloat() - 0.5f) * 10 * u, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void lolly(float x, float y, float r, int color) {
        ink(mix(0xFFFFFF, 1f), 7);
        c.drawLine(x, y + r, x, y + r + h * 0.16f, p);
        p.setStyle(Paint.Style.FILL);
        dot(x, y, r, mix(0xFFFFFF, 1f));
        ink(mix(color, 0.95f), 7);
        path.reset();
        for (int i = 0; i <= 90; i++) {
            float at = i / 90f;
            double a = at * Math.PI * 6;
            float px = x + (float) Math.cos(a) * r * 0.92f * at;
            float py = y + (float) Math.sin(a) * r * 0.92f * at;
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void heart(float x, float y, float s, int color, float turn) {
        c.save();
        c.rotate(turn, x, y);
        path.reset();
        path.moveTo(x, y + s);
        path.cubicTo(x - s * 1.7f, y - s * 0.1f, x - s * 0.8f, y - s * 1.3f, x, y - s * 0.4f);
        path.cubicTo(x + s * 0.8f, y - s * 1.3f, x + s * 1.7f, y - s * 0.1f, x, y + s);
        fill(color);
        c.restore();
    }

    /** Balloons among the clouds, over green hills. */
    private void clouds() {
        sky(0, h, look.page, mix(0x9BD3FF, 0.95f), mix(0xCDEBFF, 1f), mix(0xFFF0C9, 1f));
        glow(w * 0.84f, h * 0.15f, 150 * u, mix(0xFFE27A, 1f), 0.9f);
        dot(w * 0.84f, h * 0.15f, 36 * u, mix(0xFFD23F, 1f));
        float[][] puffs = {{0.18f, 0.18f, 34}, {0.62f, 0.27f, 28}, {0.95f, 0.38f, 36}, {0.10f, 0.45f, 30}, {0.48f, 0.56f, 40}, {0.90f, 0.66f, 32}, {0.14f, 0.70f, 36}};
        for (float[] puff : puffs) {
            cloud(w * puff[0], h * puff[1] + 5 * u, puff[2] * u, mix(0xA9D3F2, 0.9f));
            cloud(w * puff[0], h * puff[1], puff[2] * u, mix(0xFFFFFF, 1f));
        }
        balloon(w * 0.30f, h * 0.34f, 56 * u, 0xF2513D, 0xFFC93C);
        balloon(w * 0.75f, h * 0.49f, 42 * u, 0x2F7FE0, 0xFFFFFF);
        balloon(w * 0.42f, h * 0.68f, 27 * u, 0x8A4FD0, 0xFF8FB0);
        ink(mix(0x3A5470, 0.9f), 2.4f);
        for (int i = 0; i < 7; i++) {
            float x = w * 0.50f + (i % 4) * 27 * u;
            float y = h * 0.13f + (i * 13 % 34) * u;
            path.reset();
            path.moveTo(x - 9 * u, y - 4 * u);
            path.quadTo(x - 3 * u, y - 7 * u, x, y);
            path.quadTo(x + 3 * u, y - 7 * u, x + 9 * u, y - 4 * u);
            c.drawPath(path, p);
        }
        ridge(h * 0.84f, 46 * u, 100 * u, mix(0x9ED9A0, 1f), false);
        for (int i = 0; i < 12; i++) {
            float x = random.nextFloat() * w;
            pine(x, h * 0.88f, (26 + 20 * random.nextFloat()) * u, mix(0x3F9A5C, 0.95f));
        }
        ridge(h * 0.91f, 30 * u, 80 * u, mix(0x6CC47E, 1f), false);
    }

    private void balloon(float x, float y, float r, int color, int other) {
        path.reset();
        path.moveTo(x - r * 0.24f, y + r * 1.32f);
        path.cubicTo(x - r * 0.6f, y + r * 0.8f, x - r, y + r * 0.5f, x - r, y);
        path.arcTo(new RectF(x - r, y - r, x + r, y + r), 180, 180);
        path.cubicTo(x + r, y + r * 0.5f, x + r * 0.6f, y + r * 0.8f, x + r * 0.24f, y + r * 1.32f);
        path.close();
        fill(mix(color, 1f));
        c.save();
        c.clipPath(path);
        p.setColor(mix(other, 1f));
        c.drawOval(x - r * 0.62f, y - r * 1.02f, x + r * 0.62f, y + r * 1.6f, p);
        p.setColor(mix(color, 1f));
        c.drawOval(x - r * 0.24f, y - r * 1.02f, x + r * 0.24f, y + r * 1.6f, p);
        c.restore();
        int basket = mix(0x8A5A2B, 1f);
        ink(basket, 1.3f);
        c.drawLine(x - r * 0.22f, y + r * 1.32f, x - r * 0.17f, y + r * 1.62f, p);
        c.drawLine(x + r * 0.22f, y + r * 1.32f, x + r * 0.17f, y + r * 1.62f, p);
        p.setStyle(Paint.Style.FILL);
        c.drawRoundRect(x - r * 0.2f, y + r * 1.6f, x + r * 0.2f, y + r * 1.9f, 2 * u, 2 * u, p);
    }

    /** Circles, bars and triangles in the three colours, as on a 1923 poster. */
    private void bauhaus() {
        int red = mix(0xE23A2E, 1f);
        int blue = mix(0x2456C8, 1f);
        int yellow = mix(0xF5BE2B, 1f);
        int black = mix(0x161616, 1f);
        float g = w / 4;
        dot(w * 0.70f, h * 0.24f, g * 1.12f, red);
        p.setColor(yellow);
        c.drawArc(new RectF(-g, h * 0.24f - g, g, h * 0.24f + g), -90, 180, true, p);
        p.setColor(black);
        for (int i = 0; i < 6; i++) {
            rect(g * 0.3f + i * g * 0.19f, h * 0.40f, g * 0.3f + i * g * 0.19f + g * 0.09f, h * 0.40f + g * 1.2f);
        }
        ink(black, 5);
        c.drawLine(0, h * 0.62f, w, h * 0.33f, p);
        p.setStyle(Paint.Style.FILL);
        triangle(w, h * 0.44f, w, h * 0.44f + g * 2.1f, w - g * 2.1f, h * 0.44f + g * 2.1f, blue);
        p.setColor(yellow);
        rect(0, h * 0.60f, g * 1.5f, h * 0.60f + g * 0.42f);
        dot(g * 0.95f, h * 0.76f, g * 0.86f, black);
        dot(g * 0.95f, h * 0.76f, g * 0.56f, look.page);
        dot(g * 0.95f, h * 0.76f, g * 0.28f, red);
        p.setColor(red);
        c.drawArc(new RectF(w - g * 2, h * 0.82f - g, w, h * 0.82f + g), 180, 180, true, p);
        p.setColor(yellow);
        c.drawArc(new RectF(w - g * 2, h * 0.82f - g, w, h * 0.82f + g), 0, 90, true, p);
        for (int y = 0; y < 5; y++) {
            for (int x = 0; x < 5; x++) {
                dot(g * 0.35f + x * g * 0.24f, h * 0.90f + y * g * 0.2f, g * 0.045f, blue);
            }
        }
        p.setColor(blue);
        rect(w * 0.44f, h * 0.90f, w, h * 0.90f + g * 0.24f);
    }

    /** A notebook page someone has been doodling on. */
    private void notebook() {
        ink(mix(0x5B8FC9, 0.5f), 1.2f);
        for (float y = h * 0.07f; y < h; y += 27 * u) {
            c.drawLine(0, y, w, y, p);
        }
        ink(mix(0xD8394A, 0.7f), 1.8f);
        c.drawLine(46 * u, 0, 46 * u, h, p);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 5; i++) {
            dot(21 * u, h * (0.12f + 0.19f * i), 9 * u, mix(0x8A7A60, 0.55f));
            dot(22 * u, h * (0.12f + 0.19f * i) + 1.6f * u, 7.6f * u, mix(0xFFFFFF, 0.8f));
        }
        int coffee = mix(0x9A6A3A, 0.55f); // where the cup stood
        ink(coffee, 8);
        c.drawArc(new RectF(w * 0.62f, h * 0.26f, w * 0.62f + 150 * u, h * 0.26f + 150 * u), 20, 292, false, p);
        ink(coffee, 2);
        c.drawCircle(w * 0.62f + 78 * u, h * 0.26f + 77 * u, 66 * u, p);
        int pen = mix(0x24468F, 0.95f);
        int crayon = mix(0xE2572B, 1f);
        ink(pen, 2.6f);
        c.drawCircle(w * 0.34f, h * 0.22f, 34 * u, p); // a planet
        c.save();
        c.rotate(-18, w * 0.34f, h * 0.22f);
        c.drawOval(w * 0.34f - 60 * u, h * 0.22f - 12 * u, w * 0.34f + 60 * u, h * 0.22f + 12 * u, p);
        c.restore();
        ink(crayon, 3.4f);
        star(w * 0.72f, h * 0.16f, 25 * u);
        star(w * 0.24f, h * 0.35f, 15 * u);
        ink(pen, 2.6f); // a cat
        float x = w * 0.33f;
        float y = h * 0.54f;
        c.drawArc(new RectF(x - 42 * u, y - 36 * u, x + 42 * u, y + 40 * u), -48, 276, false, p);
        path.reset();
        path.moveTo(x - 29 * u, y - 25 * u);
        path.lineTo(x - 36 * u, y - 62 * u);
        path.lineTo(x - 9 * u, y - 36 * u);
        path.lineTo(x + 9 * u, y - 36 * u);
        path.lineTo(x + 36 * u, y - 62 * u);
        path.lineTo(x + 29 * u, y - 25 * u);
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 3; i++) {
                path.moveTo(x + side * 22 * u, y + (6 + i * 5) * u);
                path.lineTo(x + side * 60 * u, y + (i * 12 - 2) * u);
            }
            path.addCircle(x + side * 15 * u, y - 6 * u, 3.4f * u, Path.Direction.CW);
        }
        path.moveTo(x - 9 * u, y + 13 * u);
        path.quadTo(x - 4 * u, y + 20 * u, x, y + 11 * u);
        path.quadTo(x + 4 * u, y + 20 * u, x + 9 * u, y + 13 * u);
        c.drawPath(path, p);
        ink(crayon, 3); // a rocket, off somewhere
        c.save();
        c.translate(w * 0.76f, h * 0.60f);
        c.rotate(30);
        path.reset();
        path.moveTo(0, -48 * u);
        path.quadTo(24 * u, -12 * u, 15 * u, 26 * u);
        path.lineTo(-15 * u, 26 * u);
        path.quadTo(-24 * u, -12 * u, 0, -48 * u);
        path.moveTo(-17 * u, 4 * u);
        path.lineTo(-32 * u, 32 * u);
        path.lineTo(-15 * u, 26 * u);
        path.moveTo(17 * u, 4 * u);
        path.lineTo(32 * u, 32 * u);
        path.lineTo(15 * u, 26 * u);
        path.addCircle(0, -10 * u, 7 * u, Path.Direction.CW);
        for (int i = -1; i <= 1; i++) {
            path.moveTo(i * 8 * u, 34 * u);
            path.lineTo(i * 11 * u, (58 - Math.abs(i) * 10) * u);
        }
        c.drawPath(path, p);
        c.restore();
        ink(pen, 2.6f); // waves, and noughts and crosses
        for (int row = 0; row < 3; row++) {
            path.reset();
            path.moveTo(w * 0.60f, h * 0.80f + row * 15 * u);
            for (int i = 0; i < 5; i++) {
                path.rQuadTo(7 * u, -13 * u, 14 * u, 0);
                path.rQuadTo(7 * u, 9 * u, 14 * u, 0);
            }
            c.drawPath(path, p);
        }
        float s = 26 * u;
        x = w * 0.20f;
        y = h * 0.74f;
        for (int i = 1; i < 3; i++) {
            c.drawLine(x + i * s, y, x + i * s, y + 3 * s, p);
            c.drawLine(x, y + i * s, x + 3 * s, y + i * s, p);
        }
        ink(crayon, 3);
        for (int i = 0; i < 3; i++) {
            c.drawCircle(x + (i + 0.5f) * s, y + (i + 0.5f) * s, 8 * u, p);
        }
        ink(pen, 2.8f);
        for (int[] at : new int[][] {{2, 0}, {0, 2}}) {
            float mx = x + (at[0] + 0.5f) * s;
            float my = y + (at[1] + 0.5f) * s;
            c.drawLine(mx - 7 * u, my - 7 * u, mx + 7 * u, my + 7 * u, p);
            c.drawLine(mx + 7 * u, my - 7 * u, mx - 7 * u, my + 7 * u, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void star(float x, float y, float r) {
        path.reset();
        for (int i = 0; i <= 5; i++) {
            double a = -Math.PI / 2 + i * Math.PI * 4 / 5;
            if (i == 0) path.moveTo(x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r);
            else path.lineTo(x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r);
        }
        c.drawPath(path, p);
    }

    // ---- the brushes ----

    /**
     * {@code amount} of {@code color} over the page, less of it when the theme's text couldn't be read
     * on that much. So any two of these blend into something readable too.
     */
    private int mix(int color, float amount) {
        int mixed = /* blending rounds the alpha */ ColorUtils.blendARGB(look.page, color | 0xFF000000, amount) | 0xFF000000;
        for (int i = 0; i < 20 && ColorUtils.calculateContrast(look.text, mixed) < 5; i++) {
            amount *= 0.9f;
            mixed = ColorUtils.blendARGB(look.page, color | 0xFF000000, amount) | 0xFF000000;
        }
        return mixed;
    }

    private static int clear(int color) {
        return color & 0xFFFFFF;
    }

    private void sky(float top, float foot, int... colors) {
        p.setShader(new LinearGradient(0, top, 0, foot, colors, null, Shader.TileMode.CLAMP));
        p.setColor(0xFF000000); // a shader takes the paint's alpha
        c.drawRect(0, top, w, foot, p);
        p.setShader(null);
    }

    /** Fills what is drawn next, once by {@link #rect}, with a gradient between two points. */
    private void shade(float x0, float y0, float x1, float y1, int from, int to) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        p.setShader(new LinearGradient(x0, y0, x1, y1, from, to, Shader.TileMode.CLAMP));
    }

    private void rect(float left, float top, float right, float bottom) {
        c.drawRect(left, top, right, bottom, p);
        p.setShader(null);
    }

    private void glow(float x, float y, float r, int color, float strength) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        p.setShader(new RadialGradient(x, y, r, ColorUtils.setAlphaComponent(color, Math.round(255 * strength)), clear(color),
                Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
    }

    private void dot(float x, float y, float r, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(color);
        if (r > 0) {
            c.drawCircle(x, y, r, p);
        }
    }

    /** Lines from here on, {@code wide} units. */
    private void ink(int color, float wide) {
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(wide * u);
        p.setColor(color);
    }

    private void fill(int color) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawPath(path, p);
    }

    private void triangle(float x0, float y0, float x1, float y1, float x2, float y2, int color) {
        path.reset();
        path.moveTo(x0, y0);
        path.lineTo(x1, y1);
        path.lineTo(x2, y2);
        path.close();
        fill(color);
    }

    private void stars(int count, float top, float foot) {
        for (int i = 0; i < count; i++) {
            dot(random.nextFloat() * w, h * (top + (foot - top) * random.nextFloat()), (0.6f + 1.1f * random.nextFloat()) * u,
                    ColorUtils.blendARGB(look.page, look.text, 0.3f + 0.5f * random.nextFloat()));
        }
    }

    /** Hills up to {@code tall} above {@code foot}, down to the page's end; sharp peaks or round ones. */
    private void ridge(float foot, float tall, float step, int color, boolean sharp) {
        path.reset();
        path.moveTo(-step, h);
        float y = foot - tall * random.nextFloat();
        path.lineTo(-step, y);
        for (float x = -step; x < w + step; x += step) {
            float next = foot - tall * random.nextFloat();
            if (sharp) path.lineTo(x + step, next);
            else path.cubicTo(x + step / 2, y, x + step / 2, next, x + step, next);
            y = next;
        }
        path.lineTo(w + step, h);
        path.close();
        fill(color);
    }

    private void cloud(float x, float y, float r, int color) {
        dot(x, y - r * 0.35f, r, color);
        dot(x - r * 1.05f, y, r * 0.68f, color);
        dot(x + r * 1.05f, y, r * 0.74f, color);
        c.drawRoundRect(x - r * 1.9f, y, x + r * 2.0f, y + r * 0.72f, r * 0.36f, r * 0.36f, p);
    }
}
