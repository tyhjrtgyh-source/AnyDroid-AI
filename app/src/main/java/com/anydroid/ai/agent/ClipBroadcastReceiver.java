package com.anydroid.ai.agent;

import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;

/**
 * Dynamically registered ONLY while AgentService is actively running a task.
 * Requires a per-session random nonce so other local apps cannot abuse clipboard writes.
 */
public class ClipBroadcastReceiver extends BroadcastReceiver {
    private final String expectedNonce;

    public ClipBroadcastReceiver(String expectedNonce) {
        this.expectedNonce = expectedNonce;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || expectedNonce == null || expectedNonce.isEmpty()) return;
        String token = intent.getStringExtra("token");
        if (!expectedNonce.equals(token)) return;
        String text = intent.getStringExtra("text");
        if (text == null) return;
        try {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("MicroShell", text));
            }
        } catch (Throwable ignored) {
        }
    }
}
