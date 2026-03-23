package com.example.fileshare;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.wifi.p2p.WifiP2pConfig;
import android.net.wifi.p2p.WifiP2pDevice;
import android.net.wifi.p2p.WifiP2pDeviceList;
import android.net.wifi.p2p.WifiP2pManager;
import android.net.wifi.p2p.WifiP2pManager.Channel;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1001;

    private WifiP2pManager manager;
    private Channel channel;
    private ListView devicesListView;
    private Button discoverBtn, sendFilesBtn, receiveFilesBtn, historyBtn;
    private TextView statusText;

    private ArrayAdapter<String> devicesAdapter;
    private List<WifiP2pDevice> peers = new ArrayList<>();
    private boolean isWifiP2pEnabled = false;
    private boolean hasLocationPermissions = false;
    private boolean isReceiverRegistered = false;

    private final IntentFilter intentFilter = new IntentFilter();
    private BroadcastReceiver receiver = null;

    // Broadcast receiver for transfer updates
    private final BroadcastReceiver transferUpdateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if ("STATUS_MESSAGE".equals(action)) {
                String message = intent.getStringExtra("message");
                statusText.setText(message);
            } else if ("TRANSFER_STARTED".equals(action)) {
                String fileName = intent.getStringExtra("fileName");
                String deviceName = intent.getStringExtra("deviceName");
                statusText.setText("Sending: " + fileName + " to " + deviceName);
            } else if ("TRANSFER_PROGRESS".equals(action)) {
                String fileName = intent.getStringExtra("fileName");
                int progress = intent.getIntExtra("progress", 0);
                statusText.setText("Sending " + fileName + ": " + progress + "%");
            } else if ("TRANSFER_COMPLETE".equals(action)) {
                String fileName = intent.getStringExtra("fileName");
                statusText.setText("Sent: " + fileName);
                Toast.makeText(MainActivity.this, "File sent successfully!", Toast.LENGTH_SHORT).show();
            } else if ("TRANSFER_ERROR".equals(action)) {
                String error = intent.getStringExtra("error");
                statusText.setText("Transfer failed: " + error);
                Toast.makeText(MainActivity.this, "Transfer failed: " + error, Toast.LENGTH_LONG).show();
            } else if ("RECEIVE_STARTED".equals(action)) {
                String fileName = intent.getStringExtra("fileName");
                statusText.setText("Receiving: " + fileName);
            } else if ("RECEIVE_PROGRESS".equals(action)) {
                String fileName = intent.getStringExtra("fileName");
                int progress = intent.getIntExtra("progress", 0);
                statusText.setText("Receiving " + fileName + ": " + progress + "%");
            } else if ("RECEIVE_COMPLETE".equals(action)) {
                String fileName = intent.getStringExtra("fileName");
                statusText.setText("Received: " + fileName);
                Toast.makeText(MainActivity.this, "File received: " + fileName, Toast.LENGTH_SHORT).show();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Log.d(TAG, "onCreate: Initializing MainActivity");

        // Initialize UI components
        discoverBtn = findViewById(R.id.discover_btn);
        sendFilesBtn = findViewById(R.id.send_files_btn);
        receiveFilesBtn = findViewById(R.id.receive_files_btn);
        historyBtn = findViewById(R.id.history_btn);
        devicesListView = findViewById(R.id.devices_list);
        statusText = findViewById(R.id.status_text);

        // Initialize WifiP2p components
        manager = (WifiP2pManager) getSystemService(Context.WIFI_P2P_SERVICE);
        if (manager == null) {
            Log.e(TAG, "Wi-Fi Direct is not supported on this device");
            showUnsupportedDialog();
            return;
        }

        channel = manager.initialize(this, getMainLooper(), new WifiP2pManager.ChannelListener() {
            @Override
            public void onChannelDisconnected() {
                Log.w(TAG, "Channel disconnected");
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "Reconnecting...", Toast.LENGTH_SHORT).show();
                });
            }
        });

        // Set up intent filters
        intentFilter.addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION);
        intentFilter.addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION);
        intentFilter.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION);
        intentFilter.addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION);

        // Set up devices list adapter
        devicesAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        devicesListView.setAdapter(devicesAdapter);

        // Set up click listeners
        discoverBtn.setOnClickListener(v -> {
            if (hasLocationPermissions) {
                discoverPeers();
            } else {
                requestLocationPermissions();
            }
        });

        sendFilesBtn.setOnClickListener(v -> openFilePicker());
        receiveFilesBtn.setOnClickListener(v -> startReceiving());
        historyBtn.setOnClickListener(v -> openHistory());

        devicesListView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < peers.size()) {
                connectToPeer(peers.get(position));
            }
        });

        // Check permissions
        checkPermissions();

        // Register transfer update receiver
        IntentFilter transferFilter = new IntentFilter();
        transferFilter.addAction("STATUS_MESSAGE");
        transferFilter.addAction("TRANSFER_STARTED");
        transferFilter.addAction("TRANSFER_PROGRESS");
        transferFilter.addAction("TRANSFER_COMPLETE");
        transferFilter.addAction("TRANSFER_ERROR");
        transferFilter.addAction("RECEIVE_STARTED");
        transferFilter.addAction("RECEIVE_PROGRESS");
        transferFilter.addAction("RECEIVE_COMPLETE");
        LocalBroadcastManager.getInstance(this).registerReceiver(transferUpdateReceiver, transferFilter);
    }

    private void checkPermissions() {
        Log.d(TAG, "Checking permissions");

        // Check location permissions
        boolean hasLocation = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean hasNearbyWifi = true;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasNearbyWifi = ContextCompat.checkSelfPermission(this, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED;
        }

        hasLocationPermissions = hasLocation && hasNearbyWifi;

        updateUI();

        // If we don't have location permissions, request them
        if (!hasLocationPermissions) {
            requestLocationPermissions();
        }
    }

    private void requestLocationPermissions() {
        Log.d(TAG, "Requesting location permissions");

        List<String> permissionsToRequest = new ArrayList<>();

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            permissionsToRequest.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.NEARBY_WIFI_DEVICES) != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.NEARBY_WIFI_DEVICES);
            }
        }

        if (!permissionsToRequest.isEmpty()) {
            ActivityCompat.requestPermissions(MainActivity.this,
                    permissionsToRequest.toArray(new String[0]), LOCATION_PERMISSION_REQUEST_CODE);
        }
    }

    private void showUnsupportedDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Device Not Supported")
                .setMessage("Your device does not support Wi-Fi Direct. This app requires Wi-Fi Direct capability to function.")
                .setPositiveButton("OK", (dialog, which) -> finish())
                .setCancelable(false)
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        Log.d(TAG, "onRequestPermissionsResult: requestCode=" + requestCode);

        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            boolean allGranted = true;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    allGranted = false;
                    break;
                }
            }

            if (allGranted) {
                hasLocationPermissions = true;
                Toast.makeText(this, "Permissions granted!", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Some permissions were denied", Toast.LENGTH_LONG).show();
            }
            updateUI();
        }
    }

    private void updateUI() {
        runOnUiThread(() -> {
            if (hasLocationPermissions) {
                statusText.setText("Ready to discover devices");
                discoverBtn.setText("Discover Devices");
                discoverBtn.setEnabled(true);
            } else {
                statusText.setText("Permissions needed for device discovery");
                discoverBtn.setText("Discover Devices");
                discoverBtn.setEnabled(true);
            }

            // Always enable buttons
            sendFilesBtn.setEnabled(true);
            receiveFilesBtn.setEnabled(true);
            historyBtn.setEnabled(true);
        });
    }

    private void discoverPeers() {
        if (!hasLocationPermissions) {
            Toast.makeText(this, "Please grant location permissions first", Toast.LENGTH_SHORT).show();
            requestLocationPermissions();
            return;
        }

        if (!isWifiP2pEnabled) {
            Toast.makeText(this, "Wi-Fi Direct is not enabled on your device", Toast.LENGTH_LONG).show();
            statusText.setText("Please enable Wi-Fi Direct in system settings");
            showWifiDirectEnableDialog();
            return;
        }

        statusText.setText("Discovering peers...");
        discoverBtn.setEnabled(false);
        Log.d(TAG, "Starting peer discovery");

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestLocationPermissions();
            discoverBtn.setEnabled(true);
            return;
        }

        manager.discoverPeers(channel, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                Log.d(TAG, "Discovery initiated successfully");
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "Looking for devices...", Toast.LENGTH_SHORT).show();
                    statusText.setText("Scanning for devices...");

                    // Re-enable discover button after 5 seconds
                    discoverBtn.postDelayed(() -> {
                        discoverBtn.setEnabled(true);
                        discoverBtn.setText("Discover Again");
                    }, 5000);
                });
            }

            @Override
            public void onFailure(int reason) {
                Log.e(TAG, "Discovery failed with reason: " + reason);
                runOnUiThread(() -> {
                    String errorMsg = getErrorString(reason);
                    Toast.makeText(MainActivity.this, errorMsg, Toast.LENGTH_LONG).show();
                    statusText.setText("Discovery failed - tap Discover to retry");
                    discoverBtn.setEnabled(true);
                });
            }
        });
    }

    private void showWifiDirectEnableDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Enable Wi-Fi Direct")
                .setMessage("Wi-Fi Direct is currently disabled. Please enable it in your device settings:\n\n1. Go to Settings\n2. Tap Connections\n3. Tap Wi-Fi\n4. Tap Wi-Fi Direct\n5. Enable it")
                .setPositiveButton("OK", null)
                .setNegativeButton("Open Settings", (dialog, which) -> {
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS));
                    } catch (Exception e) {
                        Toast.makeText(this, "Please open Settings manually", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private String getErrorString(int errorCode) {
        switch (errorCode) {
            case WifiP2pManager.P2P_UNSUPPORTED:
                return "Wi-Fi Direct not supported";
            case WifiP2pManager.BUSY:
                return "System busy, try again";
            case WifiP2pManager.ERROR:
                return "Internal error occurred";
            default:
                return "Failed to start discovery";
        }
    }

    private void connectToPeer(WifiP2pDevice device) {
        if (!hasLocationPermissions) {
            Toast.makeText(this, "Permissions required for connection", Toast.LENGTH_SHORT).show();
            return;
        }

        Log.d(TAG, "Attempting to connect to: " + device.deviceName);
        statusText.setText("Connecting to " + device.deviceName + "...");

        WifiP2pConfig config = new WifiP2pConfig();
        config.deviceAddress = device.deviceAddress;
        config.groupOwnerIntent = 0;

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Location permission required for connection", Toast.LENGTH_SHORT).show();
            return;
        }

        manager.connect(channel, config, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                Log.d(TAG, "Connection initiated successfully to: " + device.deviceName);
                runOnUiThread(() -> {
                    statusText.setText("Connected to: " + device.deviceName);
                    Toast.makeText(MainActivity.this, "Connected to " + device.deviceName, Toast.LENGTH_SHORT).show();
                    sendFilesBtn.setEnabled(true);
                });
            }

            @Override
            public void onFailure(int reason) {
                Log.e(TAG, "Connection failed to " + device.deviceName + ", reason: " + reason);
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "Connection failed", Toast.LENGTH_LONG).show();
                    statusText.setText("Connection failed");
                });
            }
        });
    }

    private void openFilePicker() {
        Intent intent = new Intent(this, FilePickerActivity.class);
        startActivity(intent);
    }

    private void startReceiving() {
        // Start the file transfer service in receive mode
        Intent serviceIntent = new Intent(this, FileTransferService.class);
        serviceIntent.setAction("START_RECEIVE");
        startService(serviceIntent);

        statusText.setText("Ready to receive files...");
        Toast.makeText(this, "Ready to receive files from other devices", Toast.LENGTH_LONG).show();
    }

    private void openHistory() {
        Intent intent = new Intent(this, TransferHistoryActivity.class);
        startActivity(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Log.d(TAG, "onResume: Registering broadcast receiver");
        if (receiver == null) {
            receiver = new WiFiDirectBroadcastReceiver(manager, channel, this);
        }
        if (!isReceiverRegistered) {
            registerReceiver(receiver, intentFilter);
            isReceiverRegistered = true;
        }

        // Re-check permissions and Wi-Fi Direct status
        checkPermissions();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Log.d(TAG, "onPause: Unregistering broadcast receiver");
        if (receiver != null && isReceiverRegistered) {
            unregisterReceiver(receiver);
            isReceiverRegistered = false;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.d(TAG, "onDestroy: Cleaning up");
        if (receiver != null && isReceiverRegistered) {
            unregisterReceiver(receiver);
        }
        LocalBroadcastManager.getInstance(this).unregisterReceiver(transferUpdateReceiver);
    }

    public void updateDeviceList(WifiP2pDeviceList deviceList) {
        Log.d(TAG, "updateDeviceList: Found " + deviceList.getDeviceList().size() + " devices");

        peers.clear();
        peers.addAll(deviceList.getDeviceList());

        List<String> deviceNames = new ArrayList<>();
        for (WifiP2pDevice device : peers) {
            String status = getDeviceStatus(device.status);
            deviceNames.add(device.deviceName + "\n" + status);
            Log.d(TAG, "Device: " + device.deviceName + " - " + status);
        }

        runOnUiThread(() -> {
            devicesAdapter.clear();
            if (deviceNames.isEmpty()) {
                devicesAdapter.add("No devices found\n\nMake sure:\n• Other devices have Wi-Fi Direct enabled\n• Devices are close to each other\n• Try discovering again");
                statusText.setText("No devices found");
            } else {
                devicesAdapter.addAll(deviceNames);
                statusText.setText("Found " + peers.size() + " device(s) - Tap to connect");
            }
            devicesAdapter.notifyDataSetChanged();
            discoverBtn.setEnabled(true);
        });
    }

    private String getDeviceStatus(int statusCode) {
        switch (statusCode) {
            case WifiP2pDevice.CONNECTED:
                return "Connected";
            case WifiP2pDevice.INVITED:
                return "Invited";
            case WifiP2pDevice.FAILED:
                return "Failed";
            case WifiP2pDevice.AVAILABLE:
                return "Available";
            case WifiP2pDevice.UNAVAILABLE:
                return "Unavailable";
            default:
                return "Unknown";
        }
    }

    public void setWifiP2pEnabled(boolean enabled) {
        this.isWifiP2pEnabled = enabled;
        runOnUiThread(() -> {
            if (!enabled) {
                devicesAdapter.clear();
                devicesAdapter.add("Wi-Fi Direct is disabled\n\nPlease enable it in:\nSettings → Connections → Wi-Fi → Wi-Fi Direct");
                statusText.setText("Wi-Fi Direct disabled - Enable in Settings");
                discoverBtn.setEnabled(false);
            } else {
                statusText.setText("Wi-Fi Direct enabled - Ready to discover");
                discoverBtn.setEnabled(true);
            }
            devicesAdapter.notifyDataSetChanged();
        });
    }

    public void onConnectionInfoAvailable(boolean connected) {
        runOnUiThread(() -> {
            if (connected) {
                statusText.setText("Connected - Ready for file transfer");
                sendFilesBtn.setEnabled(true);
                Toast.makeText(MainActivity.this, "Connected! You can now send files.", Toast.LENGTH_SHORT).show();
            } else {
                statusText.setText("Disconnected");
                sendFilesBtn.setEnabled(false);
            }
        });
    }
}