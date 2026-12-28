package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.media.AudioManager;
import android.view.WindowManager;

import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.List;

/**
 * NEWTUBE(gestures): the brightness and volume swipes - the slider curve, the media stream's own
 * steps, the window's own brightness (never the phone's setting) only while fullscreen in front.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SwipeLevelsTest {
    private Activity mActivity;
    private AudioManager mAudio;
    private SwipeLevels mLevels;
    private final List<Float> mShown = new ArrayList<>();
    private int mHidden;

    @Before
    public void setUp() {
        SwipeLevels.sVolumeThread = Runnable::run; // the volume thread, inline
        mActivity = Robolectric.buildActivity(Activity.class).setup().get();
        mAudio = (AudioManager) mActivity.getSystemService(Context.AUDIO_SERVICE);
        shadowOf(mAudio).setStreamMaxVolume(15);
        mAudio.setStreamVolume(AudioManager.STREAM_MUSIC, 6, 0);
        mLevels = new SwipeLevels(mActivity, mActivity.getWindow(), mActivity.getWindow().getDecorView(),
                new SwipeLevels.Pill() {
                    @Override
                    public void showLevel(int iconRes, float level, CharSequence percent) {
                        mShown.add(level);
                        mPercent = percent;
                    }

                    @Override
                    public void hideLevel() {
                        mHidden++;
                    }
                });
    }

    private CharSequence mPercent;

    @Test
    public void theUprightFullscreenKeepsItsMiddleHalfForTheSwipeOut() {
        assertEquals(SwipeLevels.BRIGHTNESS, SwipeLevels.kindAt(0.2f, true));
        assertEquals(0, SwipeLevels.kindAt(0.3f, true));
        assertEquals(0, SwipeLevels.kindAt(0.7f, true));
        assertEquals(SwipeLevels.VOLUME, SwipeLevels.kindAt(0.8f, true));
        // Sideways the zones are wider, only a quarter between them.
        assertEquals(SwipeLevels.BRIGHTNESS, SwipeLevels.kindAt(0.3f, false));
        assertEquals(0, SwipeLevels.kindAt(0.5f, false));
        assertEquals(SwipeLevels.VOLUME, SwipeLevels.kindAt(0.7f, false));
    }

    @Test
    public void aRememberedBrightnessIsSavedAndShownInPercent() {
        PlayerGesturePrefs.setRememberBrightnessOn(mActivity, true);
        mLevels.begin(SwipeLevels.BRIGHTNESS, 1000f);
        mLevels.move(1000f); // past the top: full
        mLevels.end();
        assertEquals("100%", String.valueOf(mPercent));
        assertEquals(1f, PlayerGesturePrefs.savedBrightness(mActivity), 1e-6f);
        mLevels.setBrightnessActive(true); // a later fullscreen, a restart too: the saved level
        assertEquals(1f, mActivity.getWindow().getAttributes().screenBrightness, 1e-6f);
    }

    @Test
    public void theRangeIsThreeQuartersOfTheVideo() {
        assertEquals(750f, SwipeLevels.rangePxFor(1000f), 1e-3f);
    }

    @Test
    public void volumeMovesInTheStreamsOwnSteps() {
        mLevels.begin(SwipeLevels.VOLUME, 1000f); // 750 px for 15 steps: 50 px a step
        assertEquals(6f / 15f, mShown.get(0), 1e-6f);

        mLevels.move(24f); // under half a step: nothing yet
        assertEquals(6, mAudio.getStreamVolume(AudioManager.STREAM_MUSIC));
        mLevels.move(26f);
        assertEquals(7, mAudio.getStreamVolume(AudioManager.STREAM_MUSIC));
        mLevels.move(2000f);
        assertEquals(15, mAudio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertEquals(1f, mShown.get(mShown.size() - 1), 1e-6f);
        mLevels.move(-2000f);
        assertEquals(0, mAudio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertEquals(0f, mShown.get(mShown.size() - 1), 1e-6f);
    }

    @Test
    public void brightnessIsTheWindowsAndOnlyWhileActive() {
        mLevels.setBrightnessActive(true);
        mLevels.begin(SwipeLevels.BRIGHTNESS, 1000f);
        float start = mShown.get(0);
        mLevels.move(75f); // a tenth of the range
        assertEquals(Math.min(1f, start + 0.1f), mShown.get(mShown.size() - 1), 1e-4f);
        float window = mActivity.getWindow().getAttributes().screenBrightness;
        assertEquals(mShown.get(mShown.size() - 1), window, 1e-4f); // linear (#129): the level is the window's

        mLevels.end();
        mLevels.setBrightnessActive(false); // portrait, PiP, another screen: the phone's own level
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE,
                mActivity.getWindow().getAttributes().screenBrightness, 0f);

        mLevels.setBrightnessActive(true); // fullscreen again: the swiped level comes back
        assertEquals(window, mActivity.getWindow().getAttributes().screenBrightness, 1e-4f);
    }

    @Test
    public void pastTheDarkestIsThePhonesOwnBrightness() {
        mLevels.setBrightnessActive(true);
        mLevels.begin(SwipeLevels.BRIGHTNESS, 1000f); // range 750px
        mLevels.move(-750f * 2); // well below the bottom (issue #64)
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE,
                mActivity.getWindow().getAttributes().screenBrightness, 0f);

        mLevels.move(-750f * 2 + 1500f * 0.5f + 750f); // back up: a level of the window's own again
        assertTrue(mActivity.getWindow().getAttributes().screenBrightness >= 0f);
        mLevels.move(-750f * 2);
        mLevels.end();

        mLevels.setBrightnessActive(true); // the next fullscreen keeps the phone's own level
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE,
                mActivity.getWindow().getAttributes().screenBrightness, 0f);
    }

    @Test
    public void thePillLingersAfterTheSwipe() {
        mLevels.begin(SwipeLevels.VOLUME, 1000f);
        mLevels.end();
        assertEquals(0, mHidden);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(SwipeLevels.PILL_LINGER_MS,
                java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals(1, mHidden);
    }

    /** Android 16: the volume set is there a few ms after the call. */
    @org.robolectric.annotation.Implements(AudioManager.class)
    public static class LateAudioManager extends org.robolectric.shadows.ShadowAudioManager {
        static int sPanels;
        private int mNext = -1;
        private int mReads;

        @org.robolectric.annotation.Implementation
        @Override
        protected void setStreamVolume(int stream, int step, int flags) {
            sPanels += flags & AudioManager.FLAG_SHOW_UI;
            mNext = step;
            mReads = 0;
        }

        @org.robolectric.annotation.Implementation
        @Override
        protected int getStreamVolume(int stream) {
            if (mNext >= 0 && ++mReads > 2) {
                super.setStreamVolume(stream, mNext, 0);
                mNext = -1;
            }
            return super.getStreamVolume(stream);
        }
    }

    @Test
    @Config(shadows = LateAudioManager.class)
    public void aVolumeThatArrivesLateIsNotHeldBack() {
        for (int i = 0; i < 3; i++) mAudio.getStreamVolume(AudioManager.STREAM_MUSIC); // setUp's 6 is in
        LateAudioManager.sPanels = 0;
        mLevels.begin(SwipeLevels.VOLUME, 1000f);
        mLevels.move(750f);
        assertEquals("the system's panel stays away", 0, LateAudioManager.sPanels);
        assertEquals(15, mAudio.getStreamVolume(AudioManager.STREAM_MUSIC));
        assertEquals(1f, mShown.get(mShown.size() - 1), 0.001f);
    }

    @Test
    public void iconsFollowTheLevel() {
        assertEquals(R.drawable.ic_player_volume_off, SwipeLevels.iconFor(SwipeLevels.VOLUME, 0f));
        assertEquals(R.drawable.ic_player_volume_down, SwipeLevels.iconFor(SwipeLevels.VOLUME, 0.3f));
        assertEquals(R.drawable.ic_player_volume_up, SwipeLevels.iconFor(SwipeLevels.VOLUME, 0.8f));
        assertEquals(R.drawable.ic_player_brightness_low, SwipeLevels.iconFor(SwipeLevels.BRIGHTNESS, 0.1f));
        assertEquals(R.drawable.ic_player_brightness_medium, SwipeLevels.iconFor(SwipeLevels.BRIGHTNESS, 0.5f));
        assertEquals(R.drawable.ic_player_brightness_high, SwipeLevels.iconFor(SwipeLevels.BRIGHTNESS, 0.9f));
    }
}
