package com.newtube.mobile.ui.meetune;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.util.Base64;

import com.liskovsoft.smartyoutubetv2.tv.R;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.Map;

import okhttp3.HttpUrl;

/** Add-on links as BitChord shares them, the answers of an add-on, and which of its songs is the same song. */
@RunWith(RobolectricTestRunner.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = 34, application = android.app.Application.class)
public class MeeTuneAddonsTest {
    private static final String MANIFEST = "{\"id\":\"t\",\"name\":\"My server\",\"resources\":[{\"name\":\"search\"},\"stream\",\"lyrics\",\"metadata\",\"album\"],\"allowDownloads\":0,"
            + "\"settings\":[{\"key\":\"region\",\"default\":\"IN\"},{\"key\":\"size\",\"type\":\"slider\",\"min\":1,\"max\":9},{\"key\":\"clean\",\"default\":false},{\"key\":\"quality\",\"default\":\"LOSSLESS\",\"options\":["
            + "{\"value\":\"LOSSLESS\",\"label\":\"FLAC\"},{\"value\":\"HIGH_320\"},{\"value\":\"LOW_96\"}]}]}";

    @Test
    public void linksAsShared() {
        String url = "https://a.example/key123";
        String json = "{\"url\":\"" + url + "\"}";
        String code = Base64.encodeToString(json.getBytes(), Base64.NO_WRAP);
        assertEquals(url, MeeTuneAddons.address(" " + url + "/ "));
        assertEquals(url, MeeTuneAddons.address("a.example/key123/manifest.json"));
        assertEquals(url, MeeTuneAddons.address(json));
        assertEquals(url, MeeTuneAddons.address(code));
        assertEquals(url, MeeTuneAddons.address("bitchord-addon://" + code));
        assertEquals("http://192.168.1.5:8080", MeeTuneAddons.address("192.168.1.5:8080"));
        assertNull(MeeTuneAddons.address("hello there"));
        assertNull(MeeTuneAddons.address(""));
        assertNull(MeeTuneAddons.address("file:///sdcard/x"));
    }

    @Test
    public void streams() throws Exception {
        HttpUrl base = HttpUrl.parse("https://a.example/key/");
        assertNull(stream("{\"url\":\"https://a.example/1.flac\"}", base).mime);
        assertEquals("https://a.example/f/1.flac", stream("{\"url\":\"/f/1.flac\"}", base).url);
        assertEquals("application/x-mpegURL", stream("{\"url\":\"https://a.example/1.m3u8?t=1\"}", base).mime);
        assertEquals("application/dash+xml", stream("{\"url\":\"data:application/dash+xml;base64,AA==\"}", base).mime);
        assertNull(stream("{\"url\":\"file:///data/data/x\"}", base));
        assertNull(stream("{\"url\":null}", base));
        try {
            stream("{\"url\":\"https://a.example/1.mp4\",\"encrypted\":true}", base);
            fail("copy protected");
        } catch (IOException expected) {
            // refused
        }
    }

    private static MeeTuneAddons.Stream stream(String json, HttpUrl base) throws Exception {
        return MeeTuneAddons.parse(new JSONObject(json), "url", base);
    }

    @Test
    public void sameSongOnly() throws Exception {
        assertTrue(same("Hello", "Adele", 295, "Hello", "Adele", 295.4));
        assertTrue(same("Adele - Hello", "Adele", 295, "Hello (Remastered 2020)", "Adele, Someone", 296));
        assertTrue(same("Hello", "Adele", 295, "Hello", "Adele", 295_400));
        assertTrue(same("Hello", "Adele & Someone", 0, "Hello", "Adele", 295));
        assertFalse(same("Hello", "Adele", 295, "Hello (Live)", "Adele", 295));
        assertFalse(same("Hello", "Adele", 295, "Hello - Remix", "Adele", 295));
        assertFalse(same("Hello", "Adele", 295, "Hello", "Adele", 310));
        assertFalse(same("Hello", "Adele", 295, "Hello", "Lionel Richie", 295));
        assertFalse(same("Hello", "Adele", 295, "Hello Again", "Adele", 295));
    }

    private static boolean same(String title, String artist, int seconds, String got, String by, double length) throws Exception {
        return MeeTuneAddons.same(title, artist, seconds,
                new JSONObject().put("title", got).put("artist", by).put("duration", length));
    }

