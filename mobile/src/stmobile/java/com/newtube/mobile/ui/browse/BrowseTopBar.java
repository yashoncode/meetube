package com.newtube.mobile.ui.browse;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * NEWTUBE(you-subscreen): Browse's top bar. On a bottom-nav tab it is the brand; a section opened
 * from a You row (Sports, Playlists, ...) is a sub-screen of You, so it gets a back arrow and the
 * section's name - like YouTube's You sub-pages - instead of a brand that gave no hint where the
 * user was or that back returns to You. MEETUBE(glass): both live in the floating brand pill.
 */
final class BrowseTopBar {
    private final TextView mTitle;
    private final View mBack;
    private final ImageView mLogo;
    private boolean mSubScreen;
    private CharSequence mSubTitle;

    BrowseTopBar(Activity activity, Runnable onBack) {
        mTitle = activity.findViewById(R.id.mobile_title_bar);
        mBack = activity.findViewById(R.id.mobile_title_back);
        mLogo = activity.findViewById(R.id.mobile_brand_logo);
        syncMark(activity);
        mBack.setOnClickListener(v -> onBack.run());
        // MEETUNE: on a tab the brand pill opens MeeTune; on a sub-screen it goes back.
        activity.findViewById(R.id.mobile_brand_glass).setOnClickListener(v -> {
            if (mBack.getVisibility() == View.VISIBLE) {
                onBack.run();
            } else {
                com.newtube.mobile.ui.common.Motion.nudge(v);
                com.newtube.mobile.ui.meetune.MeeTune.open(activity);
            }
        });
        // MEETUBE(greeting): held, on a tab or a sub-screen, it greets with three shortcuts.
        GreetingOverlay greeting = new GreetingOverlay((androidx.activity.ComponentActivity) activity,
                activity.findViewById(R.id.mobile_greet_overlay), activity.findViewById(R.id.mobile_blur_target), false, null);
        activity.findViewById(R.id.mobile_brand_glass).setOnLongClickListener(v -> {
            greeting.show();
            return true;
        });
    }

    /** Refresh the supplied brand logo or the icon-only setting when Home resumes. */
    void syncMark(Activity activity) {
        show(mSubScreen, mSubTitle);
    }

    /**
     * A tab shows the brand; a sub-screen shows the back arrow and {@code title} (the app name if
     * the section came without one - the arrow is what matters).
     */
    void show(boolean subScreen, CharSequence title) {
        mSubScreen = subScreen;
        mSubTitle = title;
        Context context = mTitle.getContext();
        boolean horizontalLogo = !subScreen && NavTabs.showBrandName(context);
        ViewGroup.LayoutParams logoParams = mLogo.getLayoutParams();
        if (horizontalLogo) {
            mLogo.setImageResource(R.drawable.ymntube_logo);
            mLogo.setBackgroundResource(R.drawable.mobile_brand_logo_surface);
            mLogo.setContentDescription(context.getString(R.string.mobile_brand_logo_description));
            logoParams.width = dp(context, 136);
            logoParams.height = dp(context, 28);
        } else {
            mLogo.setBackground(null);
            com.newtube.mobile.ui.common.AppIcon.show(mLogo, true);
            mLogo.setContentDescription(context.getString(R.string.app_name));
            logoParams.width = dp(context, 22);
            logoParams.height = dp(context, 22);
        }
        mLogo.setLayoutParams(logoParams);
        mBack.setVisibility(subScreen ? View.VISIBLE : View.GONE);
        mLogo.setVisibility(subScreen ? View.GONE : View.VISIBLE);
        boolean titled = subScreen && title != null && title.length() > 0;
        com.newtube.mobile.ui.common.BrandLabel.fit(mTitle, titled ? "" : NavTabs.brandLabel(mTitle.getContext()),
                titled ? null : "meetube");
        if (titled) mTitle.setText(title); // a section's own title keeps the full 15sp

        mTitle.setVisibility(subScreen ? View.VISIBLE : View.GONE);
        boolean youtubeMode = com.newtube.mobile.ui.common.YouTubeMode.isOn(context);
        float start = dp(context, youtubeMode ? 0 : horizontalLogo ? 6 : subScreen ? 14 : 11);
        float end = dp(context, youtubeMode ? 16 : horizontalLogo ? 6 : subScreen ? 14 : 11);
        ((View) mLogo.getParent()).setPaddingRelative(Math.round(start), 0, Math.round(end), 0);
    }

    private static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
