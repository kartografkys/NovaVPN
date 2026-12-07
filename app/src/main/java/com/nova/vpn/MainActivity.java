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

    private final int background = Color.rgb(8, 5, 13);
    private final int pink = Color.rgb(255, 35, 135);
    private final int cyan = Color.rgb(0, 230, 255);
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
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(24, 28, 24, 24);
        root.setBackgroundColor(background);

        TextView title = new TextView(this);
        title.setText("ИЗОТОП");
        title.setTextColor(pink);
        title.setTextSize(34);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("VPN  •  ТВОЁ СОЕДИНЕНИЕ — ТВОИ ПРАВИЛА");
        subtitle.setTextColor(cyan);
        subtitle.setTextSize(11);
        subtitle.setGravity(Gravity.CENTER);
        root.addView(subtitle);

        TextView orb = new TextView(this);
        orb.setText("◉\n\nWIREGUARD");
        orb.setTextColor(cyan);
        orb.setTextSize(27);
        orb.setGravity(Gravity.CENTER);
        orb.setBackgroundColor(Color.rgb(25, 8, 24));
        LinearLayout.LayoutParams orbParams = new LinearLayout.LayoutParams(-1, 0, 1);
        orbParams.setMargins(0, 24, 0, 18);
        root.addView(orb, orbParams);

        status = new TextView(this);
        status.setTextColor(Color.LTGRAY);
        status.setTextSize(16);
        status.setGravity(Gravity.CENTER);
        root.addView(status);

        profile = new TextView(this);
        profile.setTextColor(Color.WHITE);
        profile.setTextSize(13);
        profile.setGravity(Gravity.CENTER);
        profile.setPadding(8, 12, 8, 18);
        root.addView(profile);

        connectButton = new Button(this);
        connectButton.setTextColor(Color.WHITE);
        connectButton.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(pink));
        connectButton.setOnClickListener(v -> toggleTunnel());
        root.addView(connectButton, new LinearLayout.LayoutParams(-1, -2));

        Button importButton = new Button(this);
        importButton.setText("ИМПОРТИРОВАТЬ .CONF");
        importButton.setTextColor(Color.WHITE);
        importButton.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(Color.rgb(55, 45, 70)));
        importButton.setOnClickListener(v -> openConfigPicker());
        LinearLayout.LayoutParams importParams = new LinearLayout.LayoutParams(-1, -2);
        importParams.topMargin = 10;
        root.addView(importButton, importParams);

        TextView footer = new TextView(this);
        footer.setText("\nКОНФИГУРАЦИЯ ХРАНИТСЯ ЛОКАЛЬНО НА УСТРОЙСТВЕ");
        footer.setTextColor(cyan);
        footer.setGravity(Gravity.CENTER);
        footer.setTextSize(10);
        root.addView(footer);

        setContentView(root);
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
            connectButton.setText("ПОДОЖДИ…");
            connectButton.setEnabled(false);
        } else if (connected) {
            status.setText("● VPN ПОДКЛЮЧЁН");
            status.setTextColor(Color.rgb(80, 230, 130));
            connectButton.setText("ОТКЛЮЧИТЬ VPN");
            connectButton.setEnabled(true);
        } else {
            status.setText("● НЕ ПОДКЛЮЧЕНО");
            status.setTextColor(Color.LTGRAY);
            connectButton.setText("ПОДКЛЮЧИТЬ VPN");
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
