package com.newtube.mobile.ui.party;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class PartySyncTest {
    @Test
    public void codeFromTypingOrLink() {
        assertEquals("ABC234", PartySync.code(" abc234 "));
        assertEquals("ABC234", PartySync.code("meetube://party/ABC234"));
        assertEquals("ABC234", PartySync.code("Join my party:\nhttps://party.meetubeapp.workers.dev/j/ABC234/"));
        assertNull(PartySync.code("ABC23"));
        assertNull(PartySync.code("ABC2345"));
        assertNull(PartySync.code("ABC10O")); // letters a code never has
        assertNull(PartySync.code(null));
    }

    @Test
    public void targetFollowsTheHost() {
        assertEquals(9000, PartySync.target(5000, 1000, 3000, true, 2f));
        assertEquals(5000, PartySync.target(5000, 1000, 3000, false, 2f));
        assertEquals(5000, PartySync.target(5000, 3000, 1000, true, 1f)); // clocks a little apart
    }

    @Test
    public void mentionsInTheChat() {
        java.util.List<String> names = java.util.Arrays.asList("", "Ann", "Ann Lee", "Bo");
        String text = "@ann lee and @Bo, not @Bob or @Annie";
        java.util.List<int[]> found = PartySync.mentions(text, names);
        assertEquals(2, found.size());
        assertEquals("@ann lee", text.substring(found.get(0)[0], found.get(0)[1]));
        assertEquals("@Bo", text.substring(found.get(1)[0], found.get(1)[1]));
        assertEquals(3, PartySync.mentionStart("hi @an", 6));
        assertEquals(3, PartySync.mentionStart("hi @", 4));
        assertEquals(-1, PartySync.mentionStart("me@an", 5)); // an address
        assertEquals(-1, PartySync.mentionStart("@an\nx", 5));
        assertEquals(-1, PartySync.mentionStart("", 0));
    }

    @Test
    public void nudgeStartsLateAndEndsClose() {
        assertEquals(1f, PartySync.nudge(100, false), 0);
        assertEquals(1.04f, PartySync.nudge(200, false), 0.001f);
        assertEquals(0.96f, PartySync.nudge(-200, false), 0.001f);
        assertEquals(1.04f, PartySync.nudge(100, true), 0.001f);
        assertEquals(1f, PartySync.nudge(30, true), 0);
    }
}
