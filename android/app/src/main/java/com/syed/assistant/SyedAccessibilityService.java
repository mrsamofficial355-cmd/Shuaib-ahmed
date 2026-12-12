package com.syed.assistant;

import android.accessibilityservice.AccessibilityService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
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

        if (tryClickSendButton(root)) {
            pendingWhatsAppAutoSend = false;
        }
    }

    private boolean tryClickSendButton(AccessibilityNodeInfo root) {
        // 1. WhatsApp standard Send button IDs
        String[] sendIds = {
            "com.whatsapp:id/send",
            "com.whatsapp.w4b:id/send"
        };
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
        // 2. Fallback by content description "Send"
        return findAndClickByDesc(root, "Send");
    }

    private boolean findAndClickByDesc(AccessibilityNodeInfo node, String targetDesc) {
        if (node == null) return false;
        CharSequence desc = node.getContentDescription();
        if (desc != null && targetDesc.equalsIgnoreCase(desc.toString().trim())) {
            if (node.isClickable() && node.isEnabled()) {
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                return true;
            }
            AccessibilityNodeInfo parent = node.getParent();
            if (parent != null && parent.isClickable()) {
                parent.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                return true;
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            if (findAndClickByDesc(node.getChild(i), targetDesc)) return true;
        }
        return false;
    }

    public static boolean lockDeviceNow() {
        if (instance != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return instance.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        }
        return false;
    }

    public static void armWhatsAppAutoSend() {
        pendingWhatsAppAutoSend = true;
        pendingSendExpiresAt = System.currentTimeMillis() + 8000;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (instance != null && pendingWhatsAppAutoSend) {
                AccessibilityNodeInfo root = instance.getRootInActiveWindow();
                if (root != null && instance.tryClickSendButton(root)) {
                    pendingWhatsAppAutoSend = false;
                }
            }
        }, 1400);
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        instance = null;
    }
}
