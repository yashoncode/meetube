package com.newtube.mobile.ui.common;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MobileGridTest {
    private static String fill(String cards, int columns) {
        java.util.List<String> list = java.util.Arrays.asList(cards.split(""));
        return String.join("", MobileGrid.fillLines(list, columns, "S"::equals));
    }

    @Test
    public void wideCardWaitsForItsLineToFill() {
        assertEquals("abcdefghSij", fill("abcdeSfghij", 4));
        assertEquals("abcdS", fill("abcdS", 4));
        assertEquals("abcS", fill("abSc", 4)); // nothing left to fill it with
        assertEquals("abSScd", fill("aSbScd", 2));
        assertEquals("abcSd", fill("abcSd", 1));
    }

    @Test
    public void phonePortraitUsesOneFullWidthCard() {
        assertEquals(1, MobileGrid.computeSpanCountForWidthDp(412));
    }

    @Test
    public void phoneLandscapeUsesTwoCards() {
        assertEquals(2, MobileGrid.computeSpanCountForWidthDp(915));
    }

    @Test
    public void widePhoneLandscapeStaysAtTwoCards() {
        assertEquals(2, MobileGrid.computeSpanCountForWidthDp(1035));
    }

    @Test
    public void tabletPortraitUsesTwoCards() {
        assertEquals(2, MobileGrid.computeSpanCountForWidthDp(800));
    }

    @Test
    public void tabletLandscapeUsesFourCards() {
        assertEquals(4, MobileGrid.computeSpanCountForWidthDp(1280));
    }

    @Test
    public void spanCountNeverDropsBelowOne() {
        assertEquals(1, MobileGrid.computeSpanCountForWidthDp(0));
    }

    @Test
    public void denseTabletLandscapeUsesThreeCards() { // issue #616
        assertEquals(3, MobileGrid.computeSpanCountForWidthDp(1024, 640));
        assertEquals(2, MobileGrid.computeSpanCountForWidthDp(800, 600)); // tablet portrait unchanged
        assertEquals(2, MobileGrid.computeSpanCountForWidthDp(1035, 411)); // wide phone unchanged
        assertEquals(4, MobileGrid.computeSpanCountForWidthDp(1280, 800));
    }
}
