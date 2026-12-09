package com.syed.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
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
    private static final int VOICE_REQ = 101;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA}, 1);
                }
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

        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        webView.setWebChromeClient(new WebChromeClient());

        webView.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void startVoice() {
                runOnUiThread(() -> {
                    Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN");
                    intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
                    try {
                        startActivityForResult(intent, VOICE_REQ);
                    } catch (Exception e) {
                        webView.evaluateJavascript("onVoiceError()", null);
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
                            // Phone mein installed kisi bhi app ko naam se dhoondh kar kholega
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
                String text = results.get(0).replace("'", "\\'");
                webView.evaluateJavascript("onVoiceResult('" + text + "')", null);
                return;
            }
        }
        webView.evaluateJavascript("onVoiceError()", null);
    }

    @Override
    protected void onDestroy() {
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
