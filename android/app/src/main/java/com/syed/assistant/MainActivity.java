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
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.telephony.SmsManager;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private WebView webView;
    private TextToSpeech tts;
    private SpeechRecognizer speechRecognizer;
    private boolean wakeWordMode = false;
    private boolean manualMicActive = false;
    private boolean isListening = false;
    private Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final int VOICE_REQ = 101;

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
                    Manifest.permission.SEND_SMS
                }, 1);
            }
        } catch (Exception ignored) {}

        try {
            tts = new TextToSpeech(this, status -> {
                if (status == TextToSpeech.SUCCESS) {
                    tts.setLanguage(new Locale("en", "IN"));
                    tts.setSpeechRate(1.05f);
                }
            });
        } catch (Exception ignored) {}

        setupSpeechRecognizer();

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
                    stopListeningInternal();
                    manualMicActive = true;
                    if (speechRecognizer != null) {
                        startListeningInternal();
                    } else {
                        launchFallbackVoiceDialog();
                    }
                });
            }

            @JavascriptInterface
            public void stopVoice() {
                runOnUiThread(() -> {
                    manualMicActive = false;
                    stopListeningInternal();
                });
            }

            @JavascriptInterface
            public void setWakeWordMode(boolean enabled) {
                runOnUiThread(() -> {
                    wakeWordMode = enabled;
                    if (enabled && !manualMicActive) {
                        startListeningInternal();
                    } else if (!enabled && !manualMicActive) {
                        stopListeningInternal();
                    }
                });
            }

            @JavascriptInterface
            public void speak(String text) {
                try {
                    if (tts != null) {
                        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "SYED_TTS");
                    }
                } catch (Exception ignored) {}
            }

            @JavascriptInterface
            public void stopSpeaking() {
                try {
                    if (tts != null) tts.stop();
                } catch (Exception ignored) {}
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
                    if (number == null) {
                        return "Boss, '" + target + "' ka number contacts mein nahi mila.";
                    }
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
                    if (number == null) {
                        return "Boss, '" + target + "' ka number nahi mila.";
                    }
                    SmsManager smsManager = SmsManager.getDefault();
                    smsManager.sendTextMessage(number, null, message, null, null);
                    return "SMS bhej diya hai " + target + " ko Boss.";
                } catch (Exception e) {
                    try {
                        String number = findNumberFromContacts(target);
                        Intent smsIntent = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + number));
                        smsIntent.putExtra("sms_body", message);
                        smsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(smsIntent);
                        return "SMS app khol diya hai Boss.";
                    } catch (Exception ex) {
                        return "SMS send nahi ho paya Boss.";
                    }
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
                        case "wifi":
                            intent = new Intent(Settings.ACTION_WIFI_SETTINGS);
                            break;
                        case "bluetooth":
                            intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                            break;
                        case "hotspot":
                            intent = new Intent(Settings.ACTION_WIRELESS_SETTINGS);
                            break;
                        case "location":
                            intent = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                            break;
                        case "battery_saver":
                            intent = new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS);
                            break;
                        case "settings":
                            intent = new Intent(Settings.ACTION_SETTINGS);
                            break;
                        case "camera":
                            intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                            break;
                        case "calculator":
                            intent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR);
                            break;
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
    }

    private void launchFallbackVoiceDialog() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN");
        try {
            startActivityForResult(intent, VOICE_REQ);
        } catch (Exception e) {
            manualMicActive = false;
            webView.evaluateJavascript("onVoiceError()", null);
        }
    }

    private String findNumberFromContacts(String query) {
        String cleanDigits = query.replaceAll("[^0-9+]", "");
        if (cleanDigits.length() >= 7) {
            return cleanDigits;
        }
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

    private void setupSpeechRecognizer() {
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return;
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    isListening = true;
                    if (manualMicActive) {
                        webView.evaluateJavascript("onVoiceReady()", null);
                    }
                }

                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() { isListening = false; }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    ArrayList<String> partial = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (partial != null && !partial.isEmpty()) {
                        String liveText = escapeJs(partial.get(0));
                        if (manualMicActive) {
                            // Bolte waqt live text seedha input box mein dikhayega
                            webView.evaluateJavascript("onVoicePartial('" + liveText + "')", null);
                        }
                    }
                }

                @Override
                public void onError(int error) {
                    isListening = false;
                    if (manualMicActive) {
                        manualMicActive = false;
                        // Agar error 7 (no match) ya client error aaye toh fallback dialog ya clean reset
                        if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT) {
                            launchFallbackVoiceDialog();
                        } else {
                            webView.evaluateJavascript("onVoiceError()", null);
                        }
                    } else if (wakeWordMode) {
                        mainHandler.postDelayed(() -> startListeningInternal(), 800);
                    }
                }

                @Override
                public void onResults(Bundle results) {
                    isListening = false;
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        String spoken = escapeJs(matches.get(0));
                        if (manualMicActive) {
                            manualMicActive = false;
                            webView.evaluateJavascript("onVoiceResult('" + spoken + "')", null);
                        } else {
                            webView.evaluateJavascript("onWakeSpeech('" + spoken + "')", null);
                        }
                    } else if (manualMicActive) {
                        manualMicActive = false;
                        webView.evaluateJavascript("onVoiceError()", null);
                    }

                    if (wakeWordMode && !manualMicActive) {
                        mainHandler.postDelayed(() -> startListeningInternal(), 900);
                    }
                }

                @Override public void onEvent(int eventType, Bundle params) {}
            });
        } catch (Exception ignored) {}
    }

    private void startListeningInternal() {
        if (speechRecognizer == null || isListening) return;
        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN");
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L);
            speechRecognizer.startListening(intent);
        } catch (Exception e) {
            if (manualMicActive) {
                manualMicActive = false;
                launchFallbackVoiceDialog();
            }
        }
    }

    private void stopListeningInternal() {
        try {
            if (speechRecognizer != null) {
                speechRecognizer.cancel();
                isListening = false;
            }
        } catch (Exception ignored) {}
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
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VOICE_REQ && resultCode == RESULT_OK && data != null) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) {
                String text = escapeJs(results.get(0));
                webView.evaluateJavascript("onVoiceResult('" + text + "')", null);
                return;
            }
        }
        webView.evaluateJavascript("onVoiceError()", null);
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
        manualMicActive = false;
        stopListeningInternal();
        if (speechRecognizer != null) speechRecognizer.destroy();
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
