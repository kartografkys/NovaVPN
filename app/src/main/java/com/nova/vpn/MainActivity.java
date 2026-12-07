package com.nova.vpn;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.net.VpnService;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQUEST_IMPORT = 100;
    private static final int REQUEST_VPN_PERMISSION = 201;
    private static final String CONFIG_FILE = "active-wireguard.conf";

    private final int background = Color.rgb(10, 6, 18);
    private final int pink = Color.rgb(177, 75, 255);
    private final int cyan = Color.rgb(205, 145, 255);
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private TextView status;
    private TextView profile;
    private Button connectButton;
    private GoBackend backend;
    private boolean connected = false;
    private boolean busy = false;

    private final Tunnel tunnel = new Tunnel() {
        @Override
        public String getName() {
            return "izotop";
        }

        @Override
        public void onStateChange(State newState) {
            runOnUiThread(() -> {
                connected = newState == State.UP;
                busy = false;
                renderState();
            });
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildScreen();
        refreshProfile();
        renderState();
    }

    private void buildScreen() {
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        root.setBackgroundColor(background);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);

        TextView logo = new TextView(this);
        logo.setText("");
        logo.setTextColor(Color.WHITE);
        logo.setTextSize(25);
        logo.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        logo.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable logoBg = new android.graphics.drawable.GradientDrawable();
        logoBg.setColor(Color.rgb(55, 24, 82));
        logoBg.setCornerRadius(dp(15));
        logo.setBackground(logoBg);
        android.widget.ImageView cover = new android.widget.ImageView(this);
        cover.setImageResource(com.nova.vpn.R.drawable.izotop);
        cover.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(logoBg);
        cover.setClipToOutline(true);
        header.addView(cover, new LinearLayout.LayoutParams(dp(54), dp(54)));
        

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.setPadding(dp(12), 0, 0, 0);
        TextView title = new TextView(this);
        title.setText("ИЗОТОП");
        title.setTextColor(Color.WHITE);
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        brand.addView(title);
        TextView version = new TextView(this);
        version.setText("VPN  •  v2.0");
        version.setTextColor(Color.GRAY);
        version.setTextSize(13);
        brand.addView(version);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));

        TextView protocol = chip("WIREGUARD");
        header.addView(protocol);
        root.addView(header);

        LinearLayout mode = new LinearLayout(this);
        mode.setOrientation(LinearLayout.HORIZONTAL);
        mode.setPadding(dp(5), dp(5), dp(5), dp(5));
        mode.setBackground(round(Color.rgb(39, 39, 39), 22));
        LinearLayout.LayoutParams modeParams = new LinearLayout.LayoutParams(-1, dp(58));
        modeParams.topMargin = dp(28);
        root.addView(mode, modeParams);

        TextView allTraffic = new TextView(this);
        allTraffic.setText("Весь интернет");
        allTraffic.setTextColor(Color.rgb(35, 18, 50));
        allTraffic.setTextSize(16);
        allTraffic.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        allTraffic.setGravity(Gravity.CENTER);
        allTraffic.setBackground(round(Color.rgb(194, 130, 255), 18));
        mode.addView(allTraffic, new LinearLayout.LayoutParams(0, -1, 1));

        TextView servers = new TextView(this);
        servers.setText("Мои серверы");
        servers.setTextColor(Color.LTGRAY);
        servers.setTextSize(15);
        servers.setGravity(Gravity.CENTER);
        mode.addView(servers, new LinearLayout.LayoutParams(0, -1, 1));

        status = new TextView(this);
        status.setText("НЕ ПОДКЛЮЧЕНО");
        status.setTextColor(Color.LTGRAY);
        status.setTextSize(14);
        status.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        status.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = dp(28);
        root.addView(status, statusParams);

        connectButton = new Button(this);
        connectButton.setAllCaps(false);
        connectButton.setTextColor(Color.WHITE);
        connectButton.setTextSize(21);
        connectButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        connectButton.setGravity(Gravity.CENTER);
        connectButton.setBackground(circle(Color.rgb(139, 55, 205)));
        connectButton.setMinWidth(0);
        connectButton.setMinHeight(0);
        connectButton.setPadding(dp(18), dp(18), dp(18), dp(18));
        connectButton.setElevation(dp(8));
        connectButton.setOnClickListener(v -> toggleTunnel());
        LinearLayout.LayoutParams connectParams = new LinearLayout.LayoutParams(dp(300), dp(300));
        connectParams.gravity = Gravity.CENTER_HORIZONTAL;
        connectParams.topMargin = dp(18);
        root.addView(connectButton, connectParams);

        profile = new TextView(this);
        profile.setTextColor(Color.WHITE);
        profile.setTextSize(14);
        profile.setGravity(Gravity.CENTER);
        profile.setPadding(dp(8), dp(24), dp(8), dp(18));
        root.addView(profile);

        Button importButton = new Button(this);
        importButton.setText("ИМПОРТИРОВАТЬ КОНФИГ .CONF");
        importButton.setTextColor(Color.WHITE);
        importButton.setTextSize(15);
        importButton.setAllCaps(false);
        importButton.setBackground(round(Color.rgb(42, 25, 58), 28));
        importButton.setOnClickListener(v -> openConfigPicker());
        root.addView(importButton, new LinearLayout.LayoutParams(-1, dp(58)));

        TextView note = new TextView(this);
        note.setText("Без подписки и рекламы  •  Твой VPN под твоим контролем");
        note.setTextColor(Color.GRAY);
        note.setTextSize(11);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, dp(18), 0, 0);
        root.addView(note);

        scroll.addView(root);
        setContentView(scroll);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private android.graphics.drawable.GradientDrawable round(int color, int radius) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private android.graphics.drawable.GradientDrawable circle(int color) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(color);
        d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        return d;
    }

    private TextView chip(String label) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(10);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(9), dp(12), dp(9));
        t.setBackground(round(Color.rgb(43, 43, 43), 24));
        return t;
    }

    private void openConfigPicker() {
        if (connected || busy) {
            Toast.makeText(this, "Сначала отключи VPN", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, REQUEST_IMPORT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_IMPORT && resultCode == RESULT_OK && data != null) {
            importConfig(data.getData());
        } else if (requestCode == REQUEST_VPN_PERMISSION) {
            if (resultCode == RESULT_OK) {
                startTunnel();
            } else {
                Toast.makeText(this, "Разрешение VPN не выдано", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void importConfig(Uri uri) {
        if (uri == null) return;
        try (InputStream input = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (input == null) throw new IllegalArgumentException("Не удалось открыть файл");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > 256 * 1024) {
                    throw new IllegalArgumentException("Файл конфигурации слишком большой");
                }
                output.write(buffer, 0, count);
            }
            byte[] bytes = output.toByteArray();
            Config parsed = Config.parse(new ByteArrayInputStream(bytes));
            if (parsed.getPeers().isEmpty()) {
                throw new IllegalArgumentException("В конфигурации нет секции [Peer]");
            }
            try (FileOutputStream file = openFileOutput(CONFIG_FILE, MODE_PRIVATE)) {
                file.write(bytes);
            }
            refreshProfile();
            Toast.makeText(this, "Конфигурация проверена и сохранена", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Ошибка конфигурации: " + safeMessage(e), Toast.LENGTH_LONG).show();
        }
    }

    private void toggleTunnel() {
        if (busy) return;
        if (connected) {
            stopTunnel();
            return;
        }
        if (!new File(getFilesDir(), CONFIG_FILE).exists()) {
            Toast.makeText(this, "Сначала импортируй WireGuard .conf", Toast.LENGTH_LONG).show();
            return;
        }
        Intent permissionIntent = VpnService.prepare(this);
        if (permissionIntent != null) {
            startActivityForResult(permissionIntent, REQUEST_VPN_PERMISSION);
        } else {
            startTunnel();
        }
    }

    private void startTunnel() {
        busy = true;
        renderState();
        executor.execute(() -> {
            try {
                if (backend == null) backend = new GoBackend(getApplicationContext());
                Config config;
                try (FileInputStream input = new FileInputStream(
                        new File(getFilesDir(), CONFIG_FILE))) {
                    config = Config.parse(input);
                }
                backend.setState(tunnel, Tunnel.State.UP, config);
                runOnUiThread(() -> {
                    connected = true;
                    busy = false;
                    renderState();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    connected = false;
                    busy = false;
                    renderState();
                    Toast.makeText(this, "Не удалось подключиться: " + safeMessage(e),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void stopTunnel() {
        busy = true;
        renderState();
        executor.execute(() -> {
            try {
                if (backend != null) backend.setState(tunnel, Tunnel.State.DOWN, null);
                runOnUiThread(() -> {
                    connected = false;
                    busy = false;
                    renderState();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    busy = false;
                    renderState();
                    Toast.makeText(this, "Ошибка отключения: " + safeMessage(e),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void refreshProfile() {
        File config = new File(getFilesDir(), CONFIG_FILE);
        profile.setText(config.exists()
                ? "ПРОФИЛЬ: импортированная конфигурация"
                : "ПРОФИЛЬ: конфигурация не добавлена");
    }

    private void renderState() {
        if (status == null || connectButton == null) return;
        if (busy) {
            status.setText("● ПОДКЛЮЧЕНИЕ…");
            status.setTextColor(cyan);
            connectButton.setText("…\nПОДКЛЮЧЕНИЕ");
            connectButton.setEnabled(false);
        } else if (connected) {
            status.setText("● VPN ПОДКЛЮЧЁН");
            status.setTextColor(Color.rgb(80, 230, 130));
            connectButton.setText("Ⅱ\nОТКЛЮЧИТЬ");
            connectButton.setEnabled(true);
        } else {
            status.setText("● НЕ ПОДКЛЮЧЕНО");
            status.setTextColor(Color.LTGRAY);
            connectButton.setText("▶\nПОДКЛЮЧИТЬ");
            connectButton.setEnabled(true);
        }
        refreshProfile();
    }

    private String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName() : message;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }
}
