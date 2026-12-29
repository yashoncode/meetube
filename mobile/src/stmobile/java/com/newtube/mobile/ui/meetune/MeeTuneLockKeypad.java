package com.newtube.mobile.ui.meetune;

import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.AppFont;
import com.newtube.mobile.ui.common.Haptics;
import com.newtube.mobile.ui.common.Motion;

/**
 * MEETUNE(lock screen music): the passcode screen, laid out like the iPhone's: a title, a row of dots and round
 * glass keys over the blurred picture. {@link #ask} asks for the passcode, {@link #create} picks a new one; the
 * code itself lives in {@link MeeTuneLockCode}. White on dark in both of the app's themes.
 * MEETUBE(profiles): it asks for a profile's PIN too, kept in another file and with other words.
 */
public final class MeeTuneLockKeypad {
    private static final int SCRIM = 0x99000000;
    private static final int NO_PICTURE = 0xFF0B0B0D;
    /** The picture is less dark in the glass than around it. */
    private static final int GLASS_DIM = 0x4D;
    private static final float DIMMED = 0.35f;
    private static final String[] LETTERS =
            {null, "", "ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ"};

    private final Activity mActivity;
    private final String mFile;
    /** The profile whose PIN this is, null for MeeTune's passcode. */
    @Nullable private final CharSequence mProfile;
    private final Dialog mDialog;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final FrameLayout mRoot;
    private final MeeTuneLockGlass.Frost mFrost;
    private final Board mBoard;
    private final TextView mTitle;
    private final TextView mMessage;
    private final Dots mDots;
    /** Ten digits, by their number. */
    private final Key[] mKeys = new Key[10];
    private final ImageView mFinger;
    /** Deletes once something is typed; before that it cancels, where that is allowed. */
    private final TextView mCorner;
    /** "Forgot passcode?" when asking, the 4 or 6 digit switch when choosing. */
    private final TextView mFoot;

    private final boolean mCreating;
    private final boolean mCancellable;
    private final Runnable mRight;
    private final Runnable mCancelled;
    private final StringBuilder mTyped = new StringBuilder();
    private int mDigits;
    /** The new code, while it is typed a second time. */
    private String mFirst;
    /** A code is being checked or kept. */
    private boolean mBusy;
    private boolean mWaiting;
    private boolean mGone;
    private CancellationSignal mPrompt;

    /**
     * Asks for the passcode. {@code right} runs once it (or the fingerprint) was right, {@code cancelled} when the
     * user backs out. With no passcode set, {@code right} runs at once. The caller dismisses the dialog if its own
     * screen goes first; then neither runs.
     */
    @NonNull
    public static Dialog ask(@NonNull Activity a, @Nullable Bitmap backdrop, boolean cancellable,
            @NonNull Runnable right, @Nullable Runnable cancelled) {
        return ask(a, MeeTuneLockCode.FILE, null, backdrop, cancellable, right, cancelled);
    }

    @NonNull
    public static Dialog ask(@NonNull Activity a, @NonNull String file, @Nullable CharSequence profile,
            @Nullable Bitmap backdrop, boolean cancellable, @NonNull Runnable right, @Nullable Runnable cancelled) {
        MeeTuneLockKeypad keypad = new MeeTuneLockKeypad(a, file, profile, backdrop, cancellable, false,
                MeeTuneLockCode.length(a, file), right, cancelled);
        if (MeeTuneLockCode.isSet(a, file)) {
            keypad.show();
        } else {
            right.run(); // no code to ask for: never lock anyone in
        }
        return keypad.mDialog;
    }

    /** Picks a new passcode of 4 or 6 digits, typed twice. {@code done} runs once it is kept. */
    public static void create(@NonNull Activity a, @Nullable Bitmap backdrop, int digits, @NonNull Runnable done) {
        create(a, MeeTuneLockCode.FILE, null, backdrop, digits, done);
    }

    public static void create(@NonNull Activity a, @NonNull String file, @Nullable CharSequence profile,
            @Nullable Bitmap backdrop, int digits, @NonNull Runnable done) {
        new MeeTuneLockKeypad(a, file, profile, backdrop, true, true, digits == 6 ? 6 : 4, done, null).show();
    }

