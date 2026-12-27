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
