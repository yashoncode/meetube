package com.newtube.mobile.player;

/**
 * MEETUBE(skip silence): whether the skip-silence setting applies to the video being played.
 * Regular on-demand videos only; live streams, Shorts (flagged or at most 61 s), MeeTune songs and
 * videos with VoiceOver playing are left alone. See docs/superpowers/specs/2026-12-27-skip-silence-design.md.
 */
public final class SkipSilence {
    private static final long SHORTS_DURATION_MAX_MS = 61_000L;

    private SkipSilence() {
    }

    public static boolean eligible(boolean enabled, boolean live, boolean shorts, boolean music,
                                   boolean voiceOver, long durationMs) {
        if (!enabled || live || shorts || music || voiceOver) return false;
        return durationMs <= 0 || durationMs > SHORTS_DURATION_MAX_MS; // unknown duration, or longer than a Short
    }
}
