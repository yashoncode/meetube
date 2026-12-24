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
    public void nudgeStartsLateAndEndsClose() {
        assertEquals(1f, PartySync.nudge(100, false), 0);
        assertEquals(1.04f, PartySync.nudge(200, false), 0.001f);
        assertEquals(0.96f, PartySync.nudge(-200, false), 0.001f);
        assertEquals(1.04f, PartySync.nudge(100, true), 0.001f);
        assertEquals(1f, PartySync.nudge(30, true), 0);
    }
}
