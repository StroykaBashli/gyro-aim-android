package com.gyroaim;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.PowerManager;
import android.view.Display;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REQ_NOTIFICATIONS = 1234;

    private TextView statusText;
    private TextView sensLabel;
    private TextView sensXLabel;
    private TextView sensYLabel;
    private TextView deadzoneLabel;
    private TextView smoothingLabel;
    private SeekBar sensSeek;
    private SeekBar sensXSeek;
    private SeekBar sensYSeek;
    private SeekBar deadzoneSeek;
    private SeekBar smoothingSeek;
    private SeekBar areaXSeek;
    private SeekBar areaYSeek;
    private TextView areaXLabel;
    private TextView areaYLabel;
    private CheckBox invertX;
    private CheckBox invertY;
    private SeekBar durationSeek;
    private TextView durationLabel;
    private CheckBox shortSteps;
    private CheckBox nonlinear;
    private SeekBar boostSeek;
    private TextView boostLabel;
    private CheckBox onlyMc;
    private CheckBox autoMc;
    private TextView readinessText;
    private Spinner axisSpinner;
    private Spinner rateSpinner;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable statusTicker = new Runnable() {
        @Override public void run() {
            updateStatus();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        statusText = findViewById(R.id.statusText);
        readinessText = findViewById(R.id.readinessText);
        axisSpinner = findViewById(R.id.axisSpinner);
        rateSpinner = findViewById(R.id.rateSpinner);
        sensLabel = findViewById(R.id.sensLabel);
        sensXLabel = findViewById(R.id.sensXLabel);
        sensYLabel = findViewById(R.id.sensYLabel);
        deadzoneLabel = findViewById(R.id.deadzoneLabel);
        smoothingLabel = findViewById(R.id.smoothingLabel);
        sensSeek = findViewById(R.id.sensSeek);
        sensXSeek = findViewById(R.id.sensXSeek);
        sensYSeek = findViewById(R.id.sensYSeek);
        deadzoneSeek = findViewById(R.id.deadzoneSeek);
        smoothingSeek = findViewById(R.id.smoothingSeek);
        invertX = findViewById(R.id.invertX);
        invertY = findViewById(R.id.invertY);
        areaXSeek = findViewById(R.id.areaXSeek);
        areaYSeek = findViewById(R.id.areaYSeek);
        areaXLabel = findViewById(R.id.areaXLabel);
        areaYLabel = findViewById(R.id.areaYLabel);
        durationSeek = findViewById(R.id.durationSeek);
        durationLabel = findViewById(R.id.durationLabel);
        shortSteps = findViewById(R.id.shortSteps);
        nonlinear = findViewById(R.id.nonlinear);
        boostSeek = findViewById(R.id.boostSeek);
        boostLabel = findViewById(R.id.boostLabel);
        onlyMc = findViewById(R.id.onlyMc);
        autoMc = findViewById(R.id.autoMc);

        SharedPreferences prefs = getSharedPreferences("gyroaim", MODE_PRIVATE);
        boolean xiaomi = DeviceProfile.isXiaomi(Build.MANUFACTURER)
                || DeviceProfile.isXiaomi(Build.BRAND);
        float refreshHz = getRefreshRate();
        applyDeviceTuning(prefs, xiaomi, refreshHz);
        setupXiaomiPanel(xiaomi, refreshHz);
        detectGameCandidates(prefs);
        float sens = prefs.getFloat("sensitivity", 1.0f);
        float sensX = prefs.getFloat("sens_x", 1.0f);
        float sensY = prefs.getFloat("sens_y", 1.0f);
        float deadzone = prefs.getFloat("deadzone", 0.08f);
        float smoothing = prefs.getFloat("smoothing", 0.55f);

        sensSeek.setProgress(Math.max(0, Math.min(40, Math.round((sens - 0.2f) / 0.1f))));
        sensLabel.setText(String.format("%.1fx", sens));

        sensXSeek.setProgress(Math.max(0, Math.min(30, Math.round((sensX - 0.2f) / 0.1f))));
        sensXLabel.setText(String.format("%.1fx", sensX));

        sensYSeek.setProgress(Math.max(0, Math.min(30, Math.round((sensY - 0.2f) / 0.1f))));
        sensYLabel.setText(String.format("%.1fx", sensY));

        deadzoneSeek.setProgress(Math.max(0, Math.min(30, Math.round(deadzone / 0.01f))));
        deadzoneLabel.setText(String.format("%.2f", deadzone));

        smoothingSeek.setProgress(Math.max(0, Math.min(20, Math.round((smoothing - 0.05f) / 0.05f))));
        smoothingLabel.setText(String.format("%.2f", smoothing));

        float areaX = prefs.getFloat("area_x", 0.68f);
        float areaY = prefs.getFloat("area_y", 0.48f);
        areaXSeek.setProgress(Math.round(areaX * 100));
        areaXLabel.setText(String.format("%.2f", areaX));
        areaYSeek.setProgress(Math.round(areaY * 100));
        areaYLabel.setText(String.format("%.2f", areaY));

        areaXSeek.setOnSeekBarChangeListener(new SimpleSeekBarListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                float v = p / 100f;
                areaXLabel.setText(String.format("%.2f", v));
                prefs.edit().putFloat("area_x", v).apply();
            }
        });
        areaYSeek.setOnSeekBarChangeListener(new SimpleSeekBarListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                float v = p / 100f;
                areaYLabel.setText(String.format("%.2f", v));
                prefs.edit().putFloat("area_y", v).apply();
            }
        });

        float dur = prefs.getFloat("gesture_duration", 1.0f);
        durationSeek.setProgress(Math.max(0, Math.min(20, Math.round((dur - 0.5f) / 0.1f))));
        durationLabel.setText(String.format("Длительность: %.1fx", dur));
        durationSeek.setOnSeekBarChangeListener(new SimpleSeekBarListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                float v = 0.5f + p * 0.1f;
                durationLabel.setText(String.format("Длительность: %.1fx", v));
                prefs.edit().putFloat("gesture_duration", v).apply();
            }
        });
        shortSteps.setChecked(prefs.getBoolean("short_steps", false));
        shortSteps.setOnCheckedChangeListener((b, c) -> prefs.edit().putBoolean("short_steps", c).apply());

        float boost = prefs.getFloat("gain_boost", 1.60f);
        nonlinear.setChecked(prefs.getBoolean("nonlinear", true));
        boostSeek.setProgress(Math.max(0, Math.min(20, Math.round((boost - 1.0f) / 0.1f))));
        boostLabel.setText(String.format("%.1fx на быстрых поворотах", boost));

        nonlinear.setOnCheckedChangeListener((b, c) -> prefs.edit().putBoolean("nonlinear", c).apply());
        boostSeek.setOnSeekBarChangeListener(new SimpleSeekBarListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                float v = 1.0f + p * 0.1f;
                boostLabel.setText(String.format("%.1fx на быстрых поворотах", v));
                prefs.edit().putFloat("gain_boost", v).apply();
            }
        });

        if (!prefs.contains("invert_y")) prefs.edit().putBoolean("invert_y", true).apply();
        invertX.setChecked(prefs.getBoolean("invert_x", false));
        invertY.setChecked(prefs.getBoolean("invert_y", true));
        axisSpinner.setSelection(Math.max(0, Math.min(2, prefs.getInt("axis_mode", 0))));
        rateSpinner.setSelection(Math.max(0, Math.min(2, prefs.getInt("sensor_rate", 1))));
        axisSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view, int pos, long id) {
                SharedPreferences.Editor e = getSharedPreferences("gyroaim", MODE_PRIVATE).edit();
                if (prefs.getInt("axis_mode", 0) != pos) {
                    e.putInt("axis_mode", pos).apply();
                    OverlayService.refreshUi();
                }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        rateSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View view, int pos, long id) {
                if (prefs.getInt("sensor_rate", 1) != pos) {
                    getSharedPreferences("gyroaim", MODE_PRIVATE).edit().putInt("sensor_rate", pos).apply();
                    OverlayService.refreshUi();
                }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });

        onlyMc.setChecked(prefs.getBoolean("only_mc", true));
        autoMc.setChecked(prefs.getBoolean("auto_mc", true));

        sensSeek.setOnSeekBarChangeListener(new SimpleSeekBarListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                float v = 0.2f + p * 0.1f;
                sensLabel.setText(String.format("%.1fx", v));
                prefs.edit().putFloat("sensitivity", v).apply();
            }
        });
        sensXSeek.setOnSeekBarChangeListener(new SimpleSeekBarListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                float v = 0.2f + p * 0.1f;
                sensXLabel.setText(String.format("%.1fx", v));
                prefs.edit().putFloat("sens_x", v).apply();
            }
        });
        sensYSeek.setOnSeekBarChangeListener(new SimpleSeekBarListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                float v = 0.2f + p * 0.1f;
                sensYLabel.setText(String.format("%.1fx", v));
                prefs.edit().putFloat("sens_y", v).apply();
            }
        });
        deadzoneSeek.setOnSeekBarChangeListener(new SimpleSeekBarListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                float v = p * 0.01f;
                deadzoneLabel.setText(String.format("%.2f", v));
                prefs.edit().putFloat("deadzone", v).apply();
            }
        });
        smoothingSeek.setOnSeekBarChangeListener(new SimpleSeekBarListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                float v = 0.05f + p * 0.05f;
                smoothingLabel.setText(String.format("%.2f", v));
                prefs.edit().putFloat("smoothing", v).apply();
            }
        });

        invertX.setOnCheckedChangeListener((b, c) -> prefs.edit().putBoolean("invert_x", c).apply());
        invertY.setOnCheckedChangeListener((b, c) -> prefs.edit().putBoolean("invert_y", c).apply());
        onlyMc.setOnCheckedChangeListener((b, c) -> prefs.edit().putBoolean("only_mc", c).apply());
        autoMc.setOnCheckedChangeListener((b, c) -> prefs.edit().putBoolean("auto_mc", c).apply());

        findViewById(R.id.btnAccessibility).setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                Toast.makeText(this, "Найди 'Gyro Aim' и включи его", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Не удалось открыть настройки: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });

        findViewById(R.id.btnOverlay).setOnClickListener(v -> {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                } else {
                    Toast.makeText(this, "На этой версии Android разрешение не требуется", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                Toast.makeText(this, "Ошибка: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });

        findViewById(R.id.btnStart).setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Сначала дай разрешение 'Поверх других приложений' (кнопка 2)", Toast.LENGTH_LONG).show();
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
            }
            if (!GyroAimService.isConnected()) {
                Toast.makeText(this, "Сначала включи Gyro Aim в Спец. возможностях (кнопка 1). Без этого поворот не сработает.", Toast.LENGTH_LONG).show();
            }
            GyroAimService.setEnabled(true);
            getSharedPreferences("gyroaim", MODE_PRIVATE).edit().putBoolean("autostart_overlay", true).apply();
            Intent svc = new Intent(this, OverlayService.class);
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svc);
                else startService(svc);
                Toast.makeText(this, "Плавающая кнопка запущена. Открой Minecraft.", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Не удалось запустить: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });

        findViewById(R.id.btnStop).setOnClickListener(v -> {
            stopService(new Intent(this, OverlayService.class));
            GyroAimService.setEnabled(false);
            updateStatus();
            Toast.makeText(this, "Gyro Aim остановлен", Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.btnZoneCenter).setOnClickListener(v -> setZone(0.50f, 0.50f));
        findViewById(R.id.btnZoneRight).setOnClickListener(v -> setZone(0.68f, 0.48f));
        findViewById(R.id.btnZoneLeft).setOnClickListener(v -> setZone(0.32f, 0.48f));

        findViewById(R.id.btnPickGame).setOnClickListener(v -> showGamePicker());

        findViewById(R.id.btnDiag).setOnClickListener(v -> {
            startActivity(new Intent(this, DiagnosticsActivity.class));
        });

        findViewById(R.id.btnBattery).setOnClickListener(v -> openBatteryWhitelist());
        findViewById(R.id.btnAutostart).setOnClickListener(v -> openAutostartSettings());

        findViewById(R.id.btnPresetFast).setOnClickListener(v -> applyPreset(2.0f, 1.0f, 1.0f, 0.06f, 0.35f));
        findViewById(R.id.btnPresetBalanced).setOnClickListener(v -> applyPreset(1.0f, 1.0f, 1.0f, 0.08f, 0.55f));
        findViewById(R.id.btnPresetPrecise).setOnClickListener(v -> applyPreset(0.6f, 0.7f, 0.7f, 0.10f, 0.80f));

        findViewById(R.id.btnOpenMc).setOnClickListener(v -> {
            String pkg = getSharedPreferences("gyroaim", MODE_PRIVATE).getString("target_package", "");
            if (pkg == null || pkg.isEmpty()) pkg = guessGamePackage();
            Intent launch = pkg != null ? getPackageManager().getLaunchIntentForPackage(pkg) : null;
            if (launch == null) launch = getPackageManager().getLaunchIntentForPackage(TargetMatcher.OFFICIAL_PACKAGE);
            if (launch != null) startActivity(launch);
            else {
                Toast.makeText(this, "Игра не найдена автоматически. Нажми «Выбрать игру» и укажи пакет вручную.", Toast.LENGTH_LONG).show();
                showGamePicker();
            }
        });

        SharedPreferences prefsGuide = getSharedPreferences("gyroaim", MODE_PRIVATE);
        if (!prefsGuide.getBoolean("guide_seen", false)) {
            prefsGuide.edit().putBoolean("guide_seen", true).apply();
            showFirstRunGuide();
        }
    }

    private float getRefreshRate() {
        try {
            Display d = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? getDisplay()
                    : ((android.view.WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay();
            if (d != null) return d.getRefreshRate();
        } catch (Exception ignored) {}
        return 60f;
    }

    /** One-time device-tuned defaults; never overwrites user choices on later launches. */
    private void applyDeviceTuning(SharedPreferences prefs, boolean xiaomi, float refreshHz) {
        if (prefs.getBoolean("device_tuned", false)) return;
        int rate = DeviceProfile.recommendedSensorRate(xiaomi, refreshHz);
        float sm = DeviceProfile.recommendedSmoothing(xiaomi, refreshHz);
        float dz = DeviceProfile.recommendedDeadzone(xiaomi, refreshHz);
        prefs.edit()
                .putInt("sensor_rate", rate)
                .putFloat("smoothing", sm)
                .putFloat("deadzone", dz)
                .putBoolean("device_tuned", true)
                .apply();
        if (xiaomi) {
            Toast.makeText(this, "Применены настройки для HyperOS: макс. частота датчика, низкая задержка", Toast.LENGTH_LONG).show();
        }
    }

    private void setupXiaomiPanel(boolean xiaomi, float refreshHz) {
        android.view.View card = findViewById(R.id.xiaomiCard);
        if (!xiaomi) return;
        card.setVisibility(android.view.View.VISIBLE);
        String os = readSystemProperty("ro.mi.os.version.incremental");
        String display = Build.DISPLAY;
        boolean hyper2 = DeviceProfile.isHyperOs2(os, display);
        ((TextView) findViewById(R.id.xiaomiHint)).setText(
                (hyper2 ? "Обнаружена HyperOS 2 · " : "Обнаружено устройство Xiaomi/Redmi · ")
                + String.format("%.0f Гц экран.\n", refreshHz)
                + "HyperOS замораживает фоновые службы и может скрывать оверлей в игре. "
                + "Нажми обе кнопки: «Без ограничений» по батарее и «Автозапуск». "
                + "В Game Turbo отключи «Чистый экран»/запрет плавающих окон, если кнопка пропадает.");
    }

    private static String readSystemProperty(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            return String.valueOf(sp.getMethod("get", String.class).invoke(null, key));
        } catch (Exception ignored) { return ""; }
    }

    /** Whitelist Gyro Aim from HyperOS / Android battery restrictions. */
    private void openBatteryWhitelist() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
            Toast.makeText(this, "Без ограничений уже включено ✅", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            openAppDetails();
        }
    }

    /** Xiaomi autostart management (component differs between MIUI and HyperOS 2). */
    private void openAutostartSettings() {
        try {
            Intent i = new Intent("miui.intent.action.APP_PERM_EDITOR")
                    .setClassName("com.miui.securitycenter",
                            "com.miui.permcenter.autostart.AutoStartManagementActivity")
                    .putExtra("extra_pkgname", getPackageName());
            startActivity(i);
        } catch (Exception e) {
            openAppDetails();
        }
    }

    private void openAppDetails() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception ignored) {}
    }

    private void setZone(float x, float y) {
        getSharedPreferences("gyroaim", MODE_PRIVATE).edit()
                .putFloat("area_x", x).putFloat("area_y", y).apply();
        areaXSeek.setProgress(Math.round(x * 100));
        areaYSeek.setProgress(Math.round(y * 100));
        areaXLabel.setText(String.format("%.2f", x));
        areaYLabel.setText(String.format("%.2f", y));
        OverlayService.refreshUi();
        Toast.makeText(this, String.format("Зона свайпа: %.2f / %.2f", x, y), Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
        handler.removeCallbacks(statusTicker);
        handler.post(statusTicker);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(statusTicker);
        super.onPause();
    }

    private void detectGameCandidates(SharedPreferences prefs) {
        java.util.Set<String> found = new java.util.LinkedHashSet<>();
        for (ApplicationInfo app : getPackageManager().getInstalledApplications(0)) {
            if ((app.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
            if (TargetMatcher.looksLikeMinecraft(app.loadLabel(getPackageManager()).toString(), app.packageName)) {
                found.add(app.packageName);
            }
        }
        StringBuilder csv = new StringBuilder();
        for (String p : found) {
            if (csv.length() > 0) csv.append(',');
            csv.append(p);
        }
        prefs.edit().putString("candidate_packages", csv.toString()).apply();
        OverlayService.refreshUi();
    }

    private String guessGamePackage() {
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        for (ApplicationInfo app : apps) {
            if ((app.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
            if (TargetMatcher.isGamePackage(app.packageName, "")) return app.packageName;
        }
        return null;
    }

    /** Let the user choose the exact Minecraft package (official, modded or pirate build). */
    private void showGamePicker() {
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        List<String> names = new ArrayList<>();
        List<String>pkgs = new ArrayList<>();
        List<String> candidates = new ArrayList<>();
        List<String> candidateNames = new ArrayList<>();

        names.add("Любое приложение (авто, рекомендуется)");
        pkgs.add("");
        for (ApplicationInfo app : apps) {
            if ((app.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
            String label = app.loadLabel(pm).toString();
            String entry = label + "  (" + app.packageName + ")";
            if (TargetMatcher.isGamePackage(app.packageName, "")) {
                candidateNames.add("★ " + entry);
                candidates.add(app.packageName);
            } else {
                names.add(entry);
                pkgs.add(app.packageName);
            }
        }
        // Put detected Minecraft-like packages right after "Any app"
        names.addAll(0, candidateNames);
        pkgs.addAll(0, candidates);

        final String[] items = names.toArray(new String[0]);
        final String[] values = pkgs.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("Выбери игру для гироскопа")
                .setMessage("Если игра не в списке — оставь «Любое приложение»: тогда гиро работает в любой игре, включая неофициальные сборки.")
                .setItems(items, (dialog, which) -> {
                    String chosen = values[which];
                    SharedPreferences.Editor e = getSharedPreferences("gyroaim", MODE_PRIVATE).edit();
                    e.putString("target_package", chosen);
                    if (!chosen.isEmpty()) e.putBoolean("only_mc", true);
                    e.apply();
                    OverlayService.refreshUi();
                    updateStatus();
                    Toast.makeText(this, chosen.isEmpty() ? "Режим: любое приложение" : "Выбрано: " + chosen, Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void applyPreset(float main, float x, float y, float dz, float sm) {
        SharedPreferences.Editor e = getSharedPreferences("gyroaim", MODE_PRIVATE).edit();
        e.putFloat("sensitivity", main)
         .putFloat("sens_x", x)
         .putFloat("sens_y", y)
         .putFloat("deadzone", dz)
         .putFloat("smoothing", sm)
         .apply();
        recreate();
        OverlayService.refreshUi();
        Toast.makeText(this, "Профиль применён", Toast.LENGTH_SHORT).show();
    }

    /** One-time setup guide: the 3 permissions that are mandatory for tilt control. */
    private void showFirstRunGuide() {
        new AlertDialog.Builder(this)
                .setTitle("Gyro Aim — первая настройка")
                .setMessage(
                        "Наклон телефона будет поворачивать камеру в Minecraft (включая неофициальные сборки).\n\n" +
                        "1) Включи «Gyro Aim» в Спец. возможностях — без этого свайпы не отправляются.\n" +
                        "   Если переключатель не включается: настройки приложения → ⋮ → «Разрешить ограниченные настройки».\n" +
                        "2) Разреши «Поверх других приложений».\n" +
                        "3) Нажми «Запустить плавающую кнопку» и открой игру — гиро включится сам.\n\n" +
                        (DeviceProfile.isXiaomi(Build.MANUFACTURER) || DeviceProfile.isXiaomi(Build.BRAND)
                                ? "Для Redmi/HyperOS 2 дополнительно нажми «Батарея: без ограничений» и «Автозапуск» в карточке ниже.\n\n"
                                : "") +
                        "Если камера крутится не в ту сторону: кнопки «⇄ X» / «⇅ Y» в окне «Управление».")
                .setPositiveButton("Открыть спец. возможности", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                        Toast.makeText(this, "Найди 'Gyro Aim' и включи его", Toast.LENGTH_LONG).show();
                    } catch (Exception ignored) {}
                })
                .setNegativeButton("Позже", null)
                .show();
    }

    private void updateStatus() {
        boolean overlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this);
        boolean acc = GyroAimService.isConnected();
        boolean running = OverlayService.isRunning();
        boolean enabled = GyroAimService.isEnabled();
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean batteryOk = pm == null || pm.isIgnoringBatteryOptimizations(getPackageName());
        String s = "Статус:\n";
        if (DeviceProfile.isXiaomi(Build.MANUFACTURER) || DeviceProfile.isXiaomi(Build.BRAND)) {
            s += "• Батарея без ограничений: " + (batteryOk ? "✅ да" : "❌ нет (кнопка ниже)") + "\n";
        }
        s += "• Спец. возможности: " + (acc ? "✅ ВКЛ" : "❌ ВЫКЛ (нужно включить)") + "\n";
        s += "• Поверх других окон: " + (overlay ? "✅ ДА" : "❌ НЕТ") + "\n";
        s += "• Сервис: " + (running ? "✅ запущен" : "⏹ остановлен") + "\n";
        SharedPreferences prefs = getSharedPreferences("gyroaim", MODE_PRIVATE);
        String target = prefs.getString("target_package", "");
        s += "• Активное окно: " + (GyroAimService.getForegroundPackage().isEmpty()
                ? "неизвестно" : GyroAimService.getForegroundPackage()) + "\n";
        s += "• Игра в фокусе: " + (GyroAimService.isMinecraftForeground() ? "✅ да" : "нет") + "\n";
        s += "• Выбранная игра: " + (target == null || target.isEmpty()
                ? "любая (авто)" : target) + "\n";
        s += "• Гиро: " + (enabled ? "✅ АКТИВЕН" : "⏸ пауза");
        statusText.setText(s);

        boolean ready = acc && overlay && running && enabled;
        if (ready) {
            readinessText.setBackgroundColor(0xFF2E7D32);
            readinessText.setText("✅ ВСЁ ГОТОВО — открой игру и наклоняй телефон");
        } else {
            readinessText.setBackgroundColor(0xFFB26A00);
            StringBuilder missing = new StringBuilder("⚠ Не всё готово: ");
            if (!acc) missing.append("включи спец. возможности (кнопка 1); ");
            if (!batteryOk && (DeviceProfile.isXiaomi(Build.MANUFACTURER)
                    || DeviceProfile.isXiaomi(Build.BRAND))) {
                missing.append("разреши работу в фоне (HyperOS); ");
            }
            if (!overlay) missing.append("разреши поверх окон (кнопка 2); ");
            if (!running) missing.append("запусти сервис (кнопка 3); ");
            if (!enabled) missing.append("включи гиро тапом по кнопке");
            readinessText.setText(missing.toString());
        }
    }

    private abstract static class SimpleSeekBarListener implements SeekBar.OnSeekBarChangeListener {
        @Override public void onStartTrackingTouch(SeekBar seekBar) {}
        @Override public void onStopTrackingTouch(SeekBar seekBar) {}
    }
}
