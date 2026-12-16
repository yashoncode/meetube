package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;

/** Lyric lines in Latin letters (issue #587), through the platform's own ICU. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, application = android.app.Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class RomanizerTest {
    @Test
    public void tamilReadsTheWayItIsSung() {
        check("தமிழ் காதல்", "thamizh kaadhal");
        check("நீ வந்தாய் என்று", "nee vandhaay endru");
        check("உன்னைத்தான் நெஞ்சம்", "unnaithaan nenjam");
        check("காற்று பாட்டு பச்சை", "kaatru paattu pachai");
        check("அம்மா அப்பா", "amma appa");
        check("மேகம் எங்கே", "megam enge");
        check("கண்டேன் சொல் ஃபோன்", "kanden sol fon");
    }

    @Test
    public void otherScripts() {
        check("मेरा दिल प्यार है", "mera dil pyaar hai");
        check("Я люблю тебя", "Ya lyublyu tebya");
        check("사랑해 너를", "saranghae neoreul");
        check("你好吗", "ni hao ma");
        check("ప్రేమ నాకిష్టం", "prema naakishtam");
        check("Baby காதல் yeah", "Baby kaadhal yeah");
    }

    @Test
    public void noneWhereItWouldNotHelpOrReadWrong() {
        check("Let it go, café", null);
        check("♪", null);
        check("حبيبي", null);
        // Japanese: kana reads, kanji would come out in Chinese
        assertEquals("[sakura, null]", Arrays.toString(Romanizer.lines(Arrays.asList("さくら", "君の名は"))));
    }

    private static void check(String line, String roman) {
        assertEquals(roman, Romanizer.lines(Arrays.asList(line))[0]);
    }
}
