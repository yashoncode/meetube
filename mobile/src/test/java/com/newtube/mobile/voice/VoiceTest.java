package com.newtube.mobile.voice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class VoiceTest {
    @Test
    public void wordsStillOpenAreReplacedAndFinalOnesStay() throws Exception {
        Heard heard = new Heard();
        assertTrue(heard.take("[{\"type\":\"partial\",\"open\":[{\"text\":\"Cat\"}],\"tail\":[{\"text\":\"vide\"}]}]"));
        assertEquals("Cat vide", heard.text());
        assertFalse(heard.take("[]"));
        heard.take("[{\"type\":\"commit\",\"words\":[{\"text\":\"Cat\"},{\"text\":\"videos.\"}]},{\"type\":\"eou\",\"at\":1,\"p\":0.9}]");
        assertEquals("Cat videos.", heard.text());
        assertEquals("Cat videos", heard.query());
        assertTrue(heard.ended());
    }

    @Test
    public void joinedWordsHaveNoSpace() throws Exception {
        Heard heard = new Heard();
        heard.take("[{\"type\":\"commit\",\"words\":[{\"text\":\"音\"},{\"text\":\"楽。\",\"join\":true}]},{\"type\":\"eou\",\"p\":0.2}]");
        assertEquals("音楽", heard.query());
        assertFalse(heard.ended());
    }

    @Test
    public void everyLanguageIsThereOnceWithAName() {
        Set<String> seen = new HashSet<>(), names = new HashSet<>();
        for (String lang : VoicePack.languages(RuntimeEnvironment.getApplication())) {
            assertTrue(lang, seen.add(lang));
            assertTrue(lang, names.add(VoicePack.name(RuntimeEnvironment.getApplication(), lang)));
            assertTrue(lang, VoicePack.megabytes(lang) > 25);
        }
        assertTrue(seen.contains("ta") && seen.contains("en") && seen.size() >= 70);
    }

    @Test
    public void aFileThatIsNotTheExpectedOneIsRefused() throws Exception {
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(packed)) {
            gzip.write("model".getBytes());
        }
        byte[] gz = packed.toByteArray();
        File out = File.createTempFile("voice", ".tzf");
        VoicePack.unpack(new ByteArrayInputStream(gz), out, gz.length, VoicePack.blobSha1(gz), n -> true);
        assertEquals("model", new String(Files.readAllBytes(out.toPath())));
        gz[4] ^= 1; // the time in gzip's header: it unpacks the same, but isn't the same file
        IOException refused = null;
        try {
            VoicePack.unpack(new ByteArrayInputStream(gz), out, gz.length, "00", n -> true);
        } catch (IOException e) {
            refused = e;
        }
        assertNotNull(refused);
    }
}
