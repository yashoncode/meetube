package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Timeline;
import androidx.media3.exoplayer.source.ForwardingTimeline;
import androidx.media3.exoplayer.source.SinglePeriodTimeline;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** A song whose DASH links were refused came back as HLS, and began again at 0. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CarMediaSourceTest {
    @Test
    public void theSongsPeriodKeepsItsNameWhenTheStreamTypeChanges() {
        Timeline hls = new SinglePeriodTimeline(180_000_000, true, false, false, null, new MediaItem.Builder().build());
        Timeline dash = new ForwardingTimeline(hls) {
            @NonNull
            @Override
            public Object getUidOfPeriod(int index) {
                return "dash";
            }

            @Override
            public int getIndexOfPeriod(@NonNull Object uid) {
                return "dash".equals(uid) ? 0 : C.INDEX_UNSET;
            }
        };
        Object playing = new CarMediaSource.SameUids(dash).getUidOfPeriod(0);
        Timeline next = new CarMediaSource.SameUids(hls);

        assertEquals(0, next.getIndexOfPeriod(playing));
        assertEquals(playing, next.getPeriodByUid(playing, new Timeline.Period()).uid);
        assertEquals(C.INDEX_UNSET, next.getIndexOfPeriod("dash"));
    }
}
