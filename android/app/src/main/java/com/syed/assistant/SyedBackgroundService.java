package com.syed.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentUris;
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
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.SpeechService;

public class SyedBackgroundService extends Service implements org.vosk.android.RecognitionListener {

    public static boolean isRunning = false;
    private WindowManager windowManager;
    private TextView floatingOrb;
    private SpeechRecognizer speechRecognizer;
    private TextToSpeech tts;
    private Handler handler = new Handler(Looper.getMainLooper());
    private boolean isListening = false;
    private boolean isSpeakingNow = false;
    private boolean awaitingCommand = false;
    private static final String CHANNEL_ID = "SYED_BG_CHANNEL";
    private static final String MODEL_FOLDER = "vosk-model-small-hi-0.22";

    private Model voskModel;
    private SpeechService voskSpeechService;
    private boolean usingVosk = false;

    @Override
    public void onCreate() {
        super.onCreate();
        isRunning = true;
        createNotificationChannel();
        startForeground(1001, buildNotification("SYED Active • 'Syed' bolkar control karein"));

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.UK);
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && tts.getVoices() != null) {
                        Voice selectedMale = null;
                        for (Voice v : tts.getVoices()) {
                            String name = v.getName().toLowerCase();
                            if (v.getLocale() != null && "en".equals(v.getLocale().getLanguage()) && !v.isNetworkConnectionRequired()) {
                                if (name.contains("rjs") || name.contains("gbd") || name.contains("male") || name.contains("iol") || name.contains("tpd")) {
                                    selectedMale = v;
                                    if ("GB".equalsIgnoreCase(v.getLocale().getCountry())) break;
                                }
                            }
                        }
                        if (selectedMale != null) tts.setVoice(selectedMale);
                    }
                } catch (Exception ignored) {}
                tts.setSpeechRate(0.95f);
                tts.setPitch(0.82f);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                        isSpeakingNow = true;
                        handler.post(() -> pauseAllListening());
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        isSpeakingNow = false;
                        if (isRunning) handler.postDelayed(() -> resumeAllListening(), 450);
                    }

                    @Override
                    public void onError(String utteranceId) {
                        isSpeakingNow = false;
                        if (isRunning) handler.postDelayed(() -> resumeAllListening(), 450);
                    }
                });
            }
        });

        setupFloatingBubble();
        initBackgroundListener();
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
            .setContentTitle("SYED Online")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pi)
            .setOngoing(true)
            .build();
    }

    private void setupFloatingBubble() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) return;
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
                                Intent backToSyed = new Intent(SyedBackgroundService.this, MainActivity.class);
                                backToSyed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                                startActivity(backToSyed);
                                speak("Vapas aa gaya Boss.");
                            } else {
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

    private void initBackgroundListener() {
        File modelDir = new File(getFilesDir(), MODEL_FOLDER);
        if (modelDir.exists() && modelDir.isDirectory()) {
            new Thread(() -> {
                try {
                    voskModel = new Model(modelDir.getAbsolutePath());
                    Recognizer rec = new Recognizer(voskModel, 16000.0f);
                    voskSpeechService = new SpeechService(rec, 16000.0f);
                    usingVosk = true;
                    handler.post(() -> {
                        if (!isSpeakingNow && isRunning) {
                            voskSpeechService.startListening(SyedBackgroundService.this);
                        }
                    });
                } catch (Exception e) {
                    usingVosk = false;
                    handler.post(() -> {
                        setupFallbackRecognizer();
                        startListeningLoop();
                    });
                }
            }).start();
        } else {
            setupFallbackRecognizer();
            handler.postDelayed(this::startListeningLoop, 800);
        }
    }

    private void pauseAllListening() {
        if (usingVosk && voskSpeechService != null) {
            try { voskSpeechService.setPause(true); } catch (Exception ignored) {}
        }
        stopListeningNow();
    }

    private void resumeAllListening() {
        if (usingVosk && voskSpeechService != null) {
            try { voskSpeechService.setPause(false); } catch (Exception ignored) {}
        } else {
            startListeningLoop();
        }
    }

    // Vosk continuous offline callbacks (works across YouTube, apps, and background without beep loops)
    @Override
    public void onPartialResult(String hypothesis) {
        try {
            String partial = new JSONObject(hypothesis).optString("partial", "").trim();
            if (!partial.isEmpty() && !awaitingCommand && containsWakeWord(partial)) {
                awaitingCommand = true;
                speak("Ji Boss?");
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onResult(String hypothesis) {
        try {
            String text = new JSONObject(hypothesis).optString("text", "").trim();
            if (!text.isEmpty()) {
                processGlobalVoiceCommand(text);
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onFinalResult(String hypothesis) {
        onResult(hypothesis);
    }

    @Override
    public void onError(Exception e) {
        if (isRunning && usingVosk && voskSpeechService != null) {
            handler.postDelayed(() -> {
                try { voskSpeechService.startListening(SyedBackgroundService.this); } catch (Exception ignored) {}
            }, 800);
        }
    }

    @Override
    public void onTimeout() {
        if (isRunning && usingVosk && voskSpeechService != null) {
            try { voskSpeechService.startListening(SyedBackgroundService.this); } catch (Exception ignored) {}
        }
    }

    // Fallback Android SpeechRecognizer if Vosk model not downloaded yet
    private void setupFallbackRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return;
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) { isListening = true; }
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {}
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() { isListening = false; }
            @Override public void onError(int error) {
                isListening = false;
                if (isRunning && !isSpeakingNow && !usingVosk) {
                    handler.postDelayed(() -> startListeningLoop(), 800);
                }
            }
            @Override public void onResults(Bundle results) {
                isListening = false;
                if (isSpeakingNow) return;
                ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (list != null && !list.isEmpty()) {
                    processGlobalVoiceCommand(list.get(0));
                }
                if (isRunning && !isSpeakingNow && !usingVosk) {
                    handler.postDelayed(() -> startListeningLoop(), 700);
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
        if (usingVosk || !isRunning || speechRecognizer == null || isListening || isSpeakingNow) return;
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
                pauseAllListening();
                tts.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "BG_UTTERANCE");
            }
        } catch (Exception ignored) {}
    }

    private boolean containsWakeWord(String lower) {
        return lower.matches(".*\\b(syed|sayed|said|saied|syad)\\b.*") || lower.contains("सैयद");
    }

    private void processGlobalVoiceCommand(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT).trim();
        if (lower.equals("ji boss") || lower.contains("vapas aa gaya") || lower.contains("bubble on")) return;

        boolean hasWakeWord = containsWakeWord(lower);
        if (!hasWakeWord && !awaitingCommand) return;

        String cmd = lower
            .replaceAll("^(hey|hi|hii|ok|okay|hello|ji)\\s*(syed|sayed|said|saied|syad|सैयद)[,\\s]*", "")
            .replaceAll("^(syed|sayed|said|saied|syad|सैयद)[,\\s]*", "")
            .trim();

        if (cmd.isEmpty()) {
            awaitingCommand = true;
            speak("Ji Boss?");
            return;
        }
        awaitingCommand = false;

        // 1. Instant Screen Lock ("Syed mobile lock kardo")
        if ((cmd.contains("lock") && (cmd.contains("mobile") || cmd.contains("phone") || cmd.contains("screen") || cmd.contains("kar"))) || cmd.equals("lock")) {
            if (SyedAccessibilityService.lockDeviceNow()) {
                return;
            } else {
                speak("Boss, Accessibility mein SYED on kar dein, phir 1 second mein phone lock hoga.");
                Intent accIntent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                accIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(accIntent);
                return;
            }
        }

        // 2. Gallery Latest Photo -> WhatsApp Auto-Send ("gallery ki pehli photo whatsapp mein [name] ko send kardo")
        if ((cmd.contains("photo") || cmd.contains("image") || cmd.contains("pic") || cmd.contains("gallery"))
            && (cmd.contains("whatsapp") || cmd.contains("send") || cmd.contains("bhej"))) {
            String contactQuery = extractContactNameFromPhotoCmd(cmd);
            if (contactQuery.isEmpty()) {
                speak("Boss, kis insaan ko photo bhejni hai naam batayein.");
                return;
            }
            sendLatestGalleryPhotoToWhatsApp(contactQuery);
            return;
        }

        // 3. Close app / Go Home / Return to SYED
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

        // 4. Flashlight
        if (cmd.contains("flashlight") || cmd.contains("torch")) {
            try {
                CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                boolean turnOn = cmd.contains("on") || cmd.contains("chalu");
                cm.setTorchMode(cm.getCameraIdList()[0], turnOn);
                speak(turnOn ? "Flashlight on Boss." : "Flashlight off Boss.");
            } catch (Exception ignored) {}
            return;
        }

        // 5. Direct Call
        if (cmd.startsWith("call ")) {
            String target = cmd.replaceFirst("call\\s+", "").trim();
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

        // 6. Open Any App
        if (cmd.startsWith("open ")) {
            String appName = cmd.replaceFirst("open\\s+", "").trim();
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

        // 7. Forward remaining questions to MainActivity
        Intent openSyed = new Intent(this, MainActivity.class);
        openSyed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        openSyed.putExtra("VOICE_QUERY", cmd);
        startActivity(openSyed);
    }

    private String extractContactNameFromPhotoCmd(String cmd) {
        String cleaned = cmd
            .replaceAll("gallery\\s*(may|mein|me|ki|ka)?", " ")
            .replaceAll("(jo\\s*)?(pehli|first|latest|last|nayi)\\s*(photo|image|pic)\\s*(hai|ko)?", " ")
            .replaceAll("(usko|isko|use|ise)?\\s*whatsapp\\s*(may|mein|me|par|pe)?", " ")
            .replaceAll("(is\\s*insaan|insaan|contact|number)?\\s*(ko|to)\\s*(send|bhej)\\s*(kardo|kar\\s*do|de|do)?", " ")
            .replaceAll("(send|bhej)\\s*(kardo|kar\\s*do|de|do)?", " ")
            .replaceAll("\\s+", " ")
            .trim();
        return cleaned;
    }

    private Uri getLatestGalleryImageUri() {
        Uri collection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            ? MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String[] projection = new String[]{MediaStore.Images.Media._ID};
        try (Cursor cursor = getContentResolver().query(
            collection, projection, null, null, MediaStore.Images.Media.DATE_ADDED + " DESC"
        )) {
            if (cursor != null && cursor.moveToFirst()) {
                long id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID));
                return ContentUris.withAppendedId(collection, id);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private void sendLatestGalleryPhotoToWhatsApp(String contactQuery) {
        Uri latestPhoto = getLatestGalleryImageUri();
        if (latestPhoto == null) {
            speak("Boss, gallery mein koi photo nahi mili.");
            return;
        }
        String rawNum = findContactNumber(contactQuery);
        if (rawNum == null) {
            speak("Boss, " + contactQuery + " ka number contacts mein nahi mila.");
            return;
        }
        String digits = rawNum.replaceAll("[^0-9]", "");
        if (digits.length() == 10) digits = "91" + digits;

        try {
            Intent waIntent = new Intent(Intent.ACTION_SEND);
            waIntent.setType("image/*");
            waIntent.setPackage("com.whatsapp");
            waIntent.putExtra(Intent.EXTRA_STREAM, latestPhoto);
            waIntent.putExtra("jid", digits + "@s.whatsapp.net");
            waIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);

            SyedAccessibilityService.armWhatsAppAutoSend();
            startActivity(waIntent);
            speak("Photo " + contactQuery + " ko WhatsApp par bhej raha hoon Boss.");
        } catch (Exception e) {
            speak("Boss, WhatsApp open nahi ho paya.");
        }
    }

    private String findContactNumber(String query) {
        String digits = query.replaceAll("[^0-9+]", "");
        if (digits.length() >= 7) return digits;
        try (Cursor c = getContentResolver().query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
            new String[]{"%" + query + "%"}, null
        )) {
            if (c != null && c.moveToFirst()) {
                return c.getString(0);
            }
        } catch (Exception ignored) {}
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        isRunning = false;
        stopListeningNow();
        try {
            if (voskSpeechService != null) {
                voskSpeechService.stop();
                voskSpeechService.shutdown();
            }
            if (voskModel != null) voskModel.close();
            if (windowManager != null && floatingOrb != null) windowManager.removeView(floatingOrb);
            if (speechRecognizer != null) speechRecognizer.destroy();
            if (tts != null) { tts.stop(); tts.shutdown(); }
        } catch (Exception ignored) {}
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
