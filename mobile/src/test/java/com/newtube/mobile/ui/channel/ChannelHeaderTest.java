package com.newtube.mobile.ui.channel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.InputStream;
import java.util.Scanner;

/** MEETUBE(channel header, #10): the fixture is a real MWEB browse header (Vijay Television, 2026-10-19). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class ChannelHeaderTest {
    @Test
    public void readsTheHeader() throws Exception {
        InputStream in = getClass().getClassLoader().getResourceAsStream("channel_header_mweb.json");
        String json = new Scanner(in, "UTF-8").useDelimiter("\\A").next();
        ChannelHeader.Info info = ChannelHeader.parse(new JSONObject(json));
        assertEquals("Vijay Television", info.title);
        assertEquals("@VijayTelevision", info.handle);
        assertEquals("28.8M subscribers • 149K videos", info.stats);
        assertTrue(info.description.startsWith("Vijay Television (\"Vijay\")"));
        assertTrue(info.avatarUrl.startsWith("https://yt3."));
        assertTrue(info.bannerUrl.contains("=w1138"));
        assertNull(ChannelHeader.parse(new JSONObject("{}")));
    }

    @Test
    public void subscribedStateIsTheAskedChannelsOwn() throws Exception {
        String other = android.util.Base64.encodeToString("\u0012\u0018UCother 3(\u0001".getBytes(), android.util.Base64.URL_SAFE);
        String mine = android.util.Base64.encodeToString("\u0012\u0018UCmine 3(\u0001".getBytes(), android.util.Base64.URL_SAFE);
        org.json.JSONObject page = new org.json.JSONObject("{\"frameworkUpdates\":{\"entityBatchUpdate\":{\"mutations\":["
                + "{\"payload\":{\"subscriptionStateEntity\":{\"key\":\"" + android.net.Uri.encode(other.trim()) + "\",\"subscribed\":false}}},"
                + "{\"payload\":{\"subscriptionStateEntity\":{\"key\":\"" + android.net.Uri.encode(mine.trim()) + "\",\"subscribed\":true}}}]}}}");
        org.junit.Assert.assertEquals(Boolean.TRUE, ChannelHeader.parseSubscribed(page, "UCmine"));
        org.junit.Assert.assertEquals(Boolean.FALSE, ChannelHeader.parseSubscribed(page, "UCother"));
        org.junit.Assert.assertNull(ChannelHeader.parseSubscribed(page, "UCnobody"));
    }
}
