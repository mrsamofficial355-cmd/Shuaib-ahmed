package com.syed.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.telephony.SmsManager;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.RecognitionListener;
import org.vosk.android.SpeechService;

public class MainActivity extends Activity implements RecognitionListener {
    private WebView webView;
    private TextToSpeech tts;
    private Model voskModel;
    private SpeechService speechService;
    private boolean isModelReady = false;
    private boolean isDownloadingModel = false;
    private boolean wakeWordMode = false;
    private boolean continuousMic = false;
    private boolean isTtsSpeaking = false;
    private Handler mainHandler = new Handler(Looper.getMainLooper());

    private static final String MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip";
    private static final String MODEL_FOLDER = "vosk-model-small-hi-0.22";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                requestPermissions(new String[]{
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.CAMERA,
                    Manifest.permission.CALL_PHONE,
                    Manifest.permission.READ_CONTACTS,
                    Manifest.permission.SEND_SMS,
                    Manifest.permission.POST_NOTIFICATIONS
                }, 1);
            }
        } catch (Exception ignored) {}

        initCleanTts();

        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        webView.setWebChromeClient(new WebChromeClient());

        webView.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public String toggleBackgroundMode(boolean enable) {
                if (enable) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(MainActivity.this)) {
                        runOnUiThread(() -> {
                            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
                            startActivity(intent);
                        });
                        return "Pehle Display over other apps allow karein Boss, phir dubara BG button dabayein.";
                    }
                    runOnUiThread(() -> {
                        stopCustomVoskMic();
                        Intent svc = new Intent(MainActivity.this, SyedBackgroundService.class);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            startForegroundService(svc);
                        } else {
                            startService(svc);
                        }
                    });
                    return "Floating S Bubble ON ho gaya hai Boss!";
                } else {
                    runOnUiThread(() -> stopService(new Intent(MainActivity.this, SyedBackgroundService.class)));
                    return "Background Mode OFF Boss.";
                }
            }

            @JavascriptInterface
            public void startVoice() {
                runOnUiThread(() -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                        checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
                        webView.evaluateJavascript("onVoiceError()", null);
                        return;
                    }
                    stopService(new Intent(MainActivity.this, SyedBackgroundService.class));
                    continuousMic = true;
                    isTtsSpeaking = false;
                    if (tts != null) tts.stop();

                    if (!isModelReady) {
                        initOfflineVoskModel(true);
                    } else {
                        startCustomVoskMic();
                    }
                });
            }

            @JavascriptInterface
            public void stopVoice() {
                runOnUiThread(() -> {
                    continuousMic = false;
                    stopCustomVoskMic();
                });
            }

            @JavascriptInterface
            public void pauseMicForSpeech(boolean pause) {
                runOnUiThread(() -> {
                    isTtsSpeaking = pause;
                    if (speechService != null) {
                        speechService.setPause(pause);
                    }
                });
            }

            @JavascriptInterface
            public void setWakeWordMode(boolean enabled) {
                runOnUiThread(() -> {
                    wakeWordMode = enabled;
                    if (enabled && !continuousMic) {
                        if (!isModelReady) initOfflineVoskModel(true);
                        else startCustomVoskMic();
                    } else if (!enabled && !continuousMic) {
                        stopCustomVoskMic();
                    }
                });
            }

            @JavascriptInterface
            public void speak(String text) {
                runOnUiThread(() -> {
                    try {
                        if (tts != null) {
                            isTtsSpeaking = true;
                            if (speechService != null) speechService.setPause(true);
                            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "SYED_UTTERANCE");
                        }
                    } catch (Exception ignored) {}
                });
            }

            @JavascriptInterface
            public void stopSpeaking() {
                runOnUiThread(() -> {
                    try {
                        if (tts != null) tts.stop();
                        isTtsSpeaking = false;
                        if (speechService != null && (continuousMic || wakeWordMode)) {
                            speechService.setPause(false);
                        }
                    } catch (Exception ignored) {}
                });
            }

            @JavascriptInterface
            public String setTorch(boolean state) {
                try {
                    CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                    String cameraId = cm.getCameraIdList()[0];
                    cm.setTorchMode(cameraId, state);
                    return state ? "Flashlight on kar di hai Boss." : "Flashlight off kar di hai Boss.";
                } catch (Exception e) {
                    return "Flashlight control available nahi hai Boss.";
                }
            }

            @JavascriptInterface
            public int getBattery() {
                try {
                    IntentFilter ifilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
                    Intent batteryStatus = registerReceiver(null, ifilter);
                    int level = batteryStatus != null ? batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
                    int scale = batteryStatus != null ? batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1) : -1;
                    return (level >= 0 && scale > 0) ? (int) ((level / (float) scale) * 100) : -1;
                } catch (Exception e) {
                    return -1;
                }
            }

            @JavascriptInterface
            public String makeCall(String target) {
                try {
                    String number = findNumberFromContacts(target);
                    if (number == null) return "Boss, '" + target + "' ka number contacts mein nahi mila.";
                    Intent callIntent = new Intent(Intent.ACTION_CALL);
                    callIntent.setData(Uri.parse("tel:" + number));
                    callIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(callIntent);
                    return "Calling " + target + " Boss.";
                } catch (Exception e) {
                    return "Call permission allow karein Boss.";
                }
            }

            @JavascriptInterface
            public String sendSms(String target, String message) {
                try {
                    String number = findNumberFromContacts(target);
                    if (number == null) return "Boss, '" + target + "' ka number nahi mila.";
                    SmsManager smsManager = SmsManager.getDefault();
                    smsManager.sendTextMessage(number, null, message, null, null);
                    return "SMS bhej diya hai " + target + " ko Boss.";
                } catch (Exception e) {
                    return "SMS send nahi ho paya Boss.";
                }
            }

            @JavascriptInterface
            public String setAlarm(int hour, int minute, String label) {
                try {
                    Intent intent = new Intent(AlarmClock.ACTION_SET_ALARM);
                    intent.putExtra(AlarmClock.EXTRA_HOUR, hour);
                    intent.putExtra(AlarmClock.EXTRA_MINUTES, minute);
                    intent.putExtra(AlarmClock.EXTRA_MESSAGE, label);
                    intent.putExtra(AlarmClock.EXTRA_SKIP_UI, true);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    return String.format(Locale.US, "Alarm set kar diya hai %02d:%02d ke liye Boss.", hour, minute);
                } catch (Exception e) {
                    return "Alarm set nahi ho paya Boss.";
                }
            }

            @JavascriptInterface
            public String setTimer(int seconds, String label) {
                try {
                    Intent intent = new Intent(AlarmClock.ACTION_SET_TIMER);
                    intent.putExtra(AlarmClock.EXTRA_LENGTH, seconds);
                    intent.putExtra(AlarmClock.EXTRA_MESSAGE, label);
                    intent.putExtra(AlarmClock.EXTRA_SKIP_UI, true);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    return "Timer set kar diya hai Boss.";
                } catch (Exception e) {
                    return "Timer set nahi ho paya Boss.";
                }
            }

            @JavascriptInterface
            public String controlDevice(String type, String value) {
                try {
                    AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                    switch (type) {
                        case "volume_up":
                            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
                            return "Volume badha diya hai Boss.";
                        case "volume_down":
                            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
                            return "Volume kam kar diya hai Boss.";
                        case "volume_max":
                            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI);
                            return "Volume full kar diya hai Boss.";
                        case "mute":
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI);
                            return "Phone mute kar diya hai Boss.";
                        case "brightness_max":
                            runOnUiThread(() -> {
                                WindowManager.LayoutParams lp = getWindow().getAttributes();
                                lp.screenBrightness = 1.0f;
                                getWindow().setAttributes(lp);
                            });
                            return "Screen brightness full kar di hai Boss.";
                        case "brightness_low":
                            runOnUiThread(() -> {
                                WindowManager.LayoutParams lp = getWindow().getAttributes();
                                lp.screenBrightness = 0.15f;
                                getWindow().setAttributes(lp);
                            });
                            return "Screen brightness low kar di hai Boss.";
                        case "media_play_pause":
                            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                            return "Media toggle kar diya hai Boss.";
                        case "media_next":
                            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT));
                            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_NEXT));
                            return "Next track laga diya hai Boss.";
                    }
                    return "Done Boss.";
                } catch (Exception e) {
                    return "Device control error Boss.";
                }
            }

            @JavascriptInterface
            public String openSystemAction(String action) {
                try {
                    Intent intent = null;
                    switch (action) {
                        case "wifi": intent = new Intent(Settings.ACTION_WIFI_SETTINGS); break;
                        case "bluetooth": intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS); break;
                        case "hotspot": intent = new Intent(Settings.ACTION_WIRELESS_SETTINGS); break;
                        case "location": intent = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS); break;
                        case "battery_saver": intent = new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS); break;
                        case "settings": intent = new Intent(Settings.ACTION_SETTINGS); break;
                        case "camera": intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE); break;
                        case "calculator": intent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR); break;
                        default:
                            PackageManager pm = getPackageManager();
                            List<ApplicationInfo> apps = pm.getInstalledApplications(0);
                            for (ApplicationInfo app : apps) {
                                String label = pm.getApplicationLabel(app).toString().toLowerCase();
                                if (label.contains(action.toLowerCase())) {
                                    intent = pm.getLaunchIntentForPackage(app.packageName);
                                    if (intent != null) break;
                                }
                            }
                            break;
                    }
                    if (intent != null) {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(intent);
                        return "Opening " + action + " Boss.";
                    }
                    return action + " app phone mein nahi mila Boss.";
                } catch (Exception e) {
                    return "Action open nahi ho paya Boss.";
                }
            }
        }, "Android");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                view.loadUrl("file:///android_asset/chat.html");
            }
        });

        if (isOnline()) {
            webView.loadUrl("https://mrsamofficial355-cmd.github.io/Shuaib-ahmed/chat.html");
        } else {
            webView.loadUrl("file:///android_asset/chat.html");
        }

        setContentView(webView);
        initOfflineVoskModel(false);
    }

    
    @android.webkit.JavascriptInterface
    
    @android.webkit.JavascriptInterface
    public String executeActionJson(String jsonStr) {
        try {
            org.json.JSONObject obj = new org.json.JSONObject(jsonStr);
            String action = obj.optString("action", "").toLowerCase().trim();
            String target = obj.optString("target", "").trim();
            String text = obj.optString("text", "").trim();
            String dir = obj.optString("direction", "down").trim();

            switch (action) {
                case "lock":
                case "home":
                case "back":
                case "recents":
                case "notifications":
                case "quick_settings":
                case "screenshot":
                    boolean okG = SyedAccessibilityService.performGlobal(action);
                    return okG ? "OK:" + action : "ERR:ACCESSIBILITY_OFF";
                case "click_text":
                    return SyedAccessibilityService.clickText(target) ? "OK:CLICK" : "ERR:NOT_FOUND";
                case "type":
                    return SyedAccessibilityService.typeText(text) ? "OK:TYPE" : "ERR:NO_INPUT";
                case "scroll":
                    return SyedAccessibilityService.scroll(dir) ? "OK:SCROLL" : "ERR:ACCESSIBILITY_OFF";
                case "tap_xy":
                    float x = (float) obj.optDouble("x", 0);
                    float y = (float) obj.optDouble("y", 0);
                    return SyedAccessibilityService.tapXY(x, y) ? "OK:TAP" : "ERR:ACCESSIBILITY_OFF";
                case "read_screen":
                    return SyedAccessibilityService.getScreenTextSummary();
                case "send_photo":
                    sendLatestPhotoWhatsApp(target);
                    return "OK:SEND_PHOTO";
                case "open_app":
                    android.content.pm.PackageManager pm = getPackageManager();
                    java.util.List<android.content.pm.ApplicationInfo> apps = pm.getInstalledApplications(0);
                    String low = target.toLowerCase();
                    for (android.content.pm.ApplicationInfo app : apps) {
                        String lbl = pm.getApplicationLabel(app).toString().toLowerCase();
                        if (lbl.contains(low) || lbl.replace(" ", "").contains(low.replace(" ", ""))) {
                            android.content.Intent li = pm.getLaunchIntentForPackage(app.packageName);
                            if (li != null) {
                                li.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(li);
                                return "OK:OPEN_APP";
                            }
                        }
                    }
                    return "ERR:APP_NOT_FOUND";
                default:
                    return "ERR:UNKNOWN_ACTION";
            }
        } catch (Exception e) {
            return "ERR:" + e.getMessage();
        }
    }

    @android.webkit.JavascriptInterface
    public boolean lockPhoneNow() {
        return SyedAccessibilityService.lockDeviceNow();
    }

    @android.webkit.JavascriptInterface
    public void sendLatestPhotoWhatsApp(String contactName) {
        Intent i = new Intent(this, SyedBackgroundService.class);
        i.setAction("ACTION_SEND_LATEST_PHOTO");
        i.putExtra("CONTACT_NAME", contactName);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            startForegroundService(i);
        } else {
            startService(i);
        }
    }

    private void initCleanTts() {
        try {
            tts = new TextToSpeech(this, status -> {
                if (status == TextToSpeech.SUCCESS) {
                    tts.setLanguage(new Locale("en", "IN"));
                    tts.setSpeechRate(0.96f);
                    tts.setPitch(1.0f);
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override
                        public void onStart(String utteranceId) {
                            isTtsSpeaking = true;
                            mainHandler.post(() -> {
                                if (speechService != null) speechService.setPause(true);
                            });
                        }

                        @Override
                        public void onDone(String utteranceId) {
                            isTtsSpeaking = false;
                            mainHandler.postDelayed(() -> {
                                if (speechService != null && (continuousMic || wakeWordMode)) {
                                    speechService.setPause(false);
                                }
                            }, 650);
                        }

                        @Override
                        public void onError(String utteranceId) {
                            isTtsSpeaking = false;
                            mainHandler.postDelayed(() -> {
                                if (speechService != null && (continuousMic || wakeWordMode)) {
                                    speechService.setPause(false);
                                }
                            }, 650);
                        }
                    });
                }
            });
        } catch (Exception ignored) {}
    }

    private void initOfflineVoskModel(boolean autoStartMicAfterLoad) {
        if (isModelReady) {
            if (autoStartMicAfterLoad) runOnUiThread(this::startCustomVoskMic);
            return;
        }
        if (isDownloadingModel) return;
        isDownloadingModel = true;

        new Thread(() -> {
            try {
                File modelDir = new File(getFilesDir(), MODEL_FOLDER);
                if (!modelDir.exists() || !new File(modelDir, "conf").exists()) {
                    runOnUiThread(() -> webView.evaluateJavascript("onVoicePartial('Downloading offline voice model (~42MB) once...')", null));
                    File zipFile = new File(getCacheDir(), "vosk_hi_model.zip");
                    URL url = new URL(MODEL_URL);
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                    conn.connect();

                    InputStream input = new BufferedInputStream(conn.getInputStream());
                    FileOutputStream output = new FileOutputStream(zipFile);
                    byte[] data = new byte[8192];
                    int count;
                    while ((count = input.read(data)) != -1) {
                        output.write(data, 0, count);
                    }
                    output.flush();
                    output.close();
                    input.close();

                    runOnUiThread(() -> webView.evaluateJavascript("onVoicePartial('Installing offline mic engine...')", null));
                    unzipFile(zipFile, getFilesDir());
                    zipFile.delete();
                }

                voskModel = new Model(modelDir.getAbsolutePath());
                isModelReady = true;
                isDownloadingModel = false;

                runOnUiThread(() -> {
                    webView.evaluateJavascript("onVoicePartial('')", null);
                    if (autoStartMicAfterLoad || continuousMic || wakeWordMode) {
                        startCustomVoskMic();
                    }
                });
            } catch (Exception e) {
                isDownloadingModel = false;
                runOnUiThread(() -> webView.evaluateJavascript("onVoicePartial('Offline mic setup ke liye 1 baar net ON karein Boss')", null));
            }
        }).start();
    }

    private void unzipFile(File zipFile, File targetDir) throws Exception {
        ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile)));
        ZipEntry ze;
        byte[] buffer = new byte[8192];
        while ((ze = zis.getNextEntry()) != null) {
            File file = new File(targetDir, ze.getName());
            if (ze.isDirectory()) {
                file.mkdirs();
            } else {
                file.getParentFile().mkdirs();
                FileOutputStream fout = new FileOutputStream(file);
                int count;
                while ((count = zis.read(buffer)) != -1) {
                    fout.write(buffer, 0, count);
                }
                fout.close();
            }
            zis.closeEntry();
        }
        zis.close();
    }

    private void startCustomVoskMic() {
        if (!isModelReady || voskModel == null) return;
        try {
            if (speechService != null) {
                speechService.stop();
                speechService.shutdown();
                speechService = null;
            }
            Recognizer rec = new Recognizer(voskModel, 16000.0f);
            speechService = new SpeechService(rec, 16000.0f);
            speechService.startListening(this);
            if (isTtsSpeaking) {
                speechService.setPause(true);
            }
            webView.evaluateJavascript("onVoiceReady()", null);
        } catch (Exception ignored) {}
    }

    private void stopCustomVoskMic() {
        try {
            if (speechService != null) {
                speechService.stop();
                speechService.shutdown();
                speechService = null;
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onPartialResult(String hypothesis) {
        if (isTtsSpeaking) return;
        try {
            JSONObject obj = new JSONObject(hypothesis);
            String partial = obj.optString("partial", "").trim();
            if (!partial.isEmpty() && continuousMic) {
                String escaped = escapeJs(partial);
                runOnUiThread(() -> webView.evaluateJavascript("onVoicePartial('" + escaped + "')", null));
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onResult(String hypothesis) {
        if (isTtsSpeaking) return;
        try {
            JSONObject obj = new JSONObject(hypothesis);
            String text = obj.optString("text", "").trim();
            if (!text.isEmpty()) {
                String escaped = escapeJs(text);
                runOnUiThread(() -> {
                    if (continuousMic) {
                        webView.evaluateJavascript("onVoiceResult('" + escaped + "')", null);
                    } else if (wakeWordMode) {
                        webView.evaluateJavascript("onWakeSpeech('" + escaped + "')", null);
                    }
                });
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onFinalResult(String hypothesis) {
        onResult(hypothesis);
    }

    @Override
    public void onError(Exception exception) {
        if (continuousMic || wakeWordMode) {
            mainHandler.postDelayed(this::startCustomVoskMic, 600);
        }
    }

    @Override
    public void onTimeout() {
        if (continuousMic || wakeWordMode) {
            startCustomVoskMic();
        }
    }

    private String findNumberFromContacts(String query) {
        String cleanDigits = query.replaceAll("[^0-9+]", "");
        if (cleanDigits.length() >= 7) return cleanDigits;
        try {
            Cursor cursor = getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                new String[]{"%" + query.trim() + "%"},
                null
            );
            if (cursor != null) {
                if (cursor.moveToFirst()) {
                    String num = cursor.getString(1);
                    cursor.close();
                    return num;
                }
                cursor.close();
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String escapeJs(String s) {
        return s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ");
    }

    private boolean isOnline() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo netInfo = cm != null ? cm.getActiveNetworkInfo() : null;
            return netInfo != null && netInfo.isConnected();
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.hasExtra("VOICE_QUERY")) {
            String q = escapeJs(intent.getStringExtra("VOICE_QUERY"));
            webView.evaluateJavascript("onVoiceResult('" + q + "')", null);
        }
    }

    @Override
    protected void onDestroy() {
        wakeWordMode = false;
        continuousMic = false;
        stopCustomVoskMic();
        if (voskModel != null) voskModel.close();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
