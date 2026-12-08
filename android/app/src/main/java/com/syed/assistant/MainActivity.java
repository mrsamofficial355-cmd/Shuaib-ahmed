
package com.syed.assistant;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.RecognitionListener;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;

public class MainActivity extends Activity {

    private TextView status;
    private TextView result;
    private SpeechRecognizer recognizer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(28, 28, 28, 28);
        layout.setBackgroundColor(Color.BLACK);

        TextView title = new TextView(this);
        title.setText("SYED");
        title.setTextColor(Color.RED);
        title.setTextSize(42);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);

        TextView subtitle = new TextView(this);
        subtitle.setText("SMART ARTIFICIAL MIND");
        subtitle.setTextColor(Color.WHITE);
        subtitle.setTextSize(16);
        subtitle.setGravity(Gravity.CENTER);

        status = new TextView(this);
        status.setText("SAM is ready");
        status.setTextColor(Color.WHITE);
        status.setTextSize(18);
        status.setGravity(Gravity.CENTER);
        status.setPadding(10, 40, 10, 25);

        result = new TextView(this);
        result.setText("Your voice commands will appear here.");
        result.setTextColor(Color.WHITE);
        result.setTextSize(16);
        result.setGravity(Gravity.CENTER);
        result.setPadding(15, 20, 15, 30);

        Button talk = new Button(this);
        talk.setText("TALK TO SAM");
        talk.setTextColor(Color.WHITE);

        GradientDrawable buttonStyle = new GradientDrawable();
        buttonStyle.setColor(Color.rgb(12, 23, 48));
        buttonStyle.setCornerRadius(30);
        buttonStyle.setStroke(3, Color.rgb(35, 65, 130));
        talk.setBackground(buttonStyle);

        layout.addView(title);
        layout.addView(subtitle);
        layout.addView(status);
        layout.addView(result);
        layout.addView(talk);

        setContentView(layout);

        talk.setOnClickListener(v -> {
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(
                    new String[]{android.Manifest.permission.RECORD_AUDIO}, 1);
            } else {
                startListening();
            }
        });

        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                new String[]{android.Manifest.permission.RECORD_AUDIO}, 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);

        if (requestCode == 1 && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            status.setText("Microphone ready. Tap TALK TO SAM.");
        } else {
            status.setText("Microphone permission required.");
        }
    }

    private void startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.setText("Speech recognition unavailable.");
            return;
        }

        if (recognizer != null) {
            recognizer.destroy();
        }

        recognizer = SpeechRecognizer.createSpeechRecognizer(this);

        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override
            public void onReadyForSpeech(Bundle params) {
                status.setText("SAM is listening...");
            }

            @Override
            public void onResults(Bundle data) {
                ArrayList<String> words = data.getStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION);

                if (words != null && !words.isEmpty()) {
                    result.setText("You said:\n" + words.get(0));
                    status.setText("Voice received!");
                } else {
                    status.setText("No voice detected. Try again.");
                }
                releaseRecognizer();
            }

            @Override
            public void onError(int error) {
                status.setText("Listening failed. Please try again.");
                releaseRecognizer();
            }

            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rms) {}
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onPartialResults(Bundle data) {}
            @Override public void onEvent(int type, Bundle params) {}
        });

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN");

        recognizer.startListening(intent);
    }

    private void releaseRecognizer() {
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
    }

    @Override
    protected void onDestroy() {
        releaseRecognizer();
        super.onDestroy();
    }
}