    /** A whole add-on on this computer: added, its settings sent back, a song found past a wrong one, one it hasn't got. */
    @Test
    public void wholeAddon() throws Exception {
        StringBuilder asked = new StringBuilder();
        try (ServerSocket server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            Thread serving = new Thread(() -> serve(server, asked));
            serving.setDaemon(true);
            serving.start();
            MeeTuneAddons.Addon a = MeeTuneAddons.identify("http://127.0.0.1:" + server.getLocalPort() + "/key/manifest.json");
            assertEquals("My server", a.name);
            assertEquals("127.0.0.1", a.host());
            assertEquals("FLAC", MeeTuneAddons.qualities(a).get("LOSSLESS"));
            assertEquals("LOSSLESS", MeeTuneAddons.params(a, MeeTune.STREAM_HIGH).get("quality"));
            assertEquals("LOW_96", MeeTuneAddons.params(a, MeeTune.STREAM_LOW).get("quality"));

            MeeTuneAddons.Stream found = MeeTuneAddons.find(a, "Hello (feat. Someone)", "Adele & Someone", 295, MeeTune.STREAM_HIGH);
            assertNotNull(found);
            assertEquals("https://cdn.example/right.flac", found.url);
            assertTrue(asked.toString(), asked.toString().contains("/key/stream/b%2F2?"));
            assertTrue(asked.toString(), asked.toString().contains("region=IN"));
            assertTrue(asked.toString(), asked.toString().contains("q=Hello%20Adele&"));

            List<JSONObject> settings = MeeTuneAddons.settings(a);
            assertEquals(3, settings.size());
            assertEquals(MeeTuneAddons.TEXT, MeeTuneAddons.type(settings.get(0)));
            assertEquals(MeeTuneAddons.NUMBER, MeeTuneAddons.type(settings.get(1)));
            assertEquals(MeeTuneAddons.TOGGLE, MeeTuneAddons.type(settings.get(2)));
            MeeTuneAddons.pick(a, settings.get(0), "US");
            MeeTuneAddons.pick(a, settings.get(1), "40");
            MeeTuneAddons.pick(a, settings.get(1), "lots");
            assertEquals("US", MeeTuneAddons.params(a, MeeTune.STREAM_HIGH).get("region"));
            assertEquals("9", MeeTuneAddons.params(a, MeeTune.STREAM_HIGH).get("size"));
            assertFalse(a.downloads);

            MusicApi.Item song = MeeTuneAddons.shelf(a, new JSONObject(ALBUM)).items.get(0);
            assertTrue(MeeTuneAddons.isPage(song.albumId));
            assertNull("it has no artist pages", song.artistId);
            assertEquals("25", MeeTuneAddons.page(a, "album", "x/1", MeeTune.STREAM_HIGH).title);
            assertTrue(asked.toString(), asked.toString().contains("id=x%2F1") || asked.toString().contains("id=x/1"));
            assertEquals("[00:01.00] Hello, it's me", MeeTuneAddons.lyrics(a, song, MeeTune.STREAM_HIGH));
            assertTrue(asked.toString(), asked.toString().contains("duration=295") && asked.toString().contains("isrc=GB1"));
            Map<Integer, String> info = MeeTuneAddons.info(a, song, MeeTune.STREAM_HIGH);
            assertEquals("Pop, Soul", info.get(R.string.meetune_info_genre));
            assertEquals("2015", info.get(R.string.meetune_info_released));
            assertFalse("the song says it", info.containsKey(R.string.meetune_info_album));
            assertNull(MeeTuneAddons.find(a, "Skyfall", "Adele", 286, MeeTune.STREAM_HIGH));
            // says 200 s for both, but the first file is a 30 s preview
            assertTrue(MeeTuneAddons.find(a, "Clip", "Adele", 200, MeeTune.STREAM_HIGH).url.endsWith("/key/file/200.flac"));

            try {
                MeeTuneAddons.identify("http://127.0.0.1:" + server.getLocalPort() + "/locked");
                fail("only for BitChord");
            } catch (MeeTuneAddons.Refused e) {
                assertEquals(R.string.meetune_source_locked, e.message);
            }
        }
    }

    private static final String ALBUM = "{\"tracks\":[{\"id\":\"b/2\",\"title\":\"Hello\",\"artist\":\"Adele\",\"album\":\"25\","
            + "\"albumId\":\"x/1\",\"artistId\":\"a1\",\"duration\":295,\"isrc\":\"GB1\"}]}";

