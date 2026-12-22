package com.davidomke.duocycle;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/**
 * Receives PackageInstaller session status for self-updates.
 * STATUS_PENDING_USER_ACTION carries the system confirm intent —
 * launch it so the user can approve the install.
 */
public class UpdateInstallReceiver extends BroadcastReceiver {
    public static final String ACTION_INSTALL_STATUS =
            "com.davidomke.duocycle.INSTALL_STATUS";

    @Override public void onReceive(Context ctx, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        Store.log(ctx, "update install status=" + status + " " + msg);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    ctx.startActivity(confirm);
                } catch (Exception e) {
                    Store.log(ctx, "update confirm launch failed: " + e);
                }
            }
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(ctx, "DuoCycle updated", Toast.LENGTH_LONG).show();
        } else if (status != -1) {
            Toast.makeText(ctx, "Update install failed"
                    + (msg == null ? "" : ": " + msg), Toast.LENGTH_LONG).show();
        }
    }
}
