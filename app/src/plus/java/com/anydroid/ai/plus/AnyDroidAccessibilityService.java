package com.anydroid.ai.plus;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

public class AnyDroidAccessibilityService extends AccessibilityService {
    private static volatile AnyDroidAccessibilityService instance;

    public static AnyDroidAccessibilityService getInstance() {
        return instance;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // On-demand screen inspection only; zero background polling overhead
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    public String dumpUiSummary() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "(no active window)";
        StringBuilder sb = new StringBuilder();
        int[] count = new int[]{0};
        collectNodes(root, sb, count);
        root.recycle();
        return sb.length() == 0 ? "(empty ui tree)" : sb.toString();
    }

    private void collectNodes(AccessibilityNodeInfo node, StringBuilder sb, int[] count) {
        if (node == null || count[0] >= 80) return;
        CharSequence text = node.getText();
        CharSequence desc = node.getContentDescription();
        boolean clickable = node.isClickable();
        if (clickable || (text != null && text.length() > 0) || (desc != null && desc.length() > 0)) {
            Rect r = new Rect();
            node.getBoundsInScreen(r);
            int cx = r.centerX();
            int cy = r.centerY();
            sb.append('[').append(cx).append(',').append(cy).append("] ");
            if (clickable) sb.append("(click) ");
            if (text != null && text.length() > 0) sb.append("text=\"").append(text).append("\" ");
            if (desc != null && desc.length() > 0) sb.append("desc=\"").append(desc).append("\" ");
            sb.append('\n');
            count[0]++;
        }
        int children = node.getChildCount();
        for (int i = 0; i < children && count[0] < 80; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                collectNodes(child, sb, count);
                child.recycle();
            }
        }
    }

    public boolean tap(float x, float y) {
        Path p = new Path();
        p.moveTo(x, y);
        GestureDescription gd = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 80))
                .build();
        return dispatchGesture(gd, null, null);
    }

    public boolean swipe(float x1, float y1, float x2, float y2, long durationMs) {
        Path p = new Path();
        p.moveTo(x1, y1);
        p.lineTo(x2, y2);
        GestureDescription gd = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, Math.max(50, Math.min(2000, durationMs))))
                .build();
        return dispatchGesture(gd, null, null);
    }
}