    private MeeTuneLockKeypad(Activity activity, String file, @Nullable CharSequence profile, @Nullable Bitmap backdrop,
            boolean cancellable, boolean creating, int digits, Runnable right, @Nullable Runnable cancelled) {
        mActivity = activity;
        mFile = file;
        mProfile = profile;
        mCancellable = cancellable;
        mCreating = creating;
        mDigits = digits;
        mRight = right;
        mCancelled = cancelled;

        mRoot = new FrameLayout(activity);
        mFrost = new MeeTuneLockGlass.Frost(mRoot);
        mFrost.picture = backdrop != null && !backdrop.isRecycled() ? backdrop : ownColours();
        mFrost.dim = GLASS_DIM;
        mBoard = new Board(activity);
        mTitle = text(20, Color.WHITE, true);
        mMessage = text(15, 0xCCFFFFFF, false);
        mMessage.setMaxLines(4);
        mMessage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        mDots = new Dots(activity);
        mBoard.addView(mTitle);
        mBoard.addView(mMessage);
        mBoard.addView(mDots);
        for (int i = 1; i <= 10; i++) {
            int digit = i % 10;
            mKeys[digit] = new Key(activity, digit);
            mKeys[digit].setOnClickListener(v -> type(digit));
            mBoard.addView(mKeys[digit]);
        }

        mFinger = new ImageView(activity) {
            @Override
            public void setPressed(boolean pressed) {
                if (pressed != isPressed()) {
                    swell(this, pressed);
                }
                super.setPressed(pressed);
            }
        };
        mFinger.setImageResource(R.drawable.ic_lockcode_fingerprint);
        mFinger.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mFinger.setBackground(glass(mFinger));
        mFinger.setContentDescription(activity.getString(R.string.meetune_lock_code_fingerprint));
        boolean finger = !creating && MeeTuneLockCode.fingerprint(activity, file) && MeeTuneLockCode.canFingerprint(activity);
        mFinger.setVisibility(finger ? View.VISIBLE : View.INVISIBLE);
        mFinger.setOnClickListener(v -> askFinger());
        mBoard.addView(mFinger);

        mCorner = button(16);
        mCorner.setSingleLine(true);
        mCorner.setOnClickListener(v -> {
            if (mTyped.length() > 0) {
                delete();
            } else {
                cancel();
            }
        });
        mCorner.setOnLongClickListener(v -> {
            if (mBusy || mTyped.length() == 0) {
                return false;
            }
            empty();
            return true;
        });
        mBoard.addView(mCorner);

        mFoot = button(15);
        mFoot.setMinHeight(dp(48));
        mFoot.setPadding(dp(16), 0, dp(16), 0);
        mFoot.setOnClickListener(v -> {
            if (mCreating) {
                switchDigits();
            } else {
                askPhoneLock();
            }
        });
        mBoard.addView(mFoot);

        mDialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar);
        mDialog.setCancelable(cancellable);
        mDialog.setCanceledOnTouchOutside(false);
        // Arrives after the window is gone, so it can't go through finish().
        mDialog.setOnCancelListener(d -> {
            if (mCancelled != null) {
                mCancelled.run();
            }
        });
        mDialog.setOnKeyListener((d, code, event) -> onKey(code, event));
        mDialog.setContentView(root());
        dressWindow();

