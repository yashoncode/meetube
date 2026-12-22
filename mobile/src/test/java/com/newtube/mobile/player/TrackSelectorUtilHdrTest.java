package com.newtube.mobile.player;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.TrackSelectorUtil;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** HDR codec identification must work when a source id is not a YouTube itag. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TrackSelectorUtilHdrTest {
    @Test
    public void knownHdrItagIsRecognized() {
        assertTrue(TrackSelectorUtil.isHdrFormat("335", "avc1.640028"));
    }

    @Test
    public void vp9ProfileTwoIsRecognizedWithAnHlsVariantId() {
        assertTrue(TrackSelectorUtil.isHdrFormat("1:", "vp09.02.51.10.01.09.16.09.00"));
    }

    @Test
    public void vp9ProfileTwoIsRecognizedInACombinedCodecList() {
        assertTrue(TrackSelectorUtil.isHdrFormat(null,
                "avc1.640028,vp09.02.51.10.01.09.16.09.00"));
    }

    @Test
    public void av1HdrProfileIsRecognizedEvenWhenTheIdIsPresent() {
        assertTrue(TrackSelectorUtil.isHdrFormat("137",
                "av01.0.12M.10.0.110.09.18.09.0"));
    }

    @Test
    public void legacyVp9HdrAliasIsStillRecognized() {
        assertTrue(TrackSelectorUtil.isHdrFormat(null, "vp9.2"));
    }

    @Test
    public void sdrCodecProfilesAreNotClassifiedAsHdr() {
        assertFalse(TrackSelectorUtil.isHdrFormat("1:", "vp09.00.51.08.01.01.01.00"));
        assertFalse(TrackSelectorUtil.isHdrFormat("137", "avc1.640028"));
        assertFalse(TrackSelectorUtil.isHdrFormat(null, "av01.0.08M.08"));
    }

    @Test
    public void nullInputsAreNotHdr() {
        assertFalse(TrackSelectorUtil.isHdrFormat(null, null));
    }
}
