package com.newtube.mobile.player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The caption lines to draw. Auto-generated captions roll: each cue repeats the line before it, so
 * what was already shown is taken out. Any other track is drawn as written (issue #779): the
 * cleanup blanked a line said twice, and one that ends in a line break.
 */
final class CaptionLines {
    private boolean mRolling = true;
    private String mShown;
    private List<String> mLastCues = Collections.emptyList();
    private List<String> mLastLines = Collections.emptyList();
    private final List<String> mStack = new ArrayList<>();
    private List<String> mSaid = Collections.emptyList();

    /** Another track, or a seek: nothing on screen to compare with. */
    void reset(boolean rolling) {
        mRolling = rolling;
        mShown = null;
        mLastCues = Collections.emptyList();
        mLastLines = Collections.emptyList();
    }

    List<String> lines(List<String> cues) {
        if (cues.isEmpty()) {
            return Collections.emptyList();
        }
        if (mRolling && cues.equals(mLastCues)) {
            return mLastLines; // the same cues again, not a repeat to take out
        }
        List<String> lines = new ArrayList<>();
        for (String cue : cues) {
            String line = mRolling ? roll(cue) : cue.trim();
            if (!line.isEmpty()) {
                lines.add(line);
            }
        }
        mLastCues = new ArrayList<>(cues);
        mLastLines = lines;
        return lines;
    }

    /**
     * Issue #806: the lines said so far, up to {@code max}; the next new line then clears them and
     * starts again. A line also in the text before (the same cue again, or one still showing) is
     * not new. One caption with more new lines than {@code max} keeps every word: the rest goes on
     * its last line.
     */
    List<String> stack(String text, int max) {
        List<String> said = new ArrayList<>();
        List<String> fresh = new ArrayList<>();
        for (String part : text.split("\n")) {
            String line = part.trim();
            if (line.isEmpty()) {
                continue;
            }
            said.add(line);
            if (!mSaid.contains(line)) {
                fresh.add(line);
            }
        }
        if (!fresh.isEmpty() && mStack.size() + fresh.size() > max) {
            mStack.clear();
            fresh = said.size() <= max ? said : fresh; // a line still being said stays
            if (fresh.size() > max) {
                String rest = String.join(" ", fresh.subList(max - 1, fresh.size()));
                fresh = new ArrayList<>(fresh.subList(0, max - 1));
                fresh.add(rest);
            }
        }
        mStack.addAll(fresh);
        mSaid = said;
        return new ArrayList<>(mStack);
    }

    boolean hasStack() {
        return !mStack.isEmpty();
    }

    void clearStack() {
        mStack.clear();
        mSaid = Collections.emptyList();
    }

    /** The legacy manager's cleanup, unchanged. */
    private String roll(String cue) {
        if (cue.endsWith("\n") || cue.endsWith(" ")) { // vtt subs format
            mShown = cue;
            return "";
        }
        if (cue.contains("\n")) { // ttml subs format
            String line = mShown != null && cue.contains(mShown) ? cue.replace(mShown, "").replace("\n", "") : cue;
            String[] split = cue.split("\n");
            mShown = split.length == 2 ? split[1] : cue;
            return line;
        }
        mShown = mShown != null ? cue.replace(mShown, "") : cue;
        return mShown;
    }
}
