package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** #747: the list of UuPoIBXOttw, cut down. The Turkish 1080p has the highest bitrate of all. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class HlsOneVoiceTest {
    private static final String JA = "YT-EXT-XTAGS=\"Cg8KBWFjb250EgZkdWJiZWQKCgoEbGFuZxICamE\",YT-EXT-AUDIO-CONTENT-ID=\"ja.3\",";
    private static final String TR = "YT-EXT-XTAGS=\"Cg8KBWFjb250EgZkdWJiZWQKCgoEbGFuZxICdHI\",YT-EXT-AUDIO-CONTENT-ID=\"tr.3\",";
    private static final String EN = "YT-EXT-XTAGS=\"ChEKBWFjb250EghvcmlnaW5hbAoKCgRsYW5nEgJlbg\",YT-EXT-AUDIO-CONTENT-ID=\"en.4\",";
    private static final List<String> NONE = Collections.emptyList();

    private static String stream(int bandwidth, String voice, String url) {
        return "#EXT-X-STREAM-INF:BANDWIDTH=" + bandwidth + ",CODECS=\"mp4a.40.2,avc1.640028\"," + voice
                + "SUBTITLES=\"vtt\"\n" + url + "\n";
    }

    private static final String HEAD = "#EXTM3U\n#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"vtt\",NAME=\"English\",URI=\"s\"\n";
    private static final String LIST = HEAD
            + stream(1128467, JA, "ja720") + stream(1128663, TR, "tr720") + stream(1128523, EN, "en720")
            + stream(3287809, JA, "ja1080") + stream(3287968, TR, "tr1080") + stream(3287828, EN, "en1080");

    private static String keep(String list, String picked, List<String> preferred) {
        return HlsOneVoice.keepOne(list, picked, preferred, false);
    }

    @Test
    public void everyQualityHasTheSameVoice() {
        String english = HEAD + stream(1128523, EN, "en720") + stream(3287828, EN, "en1080");
        String turkish = HEAD + stream(1128663, TR, "tr720") + stream(3287968, TR, "tr1080");
        assertEquals("the original by default", english, keep(LIST, null, NONE));
        assertEquals("a preferred language it has", turkish, keep(LIST, null, Arrays.asList("de", "tr-TR")));
        assertEquals("none of them: the original", english, keep(LIST, null, Collections.singletonList("de")));
        assertEquals("the listener's pick first", turkish, keep(LIST, "tr (dubbed)", Collections.singletonList("ja")));
    }

    @Test
    public void untaggedStreamsAreTheOriginal() {
        String plain = stream(3287828, "", "plain1080");
        assertEquals(HEAD + plain, keep(HEAD + stream(3287968, TR, "tr1080") + plain, null, NONE));
        assertEquals("nothing to choose from", HEAD + plain, keep(HEAD + plain, null, NONE));
    }
}
