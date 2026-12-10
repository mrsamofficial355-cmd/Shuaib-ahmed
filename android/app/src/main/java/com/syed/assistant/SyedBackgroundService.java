package com.syed.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SyedBackgroundService extends Service {
    public static boolean isRunning = false;
    private WindowManager windowManager;
    private TextView floatingOrb;
    private SpeechRecognizer speechRecognizer;
    private TextToSpeech tts;
    private Handler handler = new Handler(Looper.getMainLooper());
    private boolean isListening = false;
    private boolean isSpeakingNow = false;
    private boolean awaitingCommand = false;
    private static final String CHANNEL_ID = "SYED_JARVIS_CHANNEL";

    @Override
    public void onCreate() {
        super.onCreate();
        isRunning = true;
        createNotificationChannel();
        startForeground(1001, buildNotification("SYED Active • 'Hey Syed' bolkar control karein"));

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(new Locale("en", "IN"));
                tts.setSpeechRate(0.92f);
                tts.setPitch(0.95f);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                        isSpeakingNow = true;
                        handler.post(() -> stopListeningNow());
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        isSpeakingNow = false;
                        if (isRunning) handler.postDelayed(() -> startListeningLoop(), 700);
                    }

                    @Override
                    public void onError(String utteranceId) {
                        isSpeakingNow = false;
                        if (isRunning) handler.postDelayed(() -> startListeningLoop(), 700);
                    }
                });
            }
        });

        setupFloatingBubble();
        setupRecognizer();
        handler.postDelayed(this::startListeningLoop, 1500);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "SYED Background Assistant", NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String text) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? new Notification.Builder(this, CHANNEL_ID)
            : new Notification.Builder(this);

        return builder
            .setContentTitle("SYED AI Online")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pi)
            .setOngoing(true)
            .build();
    }

    private void setupFloatingBubble() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            return;
        }
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        floatingOrb = new TextView(this);
        floatingOrb.setText("S");
        floatingOrb.setTextColor(Color.parseColor("#00E5FF"));
        floatingOrb.setTextSize(18f);
        floatingOrb.setGravity(Gravity.CENTER);

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.parseColor("#CC07131E"));
        circle.setStroke(4, Color.parseColor("#00E5FF"));
        floatingOrb.setBackground(circle);

        int layoutFlag = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;

        final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
            125, 125, layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.END;
        params.x = 24;
        params.y = 320;

        floatingOrb.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float initialTouchX, initialTouchY;
            private long touchStartTime;
            private long lastTapTime = 0;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x;
                        initialY = params.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        touchStartTime = System.currentTimeMillis();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.x = initialX - (int) (event.getRawX() - initialTouchX);
                        params.y = initialY + (int) (event.getRawY() - initialTouchY);
                        windowManager.updateViewLayout(floatingOrb, params);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (System.currentTimeMillis() - touchStartTime < 250) {
                            long now = System.currentTimeMillis();
                            if (now - lastTapTime < 450) {
                                // Double-tap on S bubble = Return to SYED app immediately
                                Intent backToSyed = new Intent(SyedBackgroundService.this, MainActivity.class);
                                backToSyed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                                startActivity(backToSyed);
                                speak("Wapas aa gaya Boss.");
                            } else {
                                // Single-tap on S bubble = Listen for command
                                awaitingCommand = true;
                                speak("Ji Boss?");
                            }
                            lastTapTime = now;
                        }
                        return true;
                }
                return false;
            }
        });

        try {
            windowManager.addView(floatingOrb, params);
        } catch (Exception ignored) {}
    }

    private void setupRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return;
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) { isListening = true; }
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {}
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() { isListening = false; }

            @Override
            public void onError(int error) {
                isListening = false;
                if (isRunning && !isSpeakingNow) {
                    handler.postDelayed(() -> startListeningLoop(), 900);
                }
            }

            @Override
            public void onResults(Bundle results) {
                isListening = false;
                if (isSpeakingNow) return;
                ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (list != null && !list.isEmpty()) {
                    processGlobalVoiceCommand(list.get(0));
                }
                if (isRunning && !isSpeakingNow) {
                    handler.postDelayed(() -> startListeningLoop(), 1000);
                }
            }

            @Override public void onPartialResults(Bundle partialResults) {}
            @Override public void onEvent(int eventType, Bundle params) {}
        });
    }

    private void stopListeningNow() {
        try {
            if (speechRecognizer != null) {
                speechRecognizer.cancel();
                isListening = false;
            }
        } catch (Exception ignored) {}
    }

    private void startListeningLoop() {
        if (!isRunning || speechRecognizer == null || isListening || isSpeakingNow) return;
        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN");
            speechRecognizer.startListening(intent);
        } catch (Exception ignored) {}
    }

    private void speak(String msg) {
        try {
            if (tts != null) {
                isSpeakingNow = true;
                stopListeningNow();
                tts.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "BG_UTTERANCE");
            }
        } catch (Exception ignored) {}
    }

    private void processGlobalVoiceCommand(String raw) {
        String lower = raw.toLowerCase().trim();
        // Khud ki awaaz ko ignore karein
        if (lower.equals("ji boss") || lower.contains("wapas aa gaya") || lower.contains("bubble on")) return;

        boolean hasWakeWord = lower.matches(".*\\b(syed|sayed|said|saied)\\b.*");
        if (!hasWakeWord && !awaitingCommand) return;

        String cmd = lower
            .replaceAll("^(hey|hi|hii|ok|okay|hello|a)?\\s*(syed|sayed|said|saied)[,\\s]*", "")
            .trim();

        if (cmd.isEmpty()) {
            awaitingCommand = true;
            speak("Ji Boss?");
            return;
        }
        awaitingCommand = false;

        // 1. Close app / Go Home / Return to SYED
        if (cmd.startsWith("close ") || cmd.contains("band karo") || cmd.contains("wapas aao") || cmd.contains("open syed") || cmd.contains("back to syed")) {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(home);

            handler.postDelayed(() -> {
                Intent backToSyed = new Intent(this, MainActivity.class);
                backToSyed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                startActivity(backToSyed);
                speak("Wapas aa gaya Boss.");
            }, 350);
            return;
        }

        // 2. Flashlight
        if (cmd.contains("flashlight") || cmd.contains("torch")) {
            try {
                CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                boolean turnOn = cmd.contains("on") || cmd.contains("chalu");
                cm.setTorchMode(cm.getCameraIdList()[0], turnOn);
                speak(turnOn ? "Flashlight on Boss." : "Flashlight off Boss.");
            } catch (Exception ignored) {}
            return;
        }

        // 3. Direct Call
        if (cmd.startsWith("call ")) {
            String target = cmd.replaceFirst("^call\\s+", "").trim();
            String num = findContactNumber(target);
            if (num != null) {
                Intent call = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + num));
                call.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(call);
                speak("Calling " + target + " Boss.");
            } else {
                speak(target + " ka number nahi mila Boss.");
            }
            return;
        }

        // 4. Open Any App (e.g. "Hey Syed open YouTube")
        if (cmd.startsWith("open ")) {
            String appName = cmd.replaceFirst("^open\\s+", "").trim();
            PackageManager pm = getPackageManager();
            List<ApplicationInfo> apps = pm.getInstalledApplications(0);
            for (ApplicationInfo app : apps) {
                String label = pm.getApplicationLabel(app).toString().toLowerCase();
                if (label.contains(appName) || label.replace(" ", "").contains(appName.replace(" ", ""))) {
                    Intent launch = pm.getLaunchIntentForPackage(app.packageName);
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(launch);
                        speak("Opening " + appName + " Boss.");
                        return;
                    }
                }
            }
            speak(appName + " nahi mila Boss.");
            return;
        }

        // 5. Baaki sawalon ke liye SYED ko saamne laakar bhej dein
        Intent openSyed = new Intent(this, MainActivity.class);
        openSyed.putExtra("VOICE_QUERY", cmd);
        openSyed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(openSyed);
    }

    private String findContactNumber(String query) {
        String digits = query.replaceAll("[^0-9+]", "");
        if (digits.length() >= 7) return digits;
        try {
            Cursor c = getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                new String[]{"%" + query + "%"}, null
            );
            if (c != null) {
                if (c.moveToFirst()) {
                    String n = c.getString(0);
                    c.close();
                    return n;
                }
                c.close();
            }
        } catch (Exception ignored) {}
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        stopListeningNow();
        try {
            if (windowManager != null && floatingOrb != null) windowManager.removeView(floatingOrb);
            if (speechRecognizer != null) speechRecognizer.destroy();
            if (tts != null) { tts.stop(); tts.shutdown(); }
        } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
