package com.example.fileshare;

import android.app.Service;
import android.content.Intent;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Environment;
import android.os.IBinder;
import android.util.Log;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class FileTransferService extends Service {

    private static final String TAG = "FileTransferService";
    private static final int SERVER_PORT = 8988;
    private static final int BUFFER_SIZE = 8192;
    private static final int CONNECTION_TIMEOUT = 30000;

    private ServerSocket serverSocket;
    private AtomicBoolean isRunning = new AtomicBoolean(false);
    private AtomicBoolean isPaused = new AtomicBoolean(false);
    private TransferHistoryDbHelper dbHelper;

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "FileTransferService created");
        dbHelper = new TransferHistoryDbHelper(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "FileTransferService started with action: " + (intent != null ? intent.getAction() : "null"));

        if (intent != null) {
            String action = intent.getAction();
            if ("START_SEND".equals(action)) {
                List<Uri> fileUris = intent.getParcelableArrayListExtra("fileUris");
                String targetIp = intent.getStringExtra("targetIp");
                if (fileUris != null && !fileUris.isEmpty()) {
                    Log.d(TAG, "Starting file transfer with " + fileUris.size() + " files");
                    isRunning.set(true);
                    startFileTransfer(fileUris, targetIp);
                } else {
                    Log.e(TAG, "No file URIs provided for transfer");
                    broadcastStatusMessage("No files selected for transfer");
                }
            } else if ("START_RECEIVE".equals(action)) {
                Log.d(TAG, "Starting file receiver");
                isRunning.set(true);
                startFileReceiver();
            } else if ("PAUSE_TRANSFER".equals(action)) {
                Log.d(TAG, "Transfer paused");
                isPaused.set(true);
                broadcastStatusMessage("Transfer paused");
            } else if ("RESUME_TRANSFER".equals(action)) {
                Log.d(TAG, "Transfer resumed");
                isPaused.set(false);
                broadcastStatusMessage("Transfer resumed");
            } else if ("CANCEL_TRANSFER".equals(action)) {
                Log.d(TAG, "Transfer cancelled");
                stopTransfer();
            }
        }

        return START_STICKY;
    }

    private void startFileTransfer(List<Uri> fileUris, String targetIp) {
        new Thread(() -> {
            Socket clientSocket = null;
            DataOutputStream dataOutputStream = null;
            DataInputStream dataInputStream = null;

            try {
                String receiverIp = (targetIp != null) ? targetIp : "192.168.49.1";
                Log.d(TAG, "Connecting to receiver at: " + receiverIp + ":" + SERVER_PORT);
                broadcastStatusMessage("Connecting to receiver...");

                clientSocket = new Socket();
                clientSocket.connect(new java.net.InetSocketAddress(receiverIp, SERVER_PORT), CONNECTION_TIMEOUT);
                clientSocket.setKeepAlive(true);
                clientSocket.setTcpNoDelay(true);

                dataOutputStream = new DataOutputStream(clientSocket.getOutputStream());
                dataInputStream = new DataInputStream(clientSocket.getInputStream());

                // Send handshake
                dataOutputStream.writeUTF("HANDSHAKE");
                dataOutputStream.flush();

                clientSocket.setSoTimeout(5000);
                String handshakeResponse = dataInputStream.readUTF();
                if (!"READY".equals(handshakeResponse)) {
                    throw new Exception("Receiver not ready");
                }

                clientSocket.setSoTimeout(60000);

                dataOutputStream.writeInt(fileUris.size());
                dataOutputStream.flush();

                Log.d(TAG, "Starting transfer of " + fileUris.size() + " files");
                broadcastStatusMessage("Starting transfer of " + fileUris.size() + " files...");

                boolean allFilesTransferred = true;

                for (int i = 0; i < fileUris.size() && isRunning.get(); i++) {
                    Uri fileUri = fileUris.get(i);
                    String fileName = getFileName(fileUri);
                    long fileSize = getFileSize(fileUri);

                    Log.d(TAG, "Transferring file: " + fileName + " (Size: " + fileSize + " bytes)");
                    broadcastTransferStarted(fileName, "Peer Device");

                    if (fileSize <= 0) {
                        Log.e(TAG, "Invalid file size for: " + fileName);
                        broadcastTransferError("Invalid file size for: " + fileName);
                        allFilesTransferred = false;
                        continue;
                    }

                    dataOutputStream.writeUTF(fileName);
                    dataOutputStream.writeLong(fileSize);
                    dataOutputStream.flush();

                    String readySignal = dataInputStream.readUTF();
                    if (!"READY".equals(readySignal)) {
                        Log.e(TAG, "Receiver not ready for file: " + fileName);
                        broadcastTransferError("Receiver not ready for: " + fileName);
                        allFilesTransferred = false;
                        continue;
                    }

                    try (InputStream fileInputStream = getContentResolver().openInputStream(fileUri)) {
                        if (fileInputStream == null) {
                            Log.e(TAG, "Cannot open input stream for: " + fileName);
                            broadcastTransferError("Cannot open file: " + fileName);
                            allFilesTransferred = false;
                            continue;
                        }

                        dataOutputStream.writeUTF("START_DATA");
                        dataOutputStream.flush();

                        byte[] buffer = new byte[BUFFER_SIZE];
                        long totalBytesRead = 0;
                        int progress = 0;
                        long startTime = System.currentTimeMillis();
                        boolean fileTransferSuccess = true;

                        int bytesRead;
                        while ((bytesRead = fileInputStream.read(buffer)) != -1 && isRunning.get()) {
                            if (isPaused.get()) {
                                Log.d(TAG, "Transfer paused for: " + fileName);
                                broadcastTransferProgress(fileName, progress, 0, 0);
                                while (isPaused.get() && isRunning.get()) {
                                    Thread.sleep(100);
                                }
                                if (!isRunning.get()) break;
                                Log.d(TAG, "Transfer resumed for: " + fileName);
                            }

                            if (clientSocket.isClosed() || !clientSocket.isConnected()) {
                                throw new Exception("Connection lost");
                            }

                            dataOutputStream.write(buffer, 0, bytesRead);
                            totalBytesRead += bytesRead;

                            int newProgress = (int) ((totalBytesRead * 100) / fileSize);
                            if (newProgress != progress) {
                                progress = newProgress;

                                long currentTime = System.currentTimeMillis();
                                long elapsedTime = currentTime - startTime;
                                long speed = (elapsedTime > 0) ? (totalBytesRead * 1000) / elapsedTime : 0;
                                long timeRemaining = (speed > 0) ? (fileSize - totalBytesRead) / speed : 0;

                                broadcastTransferProgress(fileName, progress, speed, timeRemaining);
                                Log.d(TAG, "Progress for " + fileName + ": " + progress + "%");
                            }
                        }

                        dataOutputStream.flush();

                        if (isRunning.get() && totalBytesRead == fileSize) {
                            // Wait for receiver confirmation
                            String completionSignal = dataInputStream.readUTF();
                            if ("SUCCESS".equals(completionSignal)) {
                                broadcastTransferProgress(fileName, 100, 0, 0);
                                broadcastTransferComplete(fileName);
                                dbHelper.addTransferRecord(fileName, "Peer Device", "SENT", fileSize);
                                Log.d(TAG, "File transfer completed: " + fileName);
                            } else {
                                broadcastTransferError("Transfer failed for: " + fileName);
                                fileTransferSuccess = false;
                            }
                        } else {
                            fileTransferSuccess = false;
                            broadcastTransferError("File transfer incomplete for: " + fileName);
                        }

                        if (!fileTransferSuccess) {
                            allFilesTransferred = false;
                        }

                    } catch (Exception e) {
                        Log.e(TAG, "Error during file transfer for: " + fileName, e);
                        broadcastTransferError("Transfer failed for " + fileName);
                        allFilesTransferred = false;
                    }
                }

                if (isRunning.get() && allFilesTransferred) {
                    try {
                        dataOutputStream.writeUTF("ALL_COMPLETE");
                        dataOutputStream.flush();
                        Log.d(TAG, "All files transferred successfully");
                        broadcastStatusMessage("All files transferred successfully!");
                    } catch (Exception e) {
                        Log.e(TAG, "Error sending completion signal", e);
                    }
                } else if (!allFilesTransferred) {
                    broadcastTransferError("Some files failed to transfer");
                }

            } catch (java.net.SocketTimeoutException e) {
                Log.e(TAG, "Connection timeout", e);
                broadcastTransferError("Connection timeout: Make sure receiver is ready");
            } catch (java.net.ConnectException e) {
                Log.e(TAG, "Connection refused", e);
                broadcastTransferError("Cannot connect to receiver. Make sure receiver clicked 'Receive Files'");
            } catch (java.net.SocketException e) {
                if (e.getMessage().contains("Broken pipe") || e.getMessage().contains("Connection reset")) {
                    Log.e(TAG, "Connection lost", e);
                    broadcastTransferError("Connection lost during transfer");
                } else {
                    Log.e(TAG, "Socket error", e);
                    broadcastTransferError("Network error");
                }
            } catch (Exception e) {
                Log.e(TAG, "File transfer failed", e);
                broadcastTransferError("Transfer failed: " + e.getMessage());
            } finally {
                if (isRunning.get()) {
                    new Thread(() -> {
                        try {
                            Thread.sleep(2000);
                        } catch (InterruptedException e) {
                            Log.e(TAG, "Sleep interrupted", e);
                        } finally {
                            stopSelf();
                        }
                    }).start();
                }

                try {
                    if (dataOutputStream != null) dataOutputStream.close();
                    if (dataInputStream != null) dataInputStream.close();
                    if (clientSocket != null) clientSocket.close();
                } catch (Exception e) {
                    Log.e(TAG, "Error closing resources", e);
                }
            }
        }).start();
    }

    private void startFileReceiver() {
        new Thread(() -> {
            try {
                if (serverSocket != null && !serverSocket.isClosed()) {
                    try {
                        serverSocket.close();
                        Log.d(TAG, "Closed existing server socket");
                        Thread.sleep(1000);
                    } catch (Exception e) {
                        Log.e(TAG, "Error closing existing server socket", e);
                    }
                }

                Log.d(TAG, "Starting file receiver on port: " + SERVER_PORT);

                serverSocket = new ServerSocket(SERVER_PORT);
                serverSocket.setReuseAddress(true);
                isRunning.set(true);

                broadcastStatusMessage("Ready to receive files. Waiting for sender...");

                while (isRunning.get()) {
                    try {
                        Log.d(TAG, "Waiting for incoming connections...");
                        Socket clientSocket = serverSocket.accept();
                        clientSocket.setKeepAlive(true);
                        clientSocket.setTcpNoDelay(true);
                        clientSocket.setSoTimeout(60000);

                        Log.d(TAG, "Incoming connection accepted from: " + clientSocket.getInetAddress());
                        broadcastStatusMessage("Connection established. Ready for transfer...");

                        new FileReceiverTask(clientSocket).execute();

                    } catch (java.net.SocketTimeoutException e) {
                        Log.d(TAG, "Accept timeout, continuing to wait...");
                    } catch (Exception e) {
                        if (isRunning.get()) {
                            Log.e(TAG, "Error accepting connection", e);
                        }
                    }
                }

            } catch (java.net.BindException e) {
                Log.e(TAG, "Port already in use", e);
                broadcastStatusMessage("Port busy. Please wait and try 'Receive Files' again.");

                new Thread(() -> {
                    try {
                        Thread.sleep(3000);
                        if (isRunning.get()) {
                            Log.d(TAG, "Retrying to start receiver...");
                            startFileReceiver();
                        }
                    } catch (Exception ex) {
                        Log.e(TAG, "Error retrying receiver", ex);
                    }
                }).start();

            } catch (Exception e) {
                Log.e(TAG, "File receiver error", e);
                if (isRunning.get()) {
                    broadcastStatusMessage("Receive error: " + e.getMessage());
                }
            } finally {
                Log.d(TAG, "File receiver thread ending");
            }
        }).start();
    }

    private class FileReceiverTask extends AsyncTask<Void, Integer, Boolean> {
        private Socket clientSocket;
        private String currentFileName;
        private long currentFileSize;
        private int totalFiles;
        private boolean allFilesReceived = true;
        private String currentFilePath;

        public FileReceiverTask(Socket socket) {
            this.clientSocket = socket;
        }

        @Override
        protected Boolean doInBackground(Void... voids) {
            DataInputStream dataInputStream = null;
            DataOutputStream dataOutputStream = null;

            try {
                dataInputStream = new DataInputStream(clientSocket.getInputStream());
                dataOutputStream = new DataOutputStream(clientSocket.getOutputStream());

                clientSocket.setSoTimeout(10000);
                String handshake = dataInputStream.readUTF();
                if (!"HANDSHAKE".equals(handshake)) {
                    throw new Exception("Invalid handshake from sender");
                }

                dataOutputStream.writeUTF("READY");
                dataOutputStream.flush();

                clientSocket.setSoTimeout(60000);

                totalFiles = dataInputStream.readInt();
                Log.d(TAG, "Receiving " + totalFiles + " files");
                broadcastStatusMessage("Receiving " + totalFiles + " files...");

                for (int i = 0; i < totalFiles && isRunning.get(); i++) {
                    currentFileName = dataInputStream.readUTF();
                    currentFileSize = dataInputStream.readLong();

                    Log.d(TAG, "Receiving file: " + currentFileName + " (Size: " + currentFileSize + " bytes)");
                    broadcastReceiveStarted(currentFileName);

                    File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                    if (!downloadsDir.exists()) {
                        downloadsDir.mkdirs();
                    }

                    File outputFile = new File(downloadsDir, currentFileName);
                    int counter = 1;
                    String baseName = currentFileName;
                    String extension = "";
                    int dotIndex = currentFileName.lastIndexOf('.');
                    if (dotIndex > 0) {
                        baseName = currentFileName.substring(0, dotIndex);
                        extension = currentFileName.substring(dotIndex);
                    }

                    while (outputFile.exists()) {
                        outputFile = new File(downloadsDir, baseName + " (" + counter + ")" + extension);
                        counter++;
                    }

                    currentFilePath = outputFile.getAbsolutePath();
                    Log.d(TAG, "Saving file to: " + currentFilePath);


                    dataOutputStream.writeUTF("READY");
                    dataOutputStream.flush();

                    String signal = dataInputStream.readUTF();
                    if (!"START_DATA".equals(signal)) {
                        Log.e(TAG, "Unexpected signal: " + signal);
                        allFilesReceived = false;
                        continue;
                    }

                    try (FileOutputStream fileOutputStream = new FileOutputStream(outputFile)) {
                        byte[] buffer = new byte[BUFFER_SIZE];
                        long totalBytesRead = 0;
                        int progress = 0;
                        long startTime = System.currentTimeMillis();
                        boolean fileReceivedSuccessfully = true;

                        while (totalBytesRead < currentFileSize && isRunning.get()) {
                            if (isPaused.get()) {
                                Log.d(TAG, "Receive paused for: " + currentFileName);
                                while (isPaused.get() && isRunning.get()) {
                                    Thread.sleep(100);
                                }
                                if (!isRunning.get()) break;
                                Log.d(TAG, "Receive resumed for: " + currentFileName);
                            }

                            if (clientSocket.isClosed() || !clientSocket.isConnected()) {
                                throw new Exception("Connection lost");
                            }

                            int bytesToRead = (int) Math.min(buffer.length, currentFileSize - totalBytesRead);
                            int bytesRead = dataInputStream.read(buffer, 0, bytesToRead);
                            if (bytesRead == -1) {
                                Log.d(TAG, "End of stream reached");
                                break;
                            }

                            fileOutputStream.write(buffer, 0, bytesRead);
                            totalBytesRead += bytesRead;

                            int newProgress = (int) ((totalBytesRead * 100) / currentFileSize);
                            if (newProgress != progress) {
                                progress = newProgress;

                                long currentTime = System.currentTimeMillis();
                                long elapsedTime = currentTime - startTime;
                                long speed = (elapsedTime > 0) ? (totalBytesRead * 1000) / elapsedTime : 0;

                                publishProgress(progress, (int) speed);
                                Log.d(TAG, "Receive progress for " + currentFileName + ": " + progress + "%");
                            }
                        }

                        fileOutputStream.flush();

                        if (isRunning.get() && totalBytesRead == currentFileSize) {
                            // Send success confirmation to sender
                            dataOutputStream.writeUTF("SUCCESS");
                            dataOutputStream.flush();

                            scanFileToGallery(outputFile);

                            broadcastReceiveComplete(currentFileName);
                            // Store file path for received files - FIXED
                            dbHelper.addTransferRecord(currentFileName, "Peer Device", "RECEIVED", currentFileSize, currentFilePath);
                            Log.d(TAG, "File received successfully: " + currentFileName + " at: " + currentFilePath);
                        } else {
                            fileReceivedSuccessfully = false;
                            Log.e(TAG, "File receive incomplete. Expected: " + currentFileSize + ", Received: " + totalBytesRead);
                        }

                        if (!fileReceivedSuccessfully) {
                            allFilesReceived = false;
                        }

                    } catch (Exception e) {
                        Log.e(TAG, "Error receiving file: " + currentFileName, e);
                        allFilesReceived = false;
                    }
                }

                // Wait for final completion signal
                try {
                    String finalSignal = dataInputStream.readUTF();
                    if ("ALL_COMPLETE".equals(finalSignal)) {
                        Log.d(TAG, "All files received successfully");
                        broadcastStatusMessage("Transfer completed successfully!");
                    }
                } catch (Exception e) {
                    Log.d(TAG, "No final completion signal received, but files may be complete");
                }

                return allFilesReceived;

            } catch (Exception e) {
                Log.e(TAG, "File receive error", e);
                broadcastStatusMessage("Receive failed: " + e.getMessage());
                return false;
            } finally {
                try {
                    if (dataInputStream != null) dataInputStream.close();
                    if (dataOutputStream != null) dataOutputStream.close();
                    if (clientSocket != null) clientSocket.close();
                } catch (Exception e) {
                    Log.e(TAG, "Error closing resources", e);
                }
            }
        }


        private void scanFileToGallery(File file) {
            try {
                MediaScannerConnection.scanFile(FileTransferService.this,
                        new String[]{file.getAbsolutePath()}, null,
                        new MediaScannerConnection.OnScanCompletedListener() {
                            public void onScanCompleted(String path, Uri uri) {
                                Log.d(TAG, "Scanned " + path + " to gallery with URI: " + uri);
                            }
                        });
            } catch (Exception e) {
                Log.e(TAG, "Error scanning file to gallery", e);
            }
        }

        @Override
        protected void onProgressUpdate(Integer... values) {
            broadcastReceiveProgress(currentFileName, values[0], values[1]);
        }

        @Override
        protected void onPostExecute(Boolean success) {
            if (success && allFilesReceived) {
                Log.d(TAG, "File receive task completed successfully");
            } else {
                broadcastTransferError("Some files failed to receive");
            }
        }
    }

    private void stopTransfer() {
        Log.d(TAG, "Stopping transfer service");
        isRunning.set(false);
        isPaused.set(false);

        try {
            if (serverSocket != null) {
                serverSocket.close();
                Log.d(TAG, "Server socket closed");
            }
        } catch (Exception e) {
            Log.e(TAG, "Error stopping server socket", e);
        }

        stopSelf();
    }

    private void broadcastStatusMessage(String message) {
        Log.d(TAG, "Broadcasting STATUS_MESSAGE: " + message);
        Intent intent = new Intent("STATUS_MESSAGE");
        intent.putExtra("message", message);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
    }

    private void broadcastTransferStarted(String fileName, String deviceName) {
        Log.d(TAG, "Broadcasting TRANSFER_STARTED: " + fileName);
        Intent intent = new Intent("TRANSFER_STARTED");
        intent.putExtra("fileName", fileName);
        intent.putExtra("deviceName", deviceName);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
    }

    private void broadcastTransferProgress(String fileName, int progress, long speed, long timeRemaining) {
        Intent intent = new Intent("TRANSFER_PROGRESS");
        intent.putExtra("fileName", fileName);
        intent.putExtra("progress", progress);
        intent.putExtra("speed", speed);
        intent.putExtra("timeRemaining", timeRemaining);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
    }

    private void broadcastTransferComplete(String fileName) {
        Log.d(TAG, "Broadcasting TRANSFER_COMPLETE: " + fileName);
        Intent intent = new Intent("TRANSFER_COMPLETE");
        intent.putExtra("fileName", fileName);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
    }

    private void broadcastTransferError(String error) {
        Log.e(TAG, "Broadcasting TRANSFER_ERROR: " + error);
        Intent intent = new Intent("TRANSFER_ERROR");
        intent.putExtra("error", error);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
    }

    private void broadcastReceiveStarted(String fileName) {
        Log.d(TAG, "Broadcasting RECEIVE_STARTED: " + fileName);
        Intent intent = new Intent("RECEIVE_STARTED");
        intent.putExtra("fileName", fileName);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
    }

    private void broadcastReceiveProgress(String fileName, int progress, long speed) {
        Intent intent = new Intent("RECEIVE_PROGRESS");
        intent.putExtra("fileName", fileName);
        intent.putExtra("progress", progress);
        intent.putExtra("speed", speed);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
    }

    private void broadcastReceiveComplete(String fileName) {
        Log.d(TAG, "Broadcasting RECEIVE_COMPLETE: " + fileName);
        Intent intent = new Intent("RECEIVE_COMPLETE");
        intent.putExtra("fileName", fileName);
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
    }

    // Utility methods
    private String getFileName(Uri uri) {
        String result = null;
        if (uri.getScheme().equals("content")) {
            try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                    if (nameIndex != -1) {
                        result = cursor.getString(nameIndex);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error getting file name for URI: " + uri, e);
            }
        }
        if (result == null) {
            result = uri.getPath();
            int cut = result.lastIndexOf('/');
            if (cut != -1) {
                result = result.substring(cut + 1);
            }
        }
        return result;
    }

    private long getFileSize(Uri uri) {
        try {
            android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int sizeIndex = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE);
                if (sizeIndex != -1) {
                    long size = cursor.getLong(sizeIndex);
                    cursor.close();
                    return size;
                }
                cursor.close();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error getting file size for URI: " + uri, e);
        }
        return 0;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        stopTransfer();
        if (dbHelper != null) {
            dbHelper.close();
        }
        Log.d(TAG, "FileTransferService destroyed");
    }
}