        if (creating) {
            choose(phoneIsLocked() ? "" : words(R.string.meetune_lock_code_no_recovery, R.string.profile_pin_no_recovery));
        } else {
            title(words(R.string.meetune_lock_code_enter, R.string.profile_pin_enter));
            message("");
            mFoot.setText(words(R.string.meetune_lock_code_forgot, R.string.profile_pin_forgot));
            mFoot.setVisibility(View.INVISIBLE);
        }
        empty();
    }

    private void show() {
        if (mActivity.isFinishing() || mActivity.isDestroyed()) {
            return;
        }
        Haptics.watch(mDialog);
        try {
            mDialog.show();
        } catch (WindowManager.BadTokenException e) {
            return; // the activity went away meanwhile
        }
        if (mCreating) {
            return;
        }
        if (MeeTuneLockCode.waitMs(mActivity, mFile) > 0) {
            offerForgot();
            countDown();
        }
        if (mFinger.getVisibility() == View.VISIBLE) {
            mHandler.postDelayed(this::askFinger, 250); // once the screen is up
        }
    }

    // ---------------------------------------------------------------- typing

    private boolean onKey(int code, KeyEvent event) {
        int digit = code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9 ? code - KeyEvent.KEYCODE_0
                : code >= KeyEvent.KEYCODE_NUMPAD_0 && code <= KeyEvent.KEYCODE_NUMPAD_9
                ? code - KeyEvent.KEYCODE_NUMPAD_0 : -1;
        if (digit < 0 && code != KeyEvent.KEYCODE_DEL) {
            return false;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (digit < 0) {
                delete();
            } else if (event.getRepeatCount() == 0) {
                type(digit);
            }
        }
        return true;
    }

    private void type(int digit) {
        if (mBusy || mWaiting || mGone || mTyped.length() >= mDigits) {
            return;
        }
        mTyped.append(digit);
        typed();
        if (mTyped.length() < mDigits) {
            return;
        }
        String code = mTyped.toString();
        mBusy = true;
        if (!mCreating) {
            MeeTuneLockCode.check(mActivity, mFile, code, this::checked);
        } else {
            mHandler.postDelayed(() -> chosen(code), 150); // the last dot is seen filled
        }
    }

    private void delete() {
        if (!mBusy && mTyped.length() > 0) {
            mTyped.setLength(mTyped.length() - 1);
            typed();
        }
    }

    private void empty() {
        mTyped.setLength(0);
        typed();
    }

    private void typed() {
        mDots.show(mTyped.length(), mDigits);
        boolean delete = mTyped.length() > 0;
        mCorner.setText(delete ? R.string.meetune_lock_code_delete : R.string.meetune_lock_code_cancel);
        mCorner.setVisibility(delete || mCancellable ? View.VISIBLE : View.INVISIBLE);
    }

    // ---------------------------------------------------------------- asking

    private void checked(boolean right) {
        if (mGone) {
            return;
        }
        if (right) {
            finish(mRight);
            return;
        }
        mBusy = false;
        empty();
        refuse();
        offerForgot();
        if (MeeTuneLockCode.waitMs(mActivity, mFile) > 0) {
            countDown();
        } else {
            message(words(R.string.meetune_lock_code_wrong, R.string.profile_pin_wrong));
        }
    }

    /** The dots shake their head. */
    private void refuse() {
        Haptics.longPress(mDots);
        float far = dp(18);
        ObjectAnimator.ofFloat(mDots, View.TRANSLATION_X, 0, -far, far, -far * 0.7f, far * 0.7f, -far * 0.35f,
                far * 0.35f, 0).setDuration(420).start();
    }

    /** Too many wrong tries: the keys are off and the message counts down. */
    private void countDown() {
        long left = MeeTuneLockCode.waitMs(mActivity, mFile);
        boolean started = !mWaiting;
        mWaiting = left > 0;
        for (Key key : mKeys) {
            key.setEnabled(!mWaiting);
            key.setAlpha(mWaiting ? DIMMED : 1);
        }
        if (!mWaiting) {
            message("");
            mMessage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            return;
        }
        long seconds = (left + 999) / 1000;
        message(seconds > 60
                ? mActivity.getString(R.string.meetune_lock_code_wait_min, String.valueOf((seconds + 59) / 60))
                : mActivity.getString(R.string.meetune_lock_code_wait, String.valueOf(seconds)));
        if (!started) {
            // TalkBack reads the wait once, not every second
            mMessage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
        }
        mHandler.postDelayed(this::countDown, left % 1000 + 20);
    }

    private void offerForgot() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && phoneIsLocked()) {
            mFoot.setVisibility(View.VISIBLE);
        }
    }

    private boolean phoneIsLocked() {
        KeyguardManager keyguard = (KeyguardManager) mActivity.getSystemService(Context.KEYGUARD_SERVICE);
        return keyguard != null && keyguard.isDeviceSecure();
    }

    private void askFinger() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            prompt(false);
        }
    }

    private void askPhoneLock() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            prompt(true);
        }
    }

    /** The system's own prompt: a fingerprint, or ({@code forgot}) the phone's screen lock, which drops the code. */
    @RequiresApi(Build.VERSION_CODES.P)
    @SuppressLint("MissingPermission")
    @SuppressWarnings("deprecation")
    private void prompt(boolean forgot) {
        if (mGone || mBusy || mPrompt != null) {
            return;
        }
        CancellationSignal signal = new CancellationSignal();
        BiometricPrompt.Builder builder = new BiometricPrompt.Builder(mActivity)
                .setTitle(forgot ? words(R.string.meetune_lock_code_forgot_title, R.string.profile_pin_forgot_title)
                        : mActivity.getString(R.string.meetune_lock_code_fingerprint_title));
        if (!forgot) {
            builder.setNegativeButton(mActivity.getString(R.string.meetune_lock_code_use_code),
                    mActivity.getMainExecutor(), (d, which) -> promptOver(signal));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK);
            }
        } else {
            builder.setDescription(mActivity.getString(R.string.meetune_lock_code_forgot_text));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setDeviceCredentialAllowed(true);
            }
        }
        mPrompt = signal;
        try {
            builder.build().authenticate(signal, mActivity.getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            promptOver(signal);
                            if (mGone) {
                                return;
                            }
                            if (forgot) {
                                MeeTuneLockCode.clear(mActivity, mFile);
                            } else {
                                MeeTuneLockCode.forgetTries(mActivity, mFile);
                            }
                            finish(mRight);
                        }

                        @Override
                        public void onAuthenticationError(int code, CharSequence text) {
                            promptOver(signal);
                            if (!mGone && !mWaiting && text != null
                                    && (code == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT
                                    || code == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT)) {
                                message(text);
                            }
                        }
                    });
        } catch (RuntimeException e) {
            promptOver(signal); // no prompt on this phone after all: the keys still work
        }
    }

    private void promptOver(CancellationSignal signal) {
        if (mPrompt == signal) {
            mPrompt = null;
        }
    }

    // -------------------------------------------------------------- choosing

    private void choose(CharSequence message) {
        mFirst = null;
        title(words(R.string.meetune_lock_code_choose, R.string.profile_pin_choose));
        message(message);
        mFoot.setText(mActivity.getString(R.string.meetune_lock_code_digits, String.valueOf(mDigits == 4 ? 6 : 4)));
        mFoot.setVisibility(View.VISIBLE);
    }

    private void switchDigits() {
        if (mBusy) {
            return;
        }
        mDigits = mDigits == 4 ? 6 : 4;
        choose(mMessage.getText());
        empty();
    }

    private void chosen(String code) {
        if (mGone) {
            return;
        }
        if (code.equals(mFirst)) {
            mDialog.setCancelable(false); // it is being kept: too late to back out
            MeeTuneLockCode.set(mActivity, mFile, code, () -> finish(mRight));
            return;
        }
        mBusy = false;
        empty();
        if (mFirst == null) {
            mFirst = code;
            title(mActivity.getString(R.string.meetune_lock_code_again));
            message("");
            mFoot.setVisibility(View.INVISIBLE);
        } else {
            refuse();
            choose(words(R.string.meetune_lock_code_mismatch, R.string.profile_pin_mismatch));
        }
    }

    // --------------------------------------------------------------- leaving

    private void cancel() {
        if (mCancellable && !(mCreating && mBusy)) {
            mDialog.cancel();
        }
    }

    /** Runs what comes next, then takes the keypad away, so the screen under it isn't seen in between. */
    private void finish(@NonNull Runnable next) {
        if (mGone) {
            return;
        }
        release();
        next.run();
        try {
            mDialog.dismiss();
        } catch (IllegalArgumentException ignored) {
            // its window went with the activity
        }
    }

    /** Also runs when the window is taken down from outside. */
    private void release() {
        mGone = true;
        mHandler.removeCallbacksAndMessages(null);
        mTyped.setLength(0);
        mFirst = null;
        CancellationSignal prompt = mPrompt;
        mPrompt = null;
        if (prompt != null) {
            prompt.cancel();
        }
    }

    // ----------------------------------------------------------------- views

    private View root() {
        mRoot.setBackgroundColor(NO_PICTURE);
        ImageView picture = new ImageView(mActivity);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setImageBitmap(mFrost.picture);
        picture.setColorFilter(SCRIM);
        picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mRoot.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        mRoot.addView(mBoard, new FrameLayout.LayoutParams(-1, -1));
        ViewCompat.setOnApplyWindowInsetsListener(mBoard, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        return mRoot;
    }

    /** The whole display, bars and cutout included, and not in screenshots or recents. */
    @SuppressWarnings("deprecation")
    private void dressWindow() {
        Window window = mDialog.getWindow();
        if (window == null) {
            return;
        }
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE
                | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
                // over the phone's own lock screen, and lit, when the screen behind it is
                | mActivity.getWindow().getAttributes().flags
                & (WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
        window.setWindowAnimations(android.R.style.Animation_Toast); // a plain fade
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(attributes);
        }
        WindowCompat.setDecorFitsSystemWindows(window, false);
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(window, window.getDecorView());
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(false);
    }

    /** MeeTune's passcode, or the PIN of a profile (%1$s its name). */
    private CharSequence words(int meeTune, int profile) {
        return mProfile == null ? mActivity.getString(meeTune) : mActivity.getString(profile, mProfile);
    }

    private void title(CharSequence text) {
        mTitle.setText(text);
        mDialog.setTitle(text); // what TalkBack calls the window
    }

    private void message(CharSequence text) {
        mMessage.setText(text);
    }

    private TextView text(int sp, int color, boolean medium) {
        TextView view = new TextView(mActivity);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        view.setTypeface(medium ? AppFont.medium(mActivity) : AppFont.regular(mActivity));
        view.setGravity(Gravity.CENTER);
        return view;
    }

    private TextView button(int sp) {
        TextView view = new Button(mActivity, null, 0, 0); // a button to TalkBack, with no look of its own
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_pressed}, {}},
                new int[]{0x80FFFFFF, Color.WHITE}));
        view.setTypeface(AppFont.regular(mActivity));
        view.setGravity(Gravity.CENTER);
        view.setAllCaps(false);
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    /** The frosted glass of a round key, lit from under the finger. */
    private Drawable glass(View key) {
        return new MeeTuneLockGlass(key, mFrost, MeeTuneLockGlass.GLASS);
    }

    /** A pressed key swells a little, as MeeTube's liquid glass does. */
    private static void swell(View key, boolean pressed) {
        float scale = pressed ? 1.08f : 1f;
        key.animate().scaleX(scale).scaleY(scale).setDuration(pressed ? 90 : 300)
                .setInterpolator(pressed ? Motion.STANDARD : Motion.EMPHASIZED_DECELERATE).start();
    }

    /** With no song's cover at hand: MeeTune's own colours, so the glass has something to frost. */
    private static Bitmap ownColours() {
        return Bitmap.createBitmap(new int[] {0xFF3A1230, 0xFF24143F, 0xFF7A1F48, 0xFF33205C, 0xFF1B2450, 0xFF5A1B45},
                2, 3, Bitmap.Config.ARGB_8888);
    }

    private int dp(float dp) {
        return Math.round(dp * mActivity.getResources().getDisplayMetrics().density);
    }

    /** A round key: the digit, and the letters under it. */
    private final class Key extends View {
        private final Paint mDigit = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mSmall = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String mNumber;
        private final String mLetters;

        Key(Context context, int digit) {
            super(context);
            mNumber = String.valueOf(digit);
            mLetters = LETTERS[digit];
            mDigit.setColor(Color.WHITE);
            mDigit.setTextAlign(Paint.Align.CENTER);
            mDigit.setTypeface(AppFont.regular(context));
            mSmall.setColor(Color.WHITE);
            mSmall.setTextAlign(Paint.Align.CENTER);
            mSmall.setTypeface(AppFont.medium(context));
            mSmall.setLetterSpacing(0.15f);
            setBackground(glass(this));
            setContentDescription(mNumber);
            setFocusable(true);
        }

        @Override
        public void setPressed(boolean pressed) {
            if (pressed != isPressed()) {
                swell(this, pressed);
            }
            super.setPressed(pressed);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float size = getHeight();
            float x = getWidth() / 2f;
            mDigit.setTextSize(size * 0.44f);
            // 0 has no letters and sits in the middle; 1 lines up with its row
            canvas.drawText(mNumber, x, size * (mLetters == null ? 0.655f : 0.59f), mDigit);
            if (mLetters != null && !mLetters.isEmpty()) {
                mSmall.setTextSize(size * 0.13f);
                canvas.drawText(mLetters, x, size * 0.77f, mSmall);
            }
        }

        @Override
        public CharSequence getAccessibilityClassName() {
            return Button.class.getName();
        }
    }

    /** One dot per digit, filled as they are typed. TalkBack hears how many, never which. */
    private final class Dots extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int mFilled = -1;
        private int mTotal;

        Dots(Context context) {
            super(context);
            mPaint.setColor(Color.WHITE);
            mPaint.setStrokeWidth(dp(1.25f));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        }

        void show(int filled, int total) {
            if (filled == mFilled && total == mTotal) {
                return;
            }
            mFilled = filled;
            mTotal = total;
            setContentDescription(getContext().getString(R.string.meetune_lock_code_dots, String.valueOf(filled),
                    String.valueOf(total)));
            requestLayout();
            invalidate();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(mTotal * dp(13) + (mTotal - 1) * dp(22) + dp(4), dp(17));
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            float radius = dp(13) / 2f;
            float x = dp(2) + radius;
            for (int i = 0; i < mTotal; i++) {
                mPaint.setStyle(i < mFilled ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
                canvas.drawCircle(x, getHeight() / 2f, radius - mPaint.getStrokeWidth() / 2, mPaint);
                x += dp(13) + dp(22);
            }
        }
    }

    /**
     * Places everything by hand: one column upright, dots left and keys right when wide. Left to right on every
     * phone, as a keypad is 1 2 3 in right to left languages too.
     */
    private final class Board extends ViewGroup {
        /** From one key to the next, in keys. */
        private static final float STEP_X = 1.3f;
        private static final float STEP_Y = 1.2f;
        private static final float KEYS_WIDE = 1 + 2 * STEP_X;
        private static final float KEYS_HIGH = 1 + 3 * STEP_Y;
        private int mKey;

        Board(Context context) {
            super(context);
        }

        private boolean isWide() {
            return innerWidth() > innerHeight();
        }

        private int innerWidth() {
            return getMeasuredWidth() - getPaddingLeft() - getPaddingRight();
        }

        private int innerHeight() {
            return getMeasuredHeight() - getPaddingTop() - getPaddingBottom();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
            boolean wide = isWide();
            int column = Math.max(0, (wide ? innerWidth() / 2 : innerWidth()) - 2 * dp(24));
            int any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            int across = MeasureSpec.makeMeasureSpec(column, MeasureSpec.AT_MOST);
            mTitle.measure(across, any);
            mMessage.measure(across, any);
            mFoot.measure(across, any);
            mDots.measure(any, any);

            int room = innerHeight() - dp(24)
                    - (wide ? 0 : headHeight() + dp(28) + dp(8) + mFoot.getMeasuredHeight());
            mKey = Math.max(dp(40), Math.min(dp(80), (int) Math.min(column / KEYS_WIDE, room / KEYS_HIGH)));
            int key = MeasureSpec.makeMeasureSpec(mKey, MeasureSpec.EXACTLY);
            for (Key view : mKeys) {
                view.measure(key, key);
            }
            int inset = Math.round(mKey * 0.27f);
            mFinger.setPadding(inset, inset, inset, inset);
            mFinger.measure(key, key);
            mCorner.measure(MeasureSpec.makeMeasureSpec(Math.round(mKey * STEP_X), MeasureSpec.EXACTLY), key);
        }

        private int headHeight() {
            return mTitle.getMeasuredHeight() + dp(6) + mMessage.getMeasuredHeight() + dp(18)
                    + mDots.getMeasuredHeight();
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            boolean wide = isWide();
            int keysHigh = Math.round(mKey * KEYS_HIGH);
            int foot = mFoot.getMeasuredHeight();
            int left = getPaddingLeft();
            int top = getPaddingTop();
            int headX = left + innerWidth() / (wide ? 4 : 2);
            int total = headHeight() + (wide ? dp(20) + foot : dp(28) + keysHigh + dp(8) + foot);
            int y = top + Math.max(0, (innerHeight() - total) / 2);

            y = place(mTitle, headX, y) + dp(6);
            y = place(mMessage, headX, y) + dp(18);
            y = place(mDots, headX, y);
            if (wide) {
                place(mFoot, headX, y + dp(20));
                placeKeys(left + innerWidth() * 3 / 4, top + Math.max(0, (innerHeight() - keysHigh) / 2));
            } else {
                placeKeys(headX, y + dp(28));
                place(mFoot, headX, y + dp(28) + keysHigh + dp(8));
            }
        }

        private void placeKeys(int x, int y) {
            for (int i = 0; i < 12; i++) {
                View view = i < 9 ? mKeys[i + 1] : i == 9 ? mFinger : i == 10 ? mKeys[0] : mCorner;
                place(view, x + Math.round((i % 3 - 1) * mKey * STEP_X), y + Math.round(i / 3 * mKey * STEP_Y));
            }
        }

        /** Centred on x; returns its bottom. */
        private int place(View view, int x, int y) {
            int left = x - view.getMeasuredWidth() / 2;
            int bottom = y + view.getMeasuredHeight();
            view.layout(left, y, left + view.getMeasuredWidth(), bottom);
            return bottom;
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (!mGone) {
                release();
            }
        }
    }
}
