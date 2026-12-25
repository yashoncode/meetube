package com.newtube.mobile.ui.party;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** MEETUBE(party): the party's sums, apart from the player so a test can run them. */
public final class PartySync {
    /** Further off than this a guest jumps, nearer it catches up by playing a little faster or slower. */
    static final long JUMP_MS = 1000;
    // ponytail: a Bluetooth speaker's own delay isn't known here, so two phones can still sound apart by it.
    private static final long NUDGE_FROM_MS = 120, NUDGE_UNTIL_MS = 40;
    private static final float NUDGE = 0.04f;
    private static final Pattern CODE = Pattern.compile("(?:^|.*/)([A-HJKMNP-Z2-9]{6})/?", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private PartySync() {
    }

    /** The code in what was typed or pasted: the code alone, or text that ends with a party link. Else null. */
    static String code(String text) {
        Matcher m = CODE.matcher(text != null ? text.trim() : "");
        return m.matches() ? m.group(1).toUpperCase(java.util.Locale.ROOT) : null;
    }

    /** Where the host is now, from where it was at {@code atMs} (both by the server's clock). */
    static long target(long positionMs, long atMs, long nowMs, boolean playing, float speed) {
        return playing ? positionMs + Math.round(Math.max(0, nowMs - atMs) * (double) speed) : positionMs;
    }

    /** What the host's speed is multiplied by to close {@code behindMs} (negative: ahead). */
    static float nudge(long behindMs, boolean nudging) {
        if (Math.abs(behindMs) < (nudging ? NUDGE_UNTIL_MS : NUDGE_FROM_MS)) return 1f;
        return behindMs > 0 ? 1f + NUDGE : 1f - NUDGE;
    }

    /** "Chat · 3", or without a number when there is nothing new. */
    public static String counted(String text, int unread) {
        return unread > 0 ? text + " · " + (unread > 99 ? "99+" : unread) : text;
    }

    /** Where the @ of a name being typed at {@code cursor} is, else -1. */
    static int mentionStart(CharSequence text, int cursor) {
        for (int i = cursor - 1; i >= 0 && cursor - i <= 25; i--) { // a name has 24 letters
            if (text.charAt(i) == '\n') return -1;
            if (text.charAt(i) == '@') return i == 0 || Character.isWhitespace(text.charAt(i - 1)) ? i : -1;
        }
        return -1;
    }

    /** Where {@code text} calls one of {@code names} with an @: from and to of each. */
    static List<int[]> mentions(String text, List<String> names) {
        List<int[]> found = new ArrayList<>();
        for (int at = text.indexOf('@'); at >= 0; at = text.indexOf('@', at + 1)) {
            int end = -1;
            for (String name : names) { // the longest: Ann isn't meant by @Ann Lee
                int to = at + 1 + name.length();
                if (!name.isEmpty() && to > end && text.regionMatches(true, at + 1, name, 0, name.length())
                        && (to == text.length() || !Character.isLetterOrDigit(text.charAt(to)))) end = to;
            }
            if (end > 0) found.add(new int[]{at, end});
        }
        return found;
    }
}
