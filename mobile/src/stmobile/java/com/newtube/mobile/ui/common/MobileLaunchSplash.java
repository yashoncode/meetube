package com.newtube.mobile.ui.common;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.liskovsoft.smartyoutubetv2.tv.BuildConfig;
import com.liskovsoft.smartyoutubetv2.tv.R;

/** The animated, three-second brand screen shown for ordinary launcher starts. */
public final class MobileLaunchSplash {
    public static final long DISPLAY_MS = 3_000;
    public static final long EXIT_FADE_MS = 220;

    private MobileLaunchSplash() {
    }

    public static boolean isLauncherIntent(Intent intent) {
        return intent != null
                && Intent.ACTION_MAIN.equals(intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_LAUNCHER);
    }

    public static View create(Activity activity) {
        FrameLayout root = new FrameLayout(activity);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF100608, activity.getColor(R.color.mobile_splash_background)}));
        root.setClickable(true);
        root.setFocusableInTouchMode(true);

        GradientDrawable glowDrawable = new GradientDrawable();
        glowDrawable.setShape(GradientDrawable.OVAL);
        glowDrawable.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glowDrawable.setGradientRadius(dp(activity, 170));
        glowDrawable.setColors(new int[]{0x44FF453A, 0x00FF453A});
        View glow = new View(activity);
        glow.setBackground(glowDrawable);
        glow.setTranslationY(-dp(activity, 38));
        FrameLayout.LayoutParams glowParams = new FrameLayout.LayoutParams(dp(activity, 340), dp(activity, 340),
                Gravity.CENTER);
        root.addView(glow, glowParams);

        LinearLayout content = new LinearLayout(activity);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setTranslationY(dp(activity, 14));
        FrameLayout.LayoutParams contentParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        contentParams.leftMargin = dp(activity, 24);
        contentParams.rightMargin = dp(activity, 24);
        root.addView(content, contentParams);

        ImageView logo = new ImageView(activity);
        logo.setImageResource(R.drawable.splash_logo);
        logo.setContentDescription(activity.getString(R.string.app_name));
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setAlpha(0f);
        logo.setScaleX(0.82f);
        logo.setScaleY(0.82f);
        content.addView(logo, new LinearLayout.LayoutParams(dp(activity, 196), dp(activity, 196)));

        TextView version = new TextView(activity);
        version.setText(activity.getString(R.string.mobile_splash_version, BuildConfig.VERSION_NAME));
        version.setTextColor(0xFFC7C7CC);
        version.setTextSize(14);
        version.setLetterSpacing(0.04f);
        version.setIncludeFontPadding(false);
        version.setAlpha(0f);
        version.setTranslationY(dp(activity, 10));
        LinearLayout.LayoutParams versionParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        versionParams.topMargin = dp(activity, 26);
        content.addView(version, versionParams);

        TextView credit = new TextView(activity);
        credit.setText(R.string.mobile_splash_credit);
        credit.setTextColor(Color.WHITE);
        credit.setTextSize(16);
        credit.setLetterSpacing(0.025f);
        credit.setIncludeFontPadding(false);
        credit.setAlpha(0f);
        credit.setTranslationY(dp(activity, 8));
        LinearLayout.LayoutParams creditParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        creditParams.topMargin = dp(activity, 12);
        content.addView(credit, creditParams);

        View progressTrack = new View(activity);
        GradientDrawable trackDrawable = new GradientDrawable();
        trackDrawable.setColor(0x44FFFFFF);
        trackDrawable.setCornerRadius(dp(activity, 2));
        progressTrack.setBackground(trackDrawable);
        FrameLayout.LayoutParams trackParams = new FrameLayout.LayoutParams(dp(activity, 144), dp(activity, 2),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        trackParams.bottomMargin = dp(activity, 72);
        root.addView(progressTrack, trackParams);

        View progress = new View(activity);
        GradientDrawable progressDrawable = new GradientDrawable();
        progressDrawable.setColor(0xFFFF453A);
        progressDrawable.setCornerRadius(dp(activity, 2));
        progress.setBackground(progressDrawable);
        progress.setScaleX(0f);
        progress.setPivotX(0f);
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(dp(activity, 144), dp(activity, 2),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        progressParams.bottomMargin = dp(activity, 72);
        root.addView(progress, progressParams);

        root.post(() -> {
            logo.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(680)
                    .setInterpolator(Motion.EMPHASIZED_DECELERATE).start();
            version.animate().alpha(0.78f).translationY(0f).setStartDelay(220).setDuration(420)
                    .setInterpolator(Motion.EMPHASIZED_DECELERATE).start();
            credit.animate().alpha(1f).translationY(0f).setStartDelay(390).setDuration(420)
                    .setInterpolator(Motion.EMPHASIZED_DECELERATE).start();
            progress.animate().scaleX(1f).setDuration(DISPLAY_MS - EXIT_FADE_MS)
                    .setInterpolator(Motion.STANDARD).start();
        });

        return root;
    }

    private static int dp(Activity activity, float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
