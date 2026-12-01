package com.liskovsoft.smartyoutubetv2.tv.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SplashPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.SplashView;
import com.liskovsoft.smartyoutubetv2.common.misc.MotherActivity;
import com.newtube.mobile.ui.common.MobileLaunchSplash;

public class SplashActivity extends MotherActivity implements SplashView {
    private static final String TAG = SplashActivity.class.getSimpleName();
    private final Handler mLaunchSplashHandler = new Handler(Looper.getMainLooper());
    private Intent mNewIntent;
    private SplashPresenter mPresenter;
    private View mLaunchSplashView;
    private Runnable mLaunchSplashEnd;
    private boolean mLaunchSplashPending;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log(
                "splash onCreate data=" + (getIntent() != null ? getIntent().getDataString() : null));
        mNewIntent = getIntent();
        com.newtube.mobile.ui.common.AppShortcuts.fromIntent(mNewIntent); // issue #378

        if (restorePictureInPictureIfLauncherIntent(mNewIntent)) {
            finish();
            return;
        }

        if (MobileLaunchSplash.isLauncherIntent(mNewIntent)) {
            showLaunchSplash();
        } else {
            startPresenter();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);

        com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log(
                "splash onNewIntent data=" + (intent != null ? intent.getDataString() : null));
        mNewIntent = intent;
        com.newtube.mobile.ui.common.AppShortcuts.fromIntent(intent); // issue #378

        if (restorePictureInPictureIfLauncherIntent(intent)) {
            finish();
            return;
        }

        if (mLaunchSplashPending && MobileLaunchSplash.isLauncherIntent(intent)) {
            return;
        }
        if (mLaunchSplashPending) {
            cancelLaunchSplash();
        }
        if (mPresenter == null) {
            startPresenter();
        } else {
            mPresenter.onViewInitialized();
        }
    }

    @Override
    protected void onDestroy() {
        cancelLaunchSplash();
        super.onDestroy();
        if (mPresenter != null) {
            mPresenter.onViewDestroyed();
        }
    }

    private void showLaunchSplash() {
        mLaunchSplashPending = true;
        mLaunchSplashView = MobileLaunchSplash.create(this);
        setContentView(mLaunchSplashView);
        mLaunchSplashEnd = () -> {
            if (!mLaunchSplashPending || isFinishing()) {
                return;
            }
            mLaunchSplashView.animate().alpha(0f).setDuration(MobileLaunchSplash.EXIT_FADE_MS)
                    .withEndAction(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            mLaunchSplashPending = false;
                            mLaunchSplashView = null;
                            mLaunchSplashEnd = null;
                            startPresenter();
                        }
                    }).start();
        };
        mLaunchSplashHandler.postDelayed(mLaunchSplashEnd,
                MobileLaunchSplash.DISPLAY_MS - MobileLaunchSplash.EXIT_FADE_MS);
    }

    private void cancelLaunchSplash() {
        if (mLaunchSplashEnd != null) {
            mLaunchSplashHandler.removeCallbacks(mLaunchSplashEnd);
            mLaunchSplashEnd = null;
        }
        mLaunchSplashPending = false;
        if (mLaunchSplashView != null) {
            mLaunchSplashView.animate().cancel();
            mLaunchSplashView = null;
        }
    }

    private void startPresenter() {
        if (mPresenter == null) {
            mPresenter = SplashPresenter.instance(this);
            mPresenter.setView(this);
        }
        mPresenter.onViewInitialized();
    }

    @Override
    public Intent getNewIntent() {
        return mNewIntent;
    }

    @Override
    public void finishView() {
        try {
            finish();
        } catch (NullPointerException e) {
            // NullPointerException: Attempt to invoke virtual method 'void com.android.server.wm.DisplayContent.moveStack(com.android.server.wm.TaskStack, boolean)'
            e.printStackTrace();
        }
    }

    private boolean restorePictureInPictureIfLauncherIntent(Intent intent) {
        if (intent == null || !Intent.ACTION_MAIN.equals(intent.getAction())
                || !intent.hasCategory(Intent.CATEGORY_LAUNCHER)
                || !(getApplication() instanceof MainApplication)) {
            return false;
        }
        return ((MainApplication) getApplication()).restorePictureInPictureFromLauncher(this);
    }
}
