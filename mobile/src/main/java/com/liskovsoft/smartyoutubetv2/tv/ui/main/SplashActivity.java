package com.liskovsoft.smartyoutubetv2.tv.ui.main;

import android.content.Intent;
import android.os.Bundle;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SplashPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.SplashView;
import com.liskovsoft.smartyoutubetv2.common.misc.MotherActivity;

public class SplashActivity extends MotherActivity implements SplashView {
    private static final String TAG = SplashActivity.class.getSimpleName();
    private Intent mNewIntent;
    private SplashPresenter mPresenter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        com.liskovsoft.smartyoutubetv2.common.misc.NetPath.log(
                "splash onCreate data=" + (getIntent() != null ? getIntent().getDataString() : null));
        mNewIntent = getIntent();
        if (isLauncherIntent(mNewIntent)) {
            com.newtube.mobile.ui.common.LastSession.allowColdStartRestore();
        } else if (mNewIntent != null && !Intent.ACTION_MAIN.equals(mNewIntent.getAction())) {
            com.newtube.mobile.ui.common.LastSession.markExternalLaunch();
        } else {
            com.newtube.mobile.ui.common.LastSession.markColdStartHandled();
        }
        com.newtube.mobile.ui.common.AppShortcuts.fromIntent(mNewIntent); // issue #378

        if (restorePictureInPictureIfLauncherIntent(mNewIntent)) {
            finish();
            return;
        }

        // Issue #724: Android brings the running app forward on an icon tap only when that same icon
        // started it. Started from a shortcut or a widget, or with another app icon picked since, the
        // tap lands here on top of the open screens, and Home covered MeeTune and its playing song.
        if (!isTaskRoot() && isLauncherIntent(mNewIntent)) {
            finish();
            return;
        }

        // MEETUBE(setup): a new install opens the setup first, and it opens this again when done. A
        // shared link still goes straight to its video.
        if (isLauncherIntent(mNewIntent) && com.newtube.mobile.ui.settings.MobileSetupActivity.isDue(this)) {
            startActivity(com.newtube.mobile.ui.settings.MobileSetupActivity.firstRun(this));
            finish();
            return;
        }

        mPresenter = SplashPresenter.instance(this);
        mPresenter.setView(this);
        mPresenter.onViewInitialized();

        //finish();
    }

    /** None, as on every phone screen (MobileActivity): its view cost the launch ~70 ms, for a screen that closes at once. */
    @Override
    protected com.liskovsoft.smartyoutubetv2.common.misc.ScreensaverManager createScreensaverManager() {
        return null;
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

        mPresenter.onViewInitialized();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mPresenter != null) {
            mPresenter.onViewDestroyed();
        }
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

    private static boolean isLauncherIntent(Intent intent) {
        return intent != null && Intent.ACTION_MAIN.equals(intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_LAUNCHER);
    }

    private boolean restorePictureInPictureIfLauncherIntent(Intent intent) {
        if (!isLauncherIntent(intent) || !(getApplication() instanceof MainApplication)) {
            return false;
        }
        return ((MainApplication) getApplication()).restorePictureInPictureFromLauncher(this);
    }
}
