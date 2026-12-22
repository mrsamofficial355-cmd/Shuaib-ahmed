package com.syed.assistant;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

public class SyedAccessibilityService extends AccessibilityService {

    public static SyedAccessibilityService instance;
    public static boolean pendingWhatsAppAutoSend = false;
    public static long pendingSendExpiresAt = 0;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!pendingWhatsAppAutoSend) return;
        if (System.currentTimeMillis() > pendingSendExpiresAt) {
            pendingWhatsAppAutoSend = false;
            return;
        }
        if (event == null || event.getPackageName() == null) return;
        String pkg = event.getPackageName().toString();
        if (!pkg.equals("com.whatsapp") && !pkg.equals("com.whatsapp.w4b")) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;

        if (tryClickWhatsAppSend(root)) {
            pendingWhatsAppAutoSend = false;
        }
    }

    private boolean tryClickWhatsAppSend(AccessibilityNodeInfo root) {
        String[] sendIds = { "com.whatsapp:id/send", "com.whatsapp.w4b:id/send" };
        for (String id : sendIds) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(id);
            if (nodes != null) {
                for (AccessibilityNodeInfo node : nodes) {
                    if (node != null && node.isClickable() && node.isEnabled()) {
                        node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                        return true;
                    }
                }
            }
        }
        return findAndClickNode(root, "Send");
    }

    public static void armWhatsAppAutoSend() {
        pendingWhatsAppAutoSend = true;
        pendingSendExpiresAt = System.currentTimeMillis() + 8000;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (instance != null && pendingWhatsAppAutoSend) {
                AccessibilityNodeInfo root = instance.getRootInActiveWindow();
                if (root != null && instance.tryClickWhatsAppSend(root)) {
                    pendingWhatsAppAutoSend = false;
                }
            }
        }, 1400);
    }

    // --- GLOBAL SYSTEM ACTIONS ---
    public static boolean performGlobal(String action) {
        if (instance == null) return false;
        switch (action) {
            case "lock":
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                    return instance.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                return false;
            case "home":
                return instance.performGlobalAction(GLOBAL_ACTION_HOME);
            case "back":
                return instance.performGlobalAction(GLOBAL_ACTION_BACK);
            case "recents":
                return instance.performGlobalAction(GLOBAL_ACTION_RECENTS);
            case "notifications":
                return instance.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
            case "quick_settings":
                return instance.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
            case "screenshot":
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                    return instance.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
                return false;
            default:
                return false;
        }
    }

    public static boolean lockDeviceNow() {
        return performGlobal("lock");
    }

    // --- CLICK BY TEXT OR CONTENT DESCRIPTION ---
    public static boolean clickText(String target) {
        if (instance == null || target == null || target.trim().isEmpty()) return false;
        AccessibilityNodeInfo root = instance.getRootInActiveWindow();
        if (root == null) return false;
        return instance.findAndClickNode(root, target.trim());
    }

    private boolean findAndClickNode(AccessibilityNodeInfo node, String target) {
        if (node == null) return false;
        CharSequence t = node.getText();
        CharSequence d = node.getContentDescription();
        String lowTarget = target.toLowerCase();

        boolean match = (t != null && t.toString().toLowerCase().contains(lowTarget))
                     || (d != null && d.toString().toLowerCase().contains(lowTarget));

        if (match) {
            AccessibilityNodeInfo cur = node;
            while (cur != null) {
                if (cur.isClickable() && cur.isEnabled()) {
                    cur.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    return true;
                }
                cur = cur.getParent();
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            if (findAndClickNode(node.getChild(i), target)) return true;
        }
        return false;
    }

    // --- TYPE TEXT INTO FOCUSED OR FIRST EDITABLE FIELD ---
    public static boolean typeText(String text) {
        if (instance == null || text == null) return false;
        AccessibilityNodeInfo root = instance.getRootInActiveWindow();
        if (root == null) return false;

        AccessibilityNodeInfo target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (target == null) target = instance.findEditableNode(root);
        if (target == null) return false;

        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    private AccessibilityNodeInfo findEditableNode(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isEditable()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findEditableNode(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    // --- TAP EXACT COORDINATES ---
    public static boolean tapXY(float x, float y) {
        if (instance == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false;
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(path, 0, 80);
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
        return instance.dispatchGesture(gesture, null, null);
    }

    // --- SCROLL / SWIPE ---
    public static boolean scroll(String direction) {
        if (instance == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false;
        DisplayMetrics dm = instance.getResources().getDisplayMetrics();
        float w = dm.widthPixels;
        float h = dm.heightPixels;
        float sx = w * 0.5f, sy = h * 0.7f, ex = w * 0.5f, ey = h * 0.25f;

        switch (direction.toLowerCase()) {
            case "down":
                sy = h * 0.75f; ey = h * 0.25f; break;
            case "up":
                sy = h * 0.25f; ey = h * 0.75f; break;
            case "left":
                sx = w * 0.8f; ex = w * 0.2f; sy = h * 0.5f; ey = h * 0.5f; break;
            case "right":
                sx = w * 0.2f; ex = w * 0.8f; sy = h * 0.5f; ey = h * 0.5f; break;
        }
        Path path = new Path();
        path.moveTo(sx, sy);
        path.lineTo(ex, ey);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(path, 0, 320);
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
        return instance.dispatchGesture(gesture, null, null);
    }

    // --- READ VISIBLE SCREEN TEXT ---
    public static String getScreenTextSummary() {
        if (instance == null) return "";
        AccessibilityNodeInfo root = instance.getRootInActiveWindow();
        if (root == null) return "";
        StringBuilder sb = new StringBuilder();
        instance.collectScreenText(root, sb, 0);
        return sb.toString();
    }

    private void collectScreenText(AccessibilityNodeInfo node, StringBuilder sb, int depth) {
        if (node == null || depth > 12 || sb.length() > 1500) return;
        CharSequence t = node.getText();
        CharSequence d = node.getContentDescription();
        if (t != null && t.length() > 0) sb.append(t).append(" | ");
        else if (d != null && d.length() > 0) sb.append(d).append(" | ");
        for (int i = 0; i < node.getChildCount(); i++) {
            collectScreenText(node.getChild(i), sb, depth + 1);
        }
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        super.onDestroy();
        instance = null;
    }
}
