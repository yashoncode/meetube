package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.view.WindowManager;

import androidx.annotation.NonNull;

import com.liskovsoft.sharedutils.helpers.AppInfoHelpers;
import com.liskovsoft.sharedutils.helpers.PermissionHelpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;

import java.util.ArrayList;
import java.util.List;

/** A backup zip opened with or shared to the app. Any app can send one, so it asks before taking it in. */
public class BackupReceiverActivity extends Activity {
    private BackupAndRestoreHelper mRestoreHelper;
    private Runnable mPendingHandler;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // This window is only behind the dialog: no bars of its own over the dimmed screen
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        mRestoreHelper = new BackupAndRestoreHelper(this);

        // Android 11+ (API 30+) removed the need for storage permission
        // when accessing files via content:// URIs. Apps are granted temporary
        // access to the URI by the sender, so you can read the file without
        // READ_EXTERNAL_STORAGE.
        if (PermissionHelpers.hasStoragePermissions(this) || AppInfoHelpers.getRealSdkVersion(this) > 29) {
            confirmImport();
        } else {
            mPendingHandler = this::confirmImport;
            PermissionHelpers.verifyStoragePermissions(this);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);

        setIntent(intent);
        confirmImport();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        if (requestCode == PermissionHelpers.REQUEST_EXTERNAL_STORAGE) {
            if (grantResults.length >= 1 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (mPendingHandler != null) {
                    mPendingHandler.run();
                    mPendingHandler = null;
                    return;
                }
            }
            finish();
        }
    }

    private void confirmImport() {
        AppDialogPresenter dialog = AppDialogPresenter.instance(this);
        boolean[] confirmed = {false};

        List<OptionItem> options = new ArrayList<>();
        options.add(UiOptionItem.from(getString(android.R.string.cancel), option -> dialog.closeDialog()));
        options.add(UiOptionItem.from(getString(R.string.btn_confirm), option -> {
            confirmed[0] = true;
            dialog.closeDialog();
            mRestoreHelper.handleIncomingZip(getIntent()); // before finish: the zip is only readable until then
            finish();
        }));

        String title = getString(R.string.backup_import_confirm);
        dialog.appendStringsCategory(title, options);
        dialog.showDialog(title, () -> {
            if (!confirmed[0]) finish();
        });
    }
}
