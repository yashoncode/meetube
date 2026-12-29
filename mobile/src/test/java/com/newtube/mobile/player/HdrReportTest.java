package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The diagnostic log names the first thing that kept a video from HDR (issue #727). */
public class HdrReportTest {
    @Test
    public void anHdrStreamNeedsItsColorAndTheSurfaceView() {
        assertEquals("yes", HdrReport.verdict(true, true, true, true, true, true, true));
        assertEquals("no:texture-output", HdrReport.verdict(true, true, false, true, true, true, true));
        assertEquals("no:stream-has-no-hdr-color", HdrReport.verdict(true, false, true, true, true, true, true));
    }

    @Test
    public void anSdrStreamSaysWhatRuledHdrOut() {
        assertEquals("no:screen-reports-no-hdr", HdrReport.verdict(false, false, true, true, false, false, false));
        assertEquals("no:setting-off", HdrReport.verdict(false, false, true, false, true, false, false));
        assertEquals("no:video-has-no-hdr-stream", HdrReport.verdict(false, false, true, true, true, false, false));
        assertEquals("no:decoder-refuses-hdr", HdrReport.verdict(false, false, true, true, true, true, false));
        assertEquals("no:sdr-stream-picked", HdrReport.verdict(false, false, true, true, true, true, true));
    }
}
