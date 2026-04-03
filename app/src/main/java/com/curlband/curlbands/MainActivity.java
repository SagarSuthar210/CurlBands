package com.curlband.curlbands;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import java.io.IOException;
import java.io.InputStream;
import java.util.Set;
import java.util.UUID;

public class MainActivity extends AppCompatActivity {

    private static final UUID BT_UUID =
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"); // standard SPP UUID

    private BluetoothAdapter btAdapter;
    private BluetoothSocket btSocket;
    private InputStream inputStream;
    private Thread readThread;
    private boolean running = false;

    private TextView tvStatus, tvAngle;
    private Button btnConnect;
    private Handler uiHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvStatus  = findViewById(R.id.tvStatus);
        tvAngle   = findViewById(R.id.tvAngle);
        btnConnect = findViewById(R.id.btnConnect);

        btAdapter = BluetoothAdapter.getDefaultAdapter();

        btnConnect.setOnClickListener(v -> connectToESP32());
    }

    private void connectToESP32() {
        if (ActivityCompat.checkSelfPermission(this,
                Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{
                            Manifest.permission.BLUETOOTH_CONNECT,
                            Manifest.permission.BLUETOOTH_SCAN,
                            Manifest.permission.ACCESS_FINE_LOCATION
                    }, 1);
            return;
        }

        Set<BluetoothDevice> pairedDevices = btAdapter.getBondedDevices();
        BluetoothDevice esp32 = null;

        for (BluetoothDevice device : pairedDevices) {
            if (device.getName() != null && device.getName().equals("ESP32_MPU")) {
                esp32 = device;
                break;
            }
        }

        if (esp32 == null) {
            Toast.makeText(this, "ESP32_MPU not found in paired devices", Toast.LENGTH_SHORT).show();
            return;
        }

        BluetoothDevice finalEsp32 = esp32;
        new Thread(() -> {
            try {
                btSocket = finalEsp32.createRfcommSocketToServiceRecord(BT_UUID);
                btSocket.connect();
                inputStream = btSocket.getInputStream();

                uiHandler.post(() -> {
                    tvStatus.setText("Connected to ESP32_MPU");
                    btnConnect.setEnabled(false);
                });

                startReading();

            } catch (IOException e) {
                uiHandler.post(() ->
                        Toast.makeText(this, "Connection failed: " + e.getMessage(),
                                Toast.LENGTH_LONG).show()
                );
            }
        }).start();
    }

    private void startReading() {
        running = true;
        readThread = new Thread(() -> {
            StringBuilder buffer = new StringBuilder();
            byte[] bytes = new byte[1024];

            while (running) {
                try {
                    int count = inputStream.read(bytes);
                    String chunk = new String(bytes, 0, count);
                    buffer.append(chunk);

                    int newlineIndex;
                    while ((newlineIndex = buffer.indexOf("\n")) != -1) {
                        String line = buffer.substring(0, newlineIndex).trim();
                        buffer.delete(0, newlineIndex + 1);

                        try {
                            String[] parts = line.split(",");
                            float roll  = Float.parseFloat(parts[0].trim());
                            float pitch = Float.parseFloat(parts[1].trim());
                            uiHandler.post(() ->
                                    tvAngle.setText(String.format("Roll: %.1f°\nPitch: %.1f°", roll, pitch))
                            );
                        } catch (NumberFormatException | ArrayIndexOutOfBoundsException ignored) {}
                    }

                } catch (IOException e) {
                    running = false;
                    uiHandler.post(() -> tvStatus.setText("Disconnected"));
                }
            }
        });
        readThread.start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        running = false;
        try {
            if (btSocket != null) btSocket.close();
        } catch (IOException ignored) {}
    }
}