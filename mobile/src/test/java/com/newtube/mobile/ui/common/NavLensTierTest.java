package com.newtube.mobile.ui.common;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NavLensTierTest {
    @Test
    public void budgetPhonesAreLow() {
        assertTrue(NavLens.isLow(2_900_000_000L, 8, 2_400_000)); // 3 GB
        assertTrue(NavLens.isLow(5_700_000_000L, 8, 2_000_000)); // Helio G85
        assertTrue(NavLens.isLow(5_700_000_000L, 4, 2_400_000));
    }

    @Test
    public void midRangeIsNeither() {
        assertFalse(NavLens.isLow(7_600_000_000L, 8, 2_630_000)); // Snapdragon 7 Gen 3
        assertFalse(NavLens.isHigh(7_600_000_000L, 2_630_000));
        assertFalse(NavLens.isLow(7_600_000_000L, 8, 0)); // clock unreadable: neither low nor high
        assertFalse(NavLens.isHigh(7_600_000_000L, 0));
    }

    @Test
    public void flagshipsAreHigh() {
        assertFalse(NavLens.isLow(11_500_000_000L, 8, 3_200_000));
        assertTrue(NavLens.isHigh(11_500_000_000L, 3_200_000));
        assertFalse(NavLens.isHigh(3_800_000_000L, 3_200_000)); // fast chip, 4 GB
    }
}
