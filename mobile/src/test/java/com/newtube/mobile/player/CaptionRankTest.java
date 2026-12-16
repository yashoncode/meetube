package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** #596: own captions before auto-generated before a translation. */
public class CaptionRankTest {
    @Test
    public void ranksOwnThenAutoThenTranslation() {
        assertEquals(0, Media3TrackAdapter.captionRank(".en", "en", "English"));
        assertEquals(0, Media3TrackAdapter.captionRank(".en.nP7-2PuUl7o", "en", "English"));
        assertEquals(1, Media3TrackAdapter.captionRank("a.en", "en", "English (auto-generated)"));
        assertEquals(2, Media3TrackAdapter.captionRank(".de", "en", "English"));
        assertEquals(0, Media3TrackAdapter.captionRank("3", null, "English"));
        assertEquals(1, Media3TrackAdapter.captionRank("3", null, "English (auto-generated)*"));
    }
}
