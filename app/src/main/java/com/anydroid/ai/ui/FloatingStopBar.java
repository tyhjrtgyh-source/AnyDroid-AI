package com.anydroid.ai.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

public class FloatingStopBar {
    private final Context context;
    private final WindowManager wm;
    private LinearLayout root;
    private TextView statusTv;
    private WindowManager.LayoutParams params;
    private boolean showing = false;

    public FloatingStopBar(Context context) {
        this.context = context.getApplicationContext();
        this.wm = (WindowManager) this.context.getSystemService(Context.WINDOW_SERVICE);
    }

    public static boolean canDraw(Context ctx) {
        if (Build.VERSION.SDK_INT >= 23) {
            return Settings.canDrawOverlays(ctx);
        }
        return true;
    }

    public void show(final Runnable onStopClick) {
        if (showing || wm == null || !canDraw(context)) return;
        try {
            float d = context.getResources().getDisplayMetrics().density;
            int padH = (int) (12 * d);
            int padV = (int) (6 * d);

            root = new LinearLayout(context);
            root.setOrientation(LinearLayout.HORIZONTAL);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setPadding(padH, padV, padH, padV);

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xDD181C24);
            bg.setCornerRadius(18 * d);
            bg.setStroke((int) Math.max(1, d), 0xFF3A4558);
            root.setBackground(bg);

            statusTv = new TextView(context);
            statusTv.setText("AI 执行中");
            statusTv.setTextColor(Color.WHITE);
            statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            root.addView(statusTv);

            TextView stopBtn = new TextView(context);
            stopBtn.setText("停止");
            stopBtn.setTextColor(0xFFFF6B7A);
            stopBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            stopBtn.setPadding((int) (10 * d), (int) (2 * d), (int) (2 * d), (int) (2 * d));
            stopBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (onStopClick != null) onStopClick.run();
                }
            });
            root.addView(stopBtn);

            int type = (Build.VERSION.SDK_INT >= 26)
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.END;
            params.x = (int) (12 * d);
            params.y = (int) (80 * d);

            root.setOnTouchListener(new View.OnTouchListener() {
                private int startX, startY;
                private float touchX, touchY;
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    switch (event.getAction()) {
                        case MotionEvent.ACTION_DOWN:
                            startX = params.x;
                            startY = params.y;
                            touchX = event.getRawX();
                            touchY = event.getRawY();
                            return false;
                        case MotionEvent.ACTION_MOVE:
                            params.x = startX - (int) (event.getRawX() - touchX);
                            params.y = startY + (int) (event.getRawY() - touchY);
                            try { wm.updateViewLayout(root, params); } catch (Throwable ignored) {}
                            return true;
                        default:
                            return false;
                    }
                }
            });

            wm.addView(root, params);
            showing = true;
        } catch (Throwable ignored) {
            showing = false;
        }
    }

    public void updateStep(int step, int maxSteps) {
        if (showing && statusTv != null) {
            statusTv.setText(maxSteps > 0 ? ("AI · 第 " + step + "/" + maxSteps + " 步") : ("AI · 第 " + step + " 步"));
        }
    }

    public void hide() {
        if (!showing || root == null || wm == null) return;
        try {
            wm.removeView(root);
        } catch (Throwable ignored) {
        } finally {
            root = null;
            statusTv = null;
            showing = false;
        }
    }
}
