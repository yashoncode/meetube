package com.newtube.mobile.player;

import static org.junit.Assert.*;

import com.liskovsoft.mediaserviceinterfaces.data.MediaFormat;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;

public class PlaybackAudioFormatsTest {
    private static MediaFormat audio(String language, boolean drc) {
        return (MediaFormat) Proxy.newProxyInstance(MediaFormat.class.getClassLoader(),
                new Class<?>[]{MediaFormat.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getMimeType": return "audio/webm";
                        case "getAudioTrackId": return language + ".0";
                        case "getLanguage": return language;
                        case "isDrc": return drc;
                        default: throw new AssertionError(method);
                    }
                });
    }

    @Test public void localLevelingPrefersNormalButKeepsALanguageWithOnlyDrc() {
        MediaFormat english = audio("en", false);
        MediaFormat hindi = audio("hi", true);
        List<MediaFormat> all = Arrays.asList(audio("en", true), english, hindi);
        MediaItemFormatInfo info = (MediaItemFormatInfo) Proxy.newProxyInstance(
                MediaItemFormatInfo.class.getClassLoader(), new Class<?>[]{MediaItemFormatInfo.class},
                (proxy, method, args) -> {
                    if ("getAdaptiveFormats".equals(method.getName())) return all;
                    throw new AssertionError(method);
                });
        for (boolean stable : new boolean[]{true, false}) {
            List<MediaFormat> result = PlaybackAudioFormats.select(info, stable).getAdaptiveFormats();
            assertEquals(2, result.size());
            assertSame(english, result.get(0));
            assertSame(hindi, result.get(1));
        }
        assertEquals(3, all.size());
    }
}
