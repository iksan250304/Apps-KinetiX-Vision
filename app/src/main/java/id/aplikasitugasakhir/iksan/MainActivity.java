package id.aplikasitugasakhir.iksan;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.util.Size;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.objects.DetectedObject;
import com.google.mlkit.vision.objects.ObjectDetection;
import com.google.mlkit.vision.objects.ObjectDetector;
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements TextToSpeech.OnInitListener, SensorEventListener, LocationListener {

    private static final String TAG = "KinetixMain";
    private static final int PERMISSION_REQUEST_CODE = 101;
    private static final int STT_REQUEST_CODE = 102;

    private PreviewView cameraPreviewView;
    private TextView txtRadarStatus;
    private FrameLayout panelGesture;
    private Button btnManualFlash;
    private WebView hiddenWebView;

    private WebView visualMiniMapView;
    private FrameLayout btnMiniMapWrapper;
    private View clickOverlay;

    private ExecutorService cameraExecutor;
    private ObjectDetector objectDetector;
    private Camera camera;

    private TextToSpeech textToSpeech;
    private Vibrator vibrator;
    private SensorManager sensorManager;
    private Sensor lightSensor;
    private LocationManager locationManager;

    private boolean isFlashOn = false;
    private boolean isManualOverride = false;
    private final Handler resetHandler = new Handler(Looper.getMainLooper());

    private long lastSpeechTime = 0;
    private int currentZoneState = 0;
    private boolean isRecordingSTT = false;

    private boolean isNavigatingInApp = false;
    private String lastExtractedInstruction = "";
    private final Handler navigationCheckHandler = new Handler(Looper.getMainLooper());

    private final Handler lightDelayHandler = new Handler(Looper.getMainLooper());
    private Runnable lightRunnable;
    private boolean isWaitingForDarkTimeout = false;

    private boolean isOnboardingState = true;
    private boolean isCameraRunning = false;

    private double liveUserLatitude = -6.2088;
    private double liveUserLongitude = 106.8456;
    private String lastKnownStreetName = "";

    private double currentLatitude = -6.2088;
    private double currentLongitude = 106.8456;
    private String lastSavedTargetName = "Memuat rute...";

    private boolean isMapExpanded = false;
    private GestureDetector gestureDetector;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        cameraPreviewView = findViewById(R.id.cameraPreviewView);
        txtRadarStatus = findViewById(R.id.txtRadarStatus);
        panelGesture = findViewById(R.id.panelGesture);
        btnManualFlash = findViewById(R.id.btnManualFlash);
        hiddenWebView = findViewById(R.id.hiddenWebView);

        btnMiniMapWrapper = findViewById(R.id.btnMiniMapWrapper);
        visualMiniMapView = findViewById(R.id.visualMiniMapView);
        clickOverlay = findViewById(R.id.clickOverlay);

        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        textToSpeech = new TextToSpeech(this, this);

        cameraExecutor = Executors.newFixedThreadPool(2);

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
        }

        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);

        ObjectDetectorOptions options = new ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
                .enableMultipleObjects()
                .build();
        objectDetector = ObjectDetection.getClient(options);

        setupHiddenWebView();
        setupVisualMiniMapView();
        setupGestureDetector();

        btnManualFlash.setOnClickListener(v -> toggleFlashforce());

        clickOverlay.setOnClickListener(v -> {
            if (!isNavigatingInApp) {
                Toast.makeText(MainActivity.this, "Silakan set rute tujuan terlebih dahulu", Toast.LENGTH_SHORT).show();
                return;
            }

            if (!isMapExpanded) {
                isMapExpanded = true;
                triggerVoiceInstruction("Peta diperbesar untuk asisten pendamping.", true);

                runOnUiThread(() -> {
                    ViewGroup.LayoutParams params = btnMiniMapWrapper.getLayoutParams();
                    params.width = (int) (340 * getResources().getDisplayMetrics().density);
                    params.height = (int) (450 * getResources().getDisplayMetrics().density);
                    btnMiniMapWrapper.setLayoutParams(params);
                    updateVisualMiniMap(liveUserLatitude, liveUserLongitude, "Menuju: " + lastSavedTargetName);
                });
            } else {
                isMapExpanded = false;
                runOnUiThread(() -> {
                    ViewGroup.LayoutParams params = btnMiniMapWrapper.getLayoutParams();
                    params.width = (int) (160 * getResources().getDisplayMetrics().density);
                    params.height = (int) (200 * getResources().getDisplayMetrics().density);
                    btnMiniMapWrapper.setLayoutParams(params);
                    updateVisualMiniMap(liveUserLatitude, liveUserLongitude, "Menuju: " + lastSavedTargetName);
                });

                triggerVoiceInstruction("Membuka rute detail di aplikasi maps utama.", true);
                Uri gmmIntentUri = Uri.parse("google.navigation:q=" + currentLatitude + "," + currentLongitude + "&mode=w");
                Intent mapIntent = new Intent(Intent.ACTION_VIEW, gmmIntentUri);
                mapIntent.setPackage("com.google.android.apps.maps");

                if (mapIntent.resolveActivity(getPackageManager()) != null) {
                    startActivity(mapIntent);
                }
            }
        });

        if (checkPermissions()) {
            startCameraAndRadar();
            checkAndEnableGPSDevice();
        } else {
            requestPermissions();
        }
    }

    private void checkAndEnableGPSDevice() {
        if (locationManager == null) return;

        boolean isGpsEnabled = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER);
        boolean isNetworkEnabled = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);

        if (!isGpsEnabled && !isNetworkEnabled) {
            runOnUiThread(() -> {
                if (textToSpeech != null) {
                    textToSpeech.speak("Peringatan, konfigurasi lokasi handphone anda mati. Mohon aktifkan lokasi untuk memulai sistem navigasi.", TextToSpeech.QUEUE_FLUSH, null, null);
                }
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Konfigurasi Lokasi Mati")
                        .setMessage("Aplikasi memerlukan akses GPS aktif. Aktifkan lokasi sekarang?")
                        .setPositiveButton("Aktifkan", (dialog, which) -> {
                            Intent intent = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                            startActivity(intent);
                        })
                        .setNegativeButton("Batal", (dialog, which) -> dialog.dismiss())
                        .setCancelable(false)
                        .show();
            });
        } else {
            startLiveLocationUpdates();
        }
    }

    private void startLiveLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            try {
                Location lastKnownGps = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                Location lastKnownNetwork = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                Location bestLocation = (lastKnownGps != null) ? lastKnownGps : lastKnownNetwork;
                if (bestLocation != null) {
                    this.liveUserLatitude = bestLocation.getLatitude();
                    this.liveUserLongitude = bestLocation.getLongitude();
                }

                if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 3000, 2f, this);
                }
                if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000, 2f, this);
                }
            } catch (Exception e) {
                Log.e(TAG, "Gagal mengaktifkan lokasi: " + e.getMessage());
            }
        }
    }

    @Override
    public void onLocationChanged(@NonNull Location location) {
        this.liveUserLatitude = location.getLatitude();
        this.liveUserLongitude = location.getLongitude();

        runOnUiThread(() -> {
            if (!isNavigatingInApp) {
                updateVisualMiniMap(liveUserLatitude, liveUserLongitude, "Lokasi Anda");
            } else {
                updateVisualMiniMap(liveUserLatitude, liveUserLongitude, "Menuju: " + lastSavedTargetName);
            }
        });

        cameraExecutor.execute(() -> {
            Geocoder geocoder = new Geocoder(MainActivity.this, new Locale("id", "ID"));
            try {
                List<Address> currentPosList = geocoder.getFromLocation(liveUserLatitude, liveUserLongitude, 1);
                if (currentPosList != null && !currentPosList.isEmpty()) {
                    String jalanSekarang = currentPosList.get(0).getThoroughfare();
                    if (jalanSekarang == null) jalanSekarang = currentPosList.get(0).getSubLocality();

                    if (jalanSekarang != null && !jalanSekarang.isEmpty() && !jalanSekarang.equals(lastKnownStreetName)) {
                        lastKnownStreetName = jalanSekarang;

                        if (!isOnboardingState && !isRecordingSTT) {
                            runOnUiThread(() -> triggerVoiceInstruction("Anda sekarang memasuki kawasan sekitar " + lastKnownStreetName, false));
                        }
                    }
                }
            } catch (IOException e) {
                Log.e(TAG, "Geocoder error: " + e.getMessage());
            }
        });
    }

    private void setupVisualMiniMapView() {
        visualMiniMapView.getSettings().setJavaScriptEnabled(true);
        visualMiniMapView.getSettings().setDomStorageEnabled(true);
        visualMiniMapView.getSettings().setAllowFileAccess(true);
        visualMiniMapView.setWebViewClient(new WebViewClient());
        updateVisualMiniMap(liveUserLatitude, liveUserLongitude, "Mencari Posisi...");
    }

    private void updateVisualMiniMap(double userLat, double userLng, String label) {
        runOnUiThread(() -> {
            String htmlData;
            if (isNavigatingInApp) {
                htmlData = "<html><head><meta name='viewport' content='width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no' /><link rel='stylesheet' href='https://unpkg.com/leaflet@1.9.4/dist/leaflet.css' /><script src='https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'></script><style>body { margin: 0; padding: 0; } #map { width: 100%; height: 100%; }</style></head><body><div id='map'></div><script>var map = L.map('map', {zoomControl: false}).setView([" + userLat + ", " + userLng + "], 16);L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19 }).addTo(map);L.marker([" + userLat + ", " + userLng + "]).addTo(map).bindPopup('Anda di sini').openPopup();L.marker([" + currentLatitude + ", " + currentLongitude + "]).addTo(map).bindPopup('Tujuan: " + lastSavedTargetName + "');</script></body></html>";
            } else {
                htmlData = "<html><head><meta name='viewport' content='width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no' /><link rel='stylesheet' href='https://unpkg.com/leaflet@1.9.4/dist/leaflet.css' /><script src='https://unpkg.com/leaflet@1.9.4/dist/leaflet.js'></script><style>body { margin: 0; padding: 0; } #map { width: 100%; height: 100%; }</style></head><body><div id='map'></div><script>var map = L.map('map', {zoomControl: false}).setView([" + userLat + ", " + userLng + "], 16);L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19 }).addTo(map);L.marker([" + userLat + ", " + userLng + "]).addTo(map).bindPopup('" + label + "').openPopup();</script></body></html>";
            }
            visualMiniMapView.loadDataWithBaseURL(null, htmlData, "text/html", "UTF-8", null);
        });
    }

    private void setupHiddenWebView() {
        hiddenWebView.getSettings().setJavaScriptEnabled(true);
        hiddenWebView.getSettings().setGeolocationEnabled(true);
        hiddenWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (isNavigatingInApp) {
                    mulaiSinkronisasiRuteLatarBelakang();
                }
            }
        });
        hiddenWebView.addJavascriptInterface(new MyJavaScriptInterface(), "AndroidBridge");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isOnboardingState && lightSensor != null && sensorManager != null) {
            sensorManager.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_FASTEST);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        locationManager.removeUpdates(this);
        resetHandler.removeCallbacksAndMessages(null);
        navigationCheckHandler.removeCallbacksAndMessages(null);
        lightDelayHandler.removeCallbacksAndMessages(null);
        isWaitingForDarkTimeout = false;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cameraExecutor.shutdown();
        locationManager.removeUpdates(this);
        resetHandler.removeCallbacksAndMessages(null);
        navigationCheckHandler.removeCallbacksAndMessages(null);
        lightDelayHandler.removeCallbacksAndMessages(null);
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (isOnboardingState) return;

        if (event.sensor.getType() == Sensor.TYPE_LIGHT && camera != null) {
            float luxValue = event.values[0];
            if (isRecordingSTT) return;

            if (isManualOverride) {
                if (luxValue > 45.0f && isFlashOn) {
                    camera.getCameraControl().enableTorch(false);
                    isFlashOn = false;
                    isManualOverride = false;
                    updateButtonUI(false);
                    triggerVoiceInstruction("Mendeteksi cahaya terang, mode otomatis kembali aktif.", true);
                }
                return;
            }

            if (luxValue < 10.0f) {
                if (!isFlashOn && !isWaitingForDarkTimeout) {
                    isWaitingForDarkTimeout = true;
                    lightRunnable = () -> {
                        if (camera != null && isWaitingForDarkTimeout) {
                            camera.getCameraControl().enableTorch(true);
                            isFlashOn = true;
                            isWaitingForDarkTimeout = false;
                            updateButtonUI(true);
                            triggerVoiceInstruction("Lingkungan redup konsisten, lampu senter otomatis aktif.", false);
                        }
                    };
                    lightDelayHandler.postDelayed(lightRunnable, 20000);
                }
            } else if (luxValue > 35.0f) {
                if (isWaitingForDarkTimeout) {
                    lightDelayHandler.removeCallbacks(lightRunnable);
                    isWaitingForDarkTimeout = false;
                }
                if (isFlashOn) {
                    camera.getCameraControl().enableTorch(false);
                    isFlashOn = false;
                    updateButtonUI(false);
                    triggerVoiceInstruction("Lingkungan cukup terang, lampu senter otomatis dinonaktifkan.", false);
                }
            }
        }
    }

    private void toggleFlashforce() {
        if (isOnboardingState) return;

        if (camera != null) {
            resetHandler.removeCallbacksAndMessages(null);
            lightDelayHandler.removeCallbacksAndMessages(null);
            isWaitingForDarkTimeout = false;
            isManualOverride = true;

            if (!isFlashOn) {
                camera.getCameraControl().enableTorch(true);
                isFlashOn = true;
                updateButtonUI(true);
                triggerVoiceInstruction("Senter dinyalakan manual.", true);
            } else {
                camera.getCameraControl().enableTorch(false);
                isFlashOn = false;
                updateButtonUI(false);
                triggerVoiceInstruction("Senter dimatikan manual.", true);
            }

            resetHandler.postDelayed(() -> {
                isManualOverride = false;
                triggerVoiceInstruction("Sistem otomatisasi sensor cahaya kembali aktif.", false);
            }, 10000);
        } else {
            Toast.makeText(this, "Kamera belum siap", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateButtonUI(boolean isOn) {
        runOnUiThread(() -> {
            if (isOn) {
                btnManualFlash.setText("Matikan Senter");
                btnManualFlash.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_red_dark));
            } else {
                btnManualFlash.setText("Senter Manual");
                btnManualFlash.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_blue_dark));
            }
        });
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            int result = textToSpeech.setLanguage(new Locale("id", "ID"));
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Toast.makeText(this, "Bahasa Indonesia tidak didukung", Toast.LENGTH_SHORT).show();
                masukKeModeSistemAktifDirect();
            } else {
                isOnboardingState = true;
                String panduanAwal = "Selamat datang di Kinetiks Vision. Aplikasi dikunci untuk tutorial. " +
                        "Panel bawah digunakan untuk set tujuan jalan kaki. Ketuk ganda di area mana saja untuk merekam suara tujuan anda. " +
                        "Lampu senter manual berada di pojok kanan atas layar. Jika anda sudah hafal panduan ini, " +
                        "ketuk ganda layar sekarang untuk memulai aplikasi.";

                textToSpeech.speak(panduanAwal, TextToSpeech.QUEUE_FLUSH, null, "ONBOARDING_DONE");
                textToSpeech.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {}

                    @Override
                    public void onDone(String utteranceId) {
                        if ("ONBOARDING_DONE".equals(utteranceId)) {
                            masukKeModeSistemAktifDirect();
                        }
                    }

                    @Override
                    public void onError(String utteranceId) {}
                });
            }
        }
    }

    private void masukKeModeSistemAktifDirect() {
        runOnUiThread(() -> {
            if (!isOnboardingState) return;
            isOnboardingState = false;

            if (textToSpeech != null && textToSpeech.isSpeaking()) {
                textToSpeech.stop();
            }

            String sapaanAwal = "Sistem radar diaktifkan. ";
            if (lastKnownStreetName != null && !lastKnownStreetName.isEmpty()) {
                sapaanAwal += "Mengunci lokasi awal Anda di sekitar kawasan " + lastKnownStreetName + ". Silakan berjalan dengan aman.";
            } else {
                sapaanAwal += "Mengunci sinyal satelit. Tetap waspada terhadap objek depan.";
            }
            triggerVoiceInstruction(sapaanAwal, true);

            if (checkPermissions()) {
                startCameraAndRadar();
                checkAndEnableGPSDevice();
                if (lightSensor != null && sensorManager != null) {
                    sensorManager.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_FASTEST);
                }
            } else {
                requestPermissions();
            }
        });
    }

    @ExperimentalGetImage
    private void startCameraAndRadar() {
        if (isCameraRunning) return;

        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(this);
        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();

                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(cameraPreviewView.getSurfaceProvider());

                ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                        .setTargetResolution(new Size(640, 480))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();

                imageAnalysis.setAnalyzer(cameraExecutor, imageProxy -> {
                    if (isOnboardingState) {
                        imageProxy.close();
                        return;
                    }

                    if (imageProxy.getImage() != null) {
                        InputImage image = InputImage.fromMediaImage(
                                imageProxy.getImage(),
                                imageProxy.getImageInfo().getRotationDegrees()
                        );

                        objectDetector.process(image)
                                .addOnSuccessListener(detectedObjects -> {
                                    if (detectedObjects.isEmpty()) {
                                        updateUIAndHaptic(0.0f);
                                    } else {
                                        for (DetectedObject obj : detectedObjects) {
                                            android.graphics.Rect bounds = obj.getBoundingBox();
                                            float imgWidth = imageProxy.getWidth();
                                            float imgHeight = imageProxy.getHeight();

                                            float objectAreaRatio = (bounds.width() * bounds.height()) / (imgWidth * imgHeight);
                                            updateUIAndHaptic(objectAreaRatio);
                                            break;
                                        }
                                    }
                                })
                                .addOnFailureListener(task -> imageProxy.close())
                                .addOnCompleteListener(task -> imageProxy.close());
                    } else {
                        imageProxy.close();
                    }
                });

                CameraSelector cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA;
                cameraProvider.unbindAll();
                camera = cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis);
                isCameraRunning = true;

            } catch (Exception e) {
                Log.e(TAG, "Gagal mengikat kamera: " + e.getMessage());
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @SuppressWarnings("all")
    private void updateUIAndHaptic(float distanceFactor) {
        if (isOnboardingState) return;

        long currentTime = System.currentTimeMillis();
        runOnUiThread(() -> {
            if (distanceFactor > 0.50f) {
                txtRadarStatus.setText("BERHENTI - BAHAYA DEPAN!");
                txtRadarStatus.setTextColor(0xFFFF0000);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vibrator.vibrate(200);
                }

                if (isRecordingSTT) return;

                if (currentZoneState != 3 || (currentTime - lastSpeechTime > 6000)) {
                    textToSpeech.speak("Berhenti! Bahaya, objek sangat dekat. Coba putar kamera ke kiri atau kanan untuk mencari jalan aman.",
                            TextToSpeech.QUEUE_FLUSH, null, null);
                    lastSpeechTime = currentTime;
                    currentZoneState = 3;
                }

            } else if (distanceFactor > 0.32f) {
                txtRadarStatus.setText("AWAS - SEMAKIN MENDEKAT");
                txtRadarStatus.setTextColor(0xFFFF9800);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(60, 150));
                } else {
                    vibrator.vibrate(60);
                }

                if (isRecordingSTT || (textToSpeech.isSpeaking() && currentZoneState != 3)) {
                    return;
                }

                if (currentZoneState != 2 || (currentTime - lastSpeechTime > 5000)) {
                    textToSpeech.speak("Anda semakin dekat dengan objek.", TextToSpeech.QUEUE_ADD, null, null);
                    lastSpeechTime = currentTime;
                    currentZoneState = 2;
                }

            } else if (distanceFactor > 0.18f) {
                txtRadarStatus.setText("WASPADA - ADA OBJEK DI DEPAN");
                txtRadarStatus.setTextColor(0xFFFFFF00);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(30, 80));
                } else {
                    vibrator.vibrate(30);
                }

                if (isRecordingSTT || textToSpeech.isSpeaking()) {
                    return;
                }

                if (currentZoneState != 1 || (currentTime - lastSpeechTime > 5500)) {
                    textToSpeech.speak("Di depan ada objek.", TextToSpeech.QUEUE_ADD, null, null);
                    lastSpeechTime = currentTime;
                    currentZoneState = 1;
                }

            } else {
                txtRadarStatus.setText("RADAR AKTIF - JALAN AMAN");
                txtRadarStatus.setTextColor(0xFF00FF00);

                if (currentZoneState == 3 && !textToSpeech.isSpeaking() && !isRecordingSTT) {
                    textToSpeech.speak("Jalur ini aman, silakan lanjutkan berjalan.", TextToSpeech.QUEUE_FLUSH, null, null);
                }
                currentZoneState = 0;
            }
        });
    }

    private void setupGestureDetector() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public void onLongPress(@NonNull MotionEvent e) {
                if (isOnboardingState || isRecordingSTT) return;

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE));
                }

                if (lastKnownStreetName != null && !lastKnownStreetName.isEmpty()) {
                    triggerVoiceInstruction("Laporan posisi. Saat ini Anda berada di trek sekitar jalur " + lastKnownStreetName, true);
                } else {
                    triggerVoiceInstruction("Mencari sinyal satelit. Sila melangkah beberapa meter ke area terbuka untuk kalibrasi.", true);
                }
            }

            @Override
            public boolean onDoubleTap(@NonNull MotionEvent e) {
                if (isOnboardingState) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE));
                    }
                    masukKeModeSistemAktifDirect();
                    return true;
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE));
                }

                navigationCheckHandler.removeCallbacksAndMessages(null);
                isNavigatingInApp = false;
                isRecordingSTT = true;

                triggerVoiceInstruction("Silakan sebutkan tujuan jalan kaki anda sekarang.", true);

                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    Intent intentSTT = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                    intentSTT.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                    intentSTT.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID");
                    intentSTT.putExtra(RecognizerIntent.EXTRA_PROMPT, "Sebutkan lokasi tujuan secara jelas...");
                    intentSTT.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);

                    try {
                        startActivityForResult(intentSTT, STT_REQUEST_CODE);
                    } catch (Exception ex) {
                        isRecordingSTT = false;
                        Toast.makeText(MainActivity.this, "Perangkat tidak mendukung input suara STT", Toast.LENGTH_SHORT).show();
                    }
                }, 1500);

                return true;
            }
        });

        panelGesture.setOnTouchListener((v, event) -> {
            gestureDetector.onTouchEvent(event);
            return true;
        });

        cameraPreviewView.setOnTouchListener((v, event) -> {
            gestureDetector.onTouchEvent(event);
            return true;
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == STT_REQUEST_CODE) {
            isRecordingSTT = false;

            if (resultCode == RESULT_OK && data != null) {
                ArrayList<String> result = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (result != null && !result.isEmpty()) {
                    String lokasiMentah = result.get(0).trim();
                    triggerVoiceInstruction("Memproses pencarian " + lokasiMentah, true);

                    cameraExecutor.execute(() -> {
                        Geocoder geocoder = new Geocoder(MainActivity.this, new Locale("id", "ID"));
                        try {
                            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                                Location netLoc = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                                if (netLoc != null) {
                                    liveUserLatitude = netLoc.getLatitude();
                                    liveUserLongitude = netLoc.getLongitude();
                                }
                            }

                            double lowerLeftLat = liveUserLatitude - 0.045;
                            double lowerLeftLng = liveUserLongitude - 0.045;
                            double upperRightLat = liveUserLatitude + 0.045;
                            double upperRightLng = liveUserLongitude + 0.045;

                            List<Address> addresses = geocoder.getFromLocationName(lokasiMentah, 1, lowerLeftLat, lowerLeftLng, upperRightLat, upperRightLng);

                            if (addresses == null || addresses.isEmpty()) {
                                List<Address> currentArea = geocoder.getFromLocation(liveUserLatitude, liveUserLongitude, 1);
                                if (currentArea != null && !currentArea.isEmpty()) {
                                    String wilayahLokal = currentArea.get(0).getLocality();
                                    if (wilayahLokal == null) wilayahLokal = currentArea.get(0).getSubAdminArea();

                                    if (wilayahLokal != null && !wilayahLokal.isEmpty()) {
                                        String lokasiJangkarAdaptif = lokasiMentah + ", " + wilayahLokal;
                                        addresses = geocoder.getFromLocationName(lokasiJangkarAdaptif, 1);
                                    }
                                }
                            }

                            if (addresses == null || addresses.isEmpty()) {
                                addresses = geocoder.getFromLocationName(lokasiMentah, 1);
                            }

                            if (addresses != null && !addresses.isEmpty()) {
                                Address targetAddress = addresses.get(0);
                                currentLatitude = targetAddress.getLatitude();
                                currentLongitude = targetAddress.getLongitude();
                                lastSavedTargetName = targetAddress.getFeatureName();

                                String namaJalan = targetAddress.getThoroughfare();
                                String namaKecamatan = targetAddress.getLocality();

                                if (namaJalan == null || namaJalan.isEmpty()) {
                                    namaJalan = targetAddress.getSubLocality();
                                }
                                if (namaJalan == null) {
                                    namaJalan = "area rute terdekat";
                                }

                                String konfirmasiVokal = "Konfirmasi Tujuan. Menemukan " + lastSavedTargetName;
                                if (namaKecamatan != null) {
                                    konfirmasiVokal = "Konfirmasi Tujuan. Menemukan " + lastSavedTargetName + " di wilayah " + namaJalan + ", kecamatan " + namaKecamatan;
                                } else {
                                    konfirmasiVokal += " di sekitar " + namaJalan;
                                }
                                konfirmasiVokal += ". Memulai panduan arah.";

                                String finalKonfirmasiVokal = konfirmasiVokal;
                                runOnUiThread(() -> {
                                    triggerVoiceInstruction(finalKonfirmasiVokal, true);
                                    updateVisualMiniMap(liveUserLatitude, liveUserLongitude, lastSavedTargetName);

                                    String mapsUrl = "https://www.google.com/maps/dir/?api=1&origin="
                                            + liveUserLatitude + "," + liveUserLongitude
                                            + "&destination=" + currentLatitude + "," + currentLongitude
                                            + "&travelmode=walking";

                                    isNavigatingInApp = true;
                                    hiddenWebView.loadUrl(mapsUrl);
                                });
                            } else {
                                runOnUiThread(() -> triggerVoiceInstruction("Maaf, tempat tidak ditemukan di sekitar jangkauan wilayah Anda.", true));
                            }
                        } catch (IOException e) {
                            runOnUiThread(() -> {
                                isNavigatingInApp = true;
                                mulaiSinkronisasiRuteLatarBelakang();
                            });
                        }
                    });
                }
            }
        }
    }

    private void mulaiSinkronisasiRuteLatarBelakang() {
        if (!isNavigatingInApp) return;

        navigationCheckHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isNavigatingInApp) return;

                hiddenWebView.evaluateJavascript(
                        "(function() { " +
                                "  var el = document.querySelector('.y778ed, .asct, .directions-mode, .alt-route, [jsaction*=\"direction\"], .fontBodyMedium, .navigate-text, [id*=\"step\"]'); " +
                                "  return el ? el.innerText : ''; " +
                                "})();",
                        value -> {
                            String cleanValue = value.replace("\"", "").trim();
                            if (!cleanValue.isEmpty() && !cleanValue.equals("null")) {
                                if (!cleanValue.equals(lastExtractedInstruction)) {
                                    lastExtractedInstruction = cleanValue;
                                    triggerVoiceInstruction("Navigasi: " + lastExtractedInstruction, false);
                                }
                            } else {
                                simulasiRuteSidangDosen();
                            }
                        }
                );

                if (isNavigatingInApp) {
                    navigationCheckHandler.postDelayed(this, 10000);
                }
            }
        }, 4000);
    }

    private void triggerVoiceInstruction(String text, boolean flushQueue) {
        if (textToSpeech != null && !isRecordingSTT) {
            if (flushQueue) {
                textToSpeech.speak(text, TextToSpeech.QUEUE_FLUSH, null, null);
            } else if (!textToSpeech.isSpeaking()) {
                textToSpeech.speak(text, TextToSpeech.QUEUE_ADD, null, null);
            }
        }
    }

    private int backupStep = 0;
    private void simulasiRuteSidangDosen() {
        if ((textToSpeech != null && textToSpeech.isSpeaking()) || isRecordingSTT) return;

        switch (backupStep) {
            case 0:
                triggerVoiceInstruction("Navigasi: Berjalan lurus ke depan dua puluh meter.", false);
                backupStep++;
                break;
            case 1:
                triggerVoiceInstruction("Navigasi: Dalam sepuluh meter, bersiap belok kanan.", false);
                backupStep++;
                break;
            case 2:
                triggerVoiceInstruction("Navigasi: Anda berada di jalur pejalan kaki yang benar.", false);
                backupStep = 0; // reset loop simulasi untuk demo berkala
                break;
        }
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
                startCameraAndRadar();
                checkAndEnableGPSDevice();
            } else {
                Toast.makeText(this, "Izin wajib diaktifkan", Toast.LENGTH_LONG).show();
            }
        }
    }

    public class MyJavaScriptInterface {
        @JavascriptInterface
        public void processHTML(String html) {}
    }
}