    @Test
    public void fileTypes() {
        assertEquals("flac", MeeTuneAddons.extension("audio/x-flac"));
        assertEquals("m4a", MeeTuneAddons.extension("audio/mp4"));
        assertEquals("mp3", MeeTuneAddons.extension("audio/mpeg"));
        assertNull(MeeTuneAddons.extension("application/octet-stream"));
    }

    @Test
    public void flacLength() {
        assertEquals(295.5, MeeTuneAddons.flacSeconds(flac(96_000, 96_000L * 591 / 2)), 0.001);
        assertEquals(30_000, MeeTuneAddons.flacSeconds(flac(192_000, 192_000L * 30_000)), 0.001); // past 32 bits of samples
        assertEquals(0, MeeTuneAddons.flacSeconds(flac(44_100, 0)), 0); // length not stated
        assertEquals(0, MeeTuneAddons.flacSeconds(new byte[42]), 0);
        assertEquals(0, MeeTuneAddons.flacSeconds("fLaC".getBytes()), 0);
    }

    /** The first 42 bytes of a stereo 24-bit FLAC. */
    private static byte[] flac(long rate, long samples) {
        java.nio.ByteBuffer head = java.nio.ByteBuffer.allocate(42);
        head.put("fLaC".getBytes()).put(new byte[]{0, 0, 0, 34});
        head.putLong(18, rate << 44 | 1L << 41 | 23L << 36 | samples);
        return head.array();
    }

    private static void serve(ServerSocket server, StringBuilder asked) {
        while (true) {
            try (Socket socket = server.accept()) {
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                String path = in.readLine().split(" ")[1];
                for (String line = in.readLine(); line != null && !line.isEmpty(); ) line = in.readLine();
                asked.append(path).append('\n');
                if (path.startsWith("/key/file/")) {
                    byte[] file = flac(44_100, 44_100L * Integer.parseInt(path.replaceAll("\\D", "")));
                    socket.getOutputStream().write("HTTP/1.1 206 Partial Content\r\nConnection: close\r\nContent-Length: 42\r\n\r\n".getBytes());
                    socket.getOutputStream().write(file);
                    socket.getOutputStream().flush();
                    continue;
                }
                String body = path.startsWith("/locked") ? "{\"id\":\"l\",\"bitchordAuth\":true}"
                        : path.startsWith("/key/manifest.json") ? MANIFEST
                        : path.startsWith("/key/search") ? "{\"tracks\":[{\"id\":\"1\",\"title\":\"Hello (Live)\",\"artist\":\"Adele\",\"duration\":295},"
                                + "{\"id\":\"b/2\",\"title\":\"Hello\",\"artist\":\"Adele\",\"duration\":295},"
                                + "{\"id\":\"none\",\"title\":\"Skyfall\",\"artist\":\"Adele\",\"duration\":286},"
                                + "{\"id\":\"30\",\"title\":\"Clip\",\"artist\":\"Adele\",\"duration\":200},"
                                + "{\"id\":\"200\",\"title\":\"Clip\",\"artist\":\"Adele\",\"duration\":200}]}"
                        : path.startsWith("/key/album") ? ALBUM
                        : path.startsWith("/key/lyrics") ? "{\"syncedLyrics\":null,\"lrc\":\"[00:01.00] Hello, it's me\"}"
                        : path.startsWith("/key/metadata") ? "{\"album\":\"25\",\"year\":2015,\"genres\":[\"Pop\",\"Soul\"]}"
                        : path.matches("/key/stream/(30|200)\\?.*") ? "{\"url\":\"/key/file/" + path.replaceAll("^/key/stream/(\\d+).*", "$1") + ".flac\"}"
                        : path.startsWith("/key/stream/b%2F2") ? "{\"url\":\"https://cdn.example/right.flac\",\"format\":\"flac\"}" : null;
                String head = (body != null ? "HTTP/1.1 200 OK" : "HTTP/1.1 404 Not Found") + "\r\nConnection: close\r\nContent-Length: "
                        + (body != null ? body.length() : 0) + "\r\n\r\n";
                socket.getOutputStream().write((head + (body != null ? body : "")).getBytes());
                socket.getOutputStream().flush();
            } catch (IOException e) {
                if (server.isClosed()) return;
            }
        }
    }
}
