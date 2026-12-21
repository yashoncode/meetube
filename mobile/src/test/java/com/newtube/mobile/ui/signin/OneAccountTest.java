package com.newtube.mobile.ui.signin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.app.Application;

import com.liskovsoft.googlecommon.service.oauth.YouTubeAccount;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;
import java.util.Collections;

/** Regression coverage for brand profiles whose startup metadata omitted the owner refresh token. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class OneAccountTest {
    @Test
    public void recoversTokenFromOwnerWithMatchingEmail() {
        YouTubeAccount brand = account("Secondary channel", "owner@example.com", "page-token", null);
        YouTubeAccount owner = account("Primary channel", "owner@example.com", null, "owner-refresh");
        YouTubeAccount otherOwner = account("Other Google account", "other@example.com", null, "other-refresh");

        OneAccount.recoverMissingBrandRefreshToken(brand, Arrays.<Account>asList(brand, owner, otherOwner));

        assertEquals("owner-refresh", brand.getRefreshToken());
    }

    @Test
    public void recoversTheOnlyUnambiguousOwnerTokenWhenEmailIsUnavailable() {
        YouTubeAccount brand = account("Secondary channel", null, "page-token", null);
        YouTubeAccount owner = account("Primary channel", "owner@example.com", null, "owner-refresh");

        OneAccount.recoverMissingBrandRefreshToken(brand, Arrays.<Account>asList(brand, owner));

        assertEquals("owner-refresh", brand.getRefreshToken());
    }

    @Test
    public void doesNotBorrowATokenWhenMoreThanOneOwnerIsPossible() {
        YouTubeAccount brand = account("Secondary channel", null, "page-token", null);
        YouTubeAccount ownerA = account("Primary A", "a@example.com", null, "refresh-a");
        YouTubeAccount ownerB = account("Primary B", "b@example.com", null, "refresh-b");

        OneAccount.recoverMissingBrandRefreshToken(brand, Arrays.<Account>asList(brand, ownerA, ownerB));

        assertNull(brand.getRefreshToken());
    }

    @Test
    public void aTokenlessSecondOwnerMakesTheNoEmailFallbackAmbiguous() {
        YouTubeAccount brand = account("Secondary channel", null, "page-token", null);
        YouTubeAccount knownOwner = account("Primary A", "a@example.com", null, "refresh-a");
        YouTubeAccount unknownOwner = account("Primary B", "b@example.com", null, null);

        OneAccount.recoverMissingBrandRefreshToken(brand,
                Arrays.<Account>asList(brand, knownOwner, unknownOwner));

        assertNull(brand.getRefreshToken());
    }

    @Test
    public void aMatchingButTokenlessOwnerDoesNotFallBackToAnotherAccount() {
        YouTubeAccount brand = account("Secondary channel", "same@example.com", "page-token", null);
        YouTubeAccount matchingOwner = account("Primary", "same@example.com", null, null);
        YouTubeAccount unrelatedOwner = account("Other", "other@example.com", null, "other-refresh");

        OneAccount.recoverMissingBrandRefreshToken(brand,
                Arrays.<Account>asList(brand, matchingOwner, unrelatedOwner));

        assertNull(brand.getRefreshToken());
    }

    @Test
    public void doesNotOverwriteAnExistingBrandToken() {
        YouTubeAccount brand = account("Secondary channel", "owner@example.com", "page-token", "brand-refresh");
        YouTubeAccount owner = account("Primary channel", "owner@example.com", null, "owner-refresh");

        OneAccount.recoverMissingBrandRefreshToken(brand, Arrays.<Account>asList(brand, owner));

        assertEquals("brand-refresh", brand.getRefreshToken());
    }

    @Test
    public void existingProfilesAreLeftAlone() {
        YouTubeAccount ordinary = account("Primary channel", "owner@example.com", null, null);
        YouTubeAccount owner = account("Primary channel", "owner@example.com", null, "owner-refresh");

        OneAccount.recoverMissingBrandRefreshToken(ordinary, Collections.<Account>singletonList(owner));

        assertNull(ordinary.getRefreshToken());
    }

    private static YouTubeAccount account(String name, String email, String pageIdToken, String refreshToken) {
        return new TestAccount(name, email, pageIdToken, refreshToken);
    }

    private static final class TestAccount extends YouTubeAccount {
        private final String mName;
        private final String mEmail;
        private final String mPageIdToken;

        TestAccount(String name, String email, String pageIdToken, String refreshToken) {
            mName = name;
            mEmail = email;
            mPageIdToken = pageIdToken;
            setRefreshToken(refreshToken);
        }

        @Override public String getName() { return mName; }
        @Override public String getEmail() { return mEmail; }
        @Override public String getPageIdToken() { return mPageIdToken; }
    }
}
