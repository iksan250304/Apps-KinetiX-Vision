package id.aplikasitugasakhir.iksan;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import java.util.Locale;

public class SplashActivity extends AppCompatActivity implements TextToSpeech.OnInitListener {

    private static final int PERMISSION_REQUEST_CODE = 101;
    private TextToSpeech textToSpeech;
    private Vibrator vibrator;
    private GestureDetector gestureDetector;
    private boolean isTransitionStarted = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);

        // Cek izin terlebih dahulu sebelum mengaktifkan fitur lainnya
        if (checkPermissions()) {
            initSplashFeatures();
        } else {
            requestPermissions();
        }
    }

    private void initSplashFeatures() {
        textToSpeech = new TextToSpeech(this, this);
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                pindahKeMainActivity();
                return true;
            }
        });
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (gestureDetector != null) {
            gestureDetector.onTouchEvent(event);
        }
        return super.onTouchEvent(event);
    }

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS && textToSpeech != null) {
            int result = textToSpeech.setLanguage(new Locale("id", "ID"));
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                pindahKeMainActivity();
            } else {
                String panduanAwal = "Selamat datang di Kinetiks Vision. Panel bawah digunakan untuk set tujuan jalan kaki. " +
                        "Ketuk ganda di area mana saja untuk merekam suara tujuan anda. " +
                        "Lampu senter manual berada di pojok kanan atas layar. Jika anda sudah hafal panduan ini, " +
                        "ketuk ganda layar sekarang untuk masuk ke aplikasi utama.";

                textToSpeech.speak(panduanAwal, TextToSpeech.QUEUE_FLUSH, null, "SPLASH_ONBOARDING");

                textToSpeech.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {}

                    @Override
                    public void onDone(String utteranceId) {
                        if ("SPLASH_ONBOARDING".equals(utteranceId)) {
                            pindahKeMainActivity();
                        }
                    }

                    @Override
                    public void onError(String utteranceId) {}
                });
            }
        } else {
            pindahKeMainActivity();
        }
    }

    private synchronized void pindahKeMainActivity() {
        if (isTransitionStarted) return;
        isTransitionStarted = true;

        if (textToSpeech != null) {
            textToSpeech.stop();
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && vibrator != null) {
            vibrator.vibrate(VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE));
        }

        Intent intent = new Intent(SplashActivity.this, MainActivity.class);
        startActivity(intent);
        finish();
    }

    private boolean checkPermissions() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPermissions() {
        ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION},
                PERMISSION_REQUEST_CODE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                initSplashFeatures();
            } else {
                Toast.makeText(this, "Aplikasi membutuhkan izin kamera dan lokasi untuk berjalan", Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (textToSpeech != null) {
            textToSpeech.shutdown();
        }
    }
}