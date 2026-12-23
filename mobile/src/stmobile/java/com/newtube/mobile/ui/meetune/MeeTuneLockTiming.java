package com.newtube.mobile.ui.meetune;

/** MEETUNE(lock screen music): when things happen in {@link MeeTuneLockLyrics}, in plain Java. Times are song ms. */
final class MeeTuneLockTiming {
    /** A silence this long between two lines shows the dots. */
    static final long BREAK_MS = 6_000;
    /** The same before the first line. */
    static final long INTRO_MS = 5_000;

    private MeeTuneLockTiming() {
    }

    /** The line sung at ms, -1 before the first. */
    static int lineAt(long[] times, long ms) {
        int low = 0, high = times.length - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (times[mid] <= ms) low = mid + 1;
            else high = mid - 1;
        }
        return high;
    }

    /** How much of a word {start, end, ...} is sung, 0 to 1. */
    static float fill(long[] word, long ms) {
        if (ms < word[0]) return 0;
        if (ms >= word[1]) return 1;
        return (ms - word[0]) / (float) (word[1] - word[0]);
    }

    /** When the last of a line's words ends, -1 without words. */
    static long endOf(long[][] words) {
        long end = -1;
        if (words != null) for (long[] word : words) end = Math.max(end, word[1]);
        return end;
    }

    /** When the instrumental break after a line (-1: the intro) starts, -1 when there is none. An end of -1 is unknown. */
    static long breakStart(long[] times, long[] ends, int line) {
        if (line + 1 >= times.length) return -1;
        if (line < 0) return times[0] >= INTRO_MS ? 0 : -1;
        return ends[line] >= 0 && times[line + 1] - ends[line] >= BREAK_MS ? ends[line] : -1;
    }

    static boolean inBreak(long[] times, long[] ends, int line, long ms) {
        long start = breakStart(times, ends, line);
        return start >= 0 && ms >= start;
    }

    /** How full one of the three dots is, 0 to 1: they fill in turn over the break. */
    static float dotFill(long start, long end, long ms, int dot) {
        if (end <= start) return 1;
        return Math.max(0, Math.min(1, (ms - start) * 3f / (end - start) - dot));
    }

    /** When the picture next changes: ms itself while it is changing, Long.MAX_VALUE for never. words: the line's, or null. */
    static long nextChange(long[] times, long[] ends, long[][] words, int line, long ms) {
        long start = breakStart(times, ends, line);
        if (start >= 0 && ms >= start) return ms;
        long next = line + 1 < times.length ? times[line + 1] : Long.MAX_VALUE;
        if (start >= 0) next = Math.min(next, start);
        if (words != null) {
            for (long[] word : words) {
                if (ms < word[0]) next = Math.min(next, word[0]);
                else if (ms < word[1]) return ms;
            }
        }
        return next;
    }

    /**
     * The song's position between the player's reports. A small error is made up by running a little faster or
     * slower, so the words never step back; a large one is a seek. It learns the speed a slowed song plays at.
     */
    static final class Clock {
        private static final long SEEK_MS = 600;
        private double base;
        private long at;
        private long lastMs;
        private double speed = 1;
        private double run = 1;
        private boolean playing;
        private boolean known;

        boolean isPlaying() {
            return playing;
        }

        long now(long uptime) {
            return (long) (playing ? base + (uptime - at) * run : base);
        }

        /** Real ms until the song has moved on by this much. */
        long until(long songMs) {
            return (long) Math.ceil(songMs / Math.max(0.1, run));
        }

        /** True when the picture must follow at once: a seek, a pause, a start. */
        boolean report(long ms, boolean nowPlaying, long uptime) {
            double shown = playing ? base + (uptime - at) * run : base;
            double off = ms - shown;
            boolean seek = !known || Math.abs(off) >= SEEK_MS;
            boolean changed = seek || nowPlaying != playing;
            if (seek) {
                base = ms;
                run = speed;
            } else if (nowPlaying) {
                long passed = uptime - at;
                if (playing && passed >= 100) {
                    double seen = (ms - lastMs) / (double) passed;
                    if (seen >= 0.25 && seen <= 4) speed += (seen - speed) * 0.2;
                }
                base = shown;
                run = Math.max(0, speed + off / 1000);
            } else {
                changed |= ms > shown;
                base = Math.max(shown, ms);
            }
            at = uptime;
            lastMs = ms;
            playing = nowPlaying;
            known = true;
            return changed;
        }
    }
}
