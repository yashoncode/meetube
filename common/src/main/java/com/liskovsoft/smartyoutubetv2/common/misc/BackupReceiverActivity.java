package com.liskovsoft.smartyoutubetv2.common.misc;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build.VERSION;
import android.os.Bundle;

import androidx.annotation.NonNull;

import com.liskovsoft.sharedutils.helpers.AppInfoHelpers;
import com.liskovsoft.sharedutils.helpers.PermissionHelpers;

public class BackupReceiverActivity extends Activity {
    private BackupAndRestoreHelper mRestoreHelper;
    private Runnable mPendingHandler;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mRestoreHelper = new BackupAndRestoreHelper(this);

        confirmImport();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        confirmImport();
    }

    /** The activity is exported, so nothing is touched until the user agrees. */
    private void confirmImport() {
        new android.app.AlertDialog.Builder(this)
                .setMessage(com.liskovsoft.smartyoutubetv2.common.R.string.backup_import_confirm)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> startImport())
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> finish())
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    private void startImport() {
        // Android 11+ doesn't need the storage permission for content:// URIs.
        if (PermissionHelpers.hasStoragePermissions(this) || AppInfoHelpers.getRealSdkVersion(this) > 29) {
            restoreData();
        } else {
            mPendingHandler = this::restoreData;
            PermissionHelpers.verifyStoragePermissions(this);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        if (requestCode == PermissionHelpers.REQUEST_EXTERNAL_STORAGE) {
            if (grantResults.length >= 1 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (mPendingHandler != null) {
                    mPendingHandler.run();
                    mPendingHandler = null;
                    return; // finishes when the import is done
                }
            }
            finish();
        }
    }

    private void restoreData() {
        mRestoreHelper.handleIncomingZip(getIntent(), this::finish);
    }
}
