package com.syed.assistant;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;

public class SamAccessibilityService extends AccessibilityService {

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Screen events received by SAM
    }

    @Override
    public void onInterrupt() {
        // Service interrupted
    }

    public void goBack() {
        performGlobalAction(GLOBAL_ACTION_BACK);
    }

    public void goHome() {
        performGlobalAction(GLOBAL_ACTION_HOME);
    }

    public void openNotifications() {
        performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
    }

    public void scrollDown() {
        Path path = new Path();
        path.moveTo(500, 1200);
        path.lineTo(500, 400);

        GestureDescription gesture =
            new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(
                    path, 0, 500))
                .build();

        dispatchGesture(gesture, null, null);
    }
}
