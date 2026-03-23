package com.example.fileshare;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

public class TransferActivity extends AppCompatActivity {

    private static final String TAG = "TransferActivity";

    private TextView statusText, fileInfoText, progressText, speedText, timeText;
    private ProgressBar progressBar;
    private Button pauseBtn, cancelBtn, doneBtn;
    private boolean isPaused = false;

    private BroadcastReceiver transferUpdateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if ("TRANSFER_STARTED".equals(action)) {
                String fileName = intent.getStringExtra("fileName");
                String deviceName = intent.getStringExtra("deviceName");
                statusText.setText("Sending: " + fileName);
                fileInfoText.setText("To: " + deviceName);
            } else if ("TRANSFER_PROGRESS".equals(action)) {
                String fileName = intent.getStringExtra("fileName");
                int progress = intent.getIntExtra("progress", 0);
                long speed = intent.getLongExtra("speed", 0);
                long timeRemaining = intent.getLongExtra("timeRemaining", 0);

                progressBar.setProgress(progress);
                progressText.setText(progress + "%");
                speedText.setText("Speed: " + formatSpeed(speed));
                timeText.setText("Time left: " + formatTime(timeRemaining));
            } else if ("TRANSFER_COMPLETE".equals(action)) {
                String fileName = intent.getStringExtra("fileName");
                statusText.setText("Transfer Complete: " + fileName);
                progressBar.setProgress(100);
                progressText.setText("100%");
                // Disable pause button when complete
                pauseBtn.setEnabled(false);
                // Enable done button when transfer is complete
                doneBtn.setEnabled(true);
            } else if ("TRANSFER_ERROR".equals(action)) {
                String error = intent.getStringExtra("error");
                statusText.setText("Transfer Failed: " + error);
                progressBar.setProgress(0);
                progressText.setText("0%");
                speedText.setText("Speed: 0 B/s");
                timeText.setText("Time left: --:--");
                // Enable done button even on error
                doneBtn.setEnabled(true);
            } else if ("RECEIVE_STARTED".equals(action)) {
                String fileName = intent.getStringExtra("fileName");
                statusText.setText("Receiving: " + fileName);
                fileInfoText.setText("From: Peer Device");
            } else if ("RECEIVE_PROGRESS".equals(action)) {
                String fileName = intent.getStringExtra("fileName");
                int progress = intent.getIntExtra("progress", 0);
                long speed = intent.getLongExtra("speed", 0);

                progressBar.setProgress(progress);
                progressText.setText(progress + "%");
                speedText.setText("Speed: " + formatSpeed(speed));
            } else if ("RECEIVE_COMPLETE".equals(action)) {
                String fileName = intent.getStringExtra("fileName");
                statusText.setText("Receive Complete: " + fileName);
                progressBar.setProgress(100);
                progressText.setText("100%");
                // Disable pause button when complete
                pauseBtn.setEnabled(false);
                // Enable done button when receive is complete
                doneBtn.setEnabled(true);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_transfer);

        initializeViews();
        setupClickListeners();

        statusText.setText("Starting transfer...");
    }

    private void initializeViews() {
        statusText = findViewById(R.id.status_text);
        fileInfoText = findViewById(R.id.file_info_text);
        progressBar = findViewById(R.id.progress_bar);
        progressText = findViewById(R.id.progress_text);
        speedText = findViewById(R.id.speed_text);
        timeText = findViewById(R.id.time_text);
        pauseBtn = findViewById(R.id.pause_btn);
        cancelBtn = findViewById(R.id.cancel_btn);
        doneBtn = findViewById(R.id.done_btn);

        // Initially disable done button until transfer completes
        doneBtn.setEnabled(false);
    }

    private void setupClickListeners() {
        pauseBtn.setOnClickListener(v -> togglePause());
        cancelBtn.setOnClickListener(v -> cancelTransfer());
        doneBtn.setOnClickListener(v -> finishTransfer());
    }

    private void togglePause() {
        isPaused = !isPaused;
        Intent serviceIntent = new Intent(this, FileTransferService.class);

        if (isPaused) {
            serviceIntent.setAction("PAUSE_TRANSFER");
            pauseBtn.setText("Resume");
        } else {
            serviceIntent.setAction("RESUME_TRANSFER");
            pauseBtn.setText("Pause");
        }
        startService(serviceIntent);
    }

    private void cancelTransfer() {
        Intent serviceIntent = new Intent(this, FileTransferService.class);
        serviceIntent.setAction("CANCEL_TRANSFER");
        startService(serviceIntent);
        finish();
    }

    private void finishTransfer() {
        // Stop the transfer service
        Intent serviceIntent = new Intent(this, FileTransferService.class);
        serviceIntent.setAction("CANCEL_TRANSFER");
        startService(serviceIntent);

        // Go back to main activity
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private String formatSpeed(long speedBytesPerSec) {
        if (speedBytesPerSec < 1024) {
            return speedBytesPerSec + " B/s";
        } else if (speedBytesPerSec < 1024 * 1024) {
            return String.format("%.1f KB/s", speedBytesPerSec / 1024.0);
        } else {
            return String.format("%.1f MB/s", speedBytesPerSec / (1024.0 * 1024.0));
        }
    }

    private String formatTime(long seconds) {
        if (seconds <= 0) return "--:--";
        long minutes = seconds / 60;
        long remainingSeconds = seconds % 60;
        return String.format("%02d:%02d", minutes, remainingSeconds);
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter();
        filter.addAction("TRANSFER_STARTED");
        filter.addAction("TRANSFER_PROGRESS");
        filter.addAction("TRANSFER_COMPLETE");
        filter.addAction("TRANSFER_ERROR");
        filter.addAction("RECEIVE_STARTED");
        filter.addAction("RECEIVE_PROGRESS");
        filter.addAction("RECEIVE_COMPLETE");
        LocalBroadcastManager.getInstance(this).registerReceiver(transferUpdateReceiver, filter);
    }

    @Override
    protected void onPause() {
        super.onPause();
        LocalBroadcastManager.getInstance(this).unregisterReceiver(transferUpdateReceiver);
    }
}