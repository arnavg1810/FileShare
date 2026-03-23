package com.example.fileshare;

import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TransferHistoryActivity extends AppCompatActivity {

    private static final String TAG = "TransferHistoryActivity";

    private ListView historyListView;
    private TextView emptyText, sentTab, receivedTab;
    private TransferHistoryAdapter historyAdapter;
    private List<TransferRecord> historyItems = new ArrayList<>();
    private List<TransferRecord> allHistoryItems = new ArrayList<>();
    private TransferHistoryDbHelper dbHelper;
    private boolean showSentHistory = true;
    private ExecutorService executorService;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_transfer_history);

        // Initialize thread pool for thumbnail loading
        executorService = Executors.newFixedThreadPool(4);

        // Initialize views with correct IDs
        historyListView = findViewById(R.id.history_list);
        emptyText = findViewById(R.id.empty_text);
        sentTab = findViewById(R.id.sent_tab);
        receivedTab = findViewById(R.id.received_tab);

        dbHelper = new TransferHistoryDbHelper(this);
        historyAdapter = new TransferHistoryAdapter();
        historyListView.setAdapter(historyAdapter);

        setupTabListeners();
        loadTransferHistory();

        // Set item click listener for the list view
        historyListView.setOnItemClickListener((parent, view, position, id) -> {
            TransferRecord record = historyAdapter.getItem(position);
            Log.d(TAG, "=== LIST ITEM CLICKED ===");
            Log.d(TAG, "File: " + record.fileName);
            Log.d(TAG, "Type: " + record.type);
            Log.d(TAG, "Path: " + record.filePath);

            if ("RECEIVED".equals(record.type)) {
                openReceivedFileSimple(record);
            } else {
                Toast.makeText(this, "Sent files cannot be opened from history", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (executorService != null) {
            executorService.shutdown();
        }
        if (dbHelper != null) {
            dbHelper.close();
        }
    }

    // ... (keep all the existing methods: openReceivedFileSimple, openFileWithFileProvider,
    // getMimeTypeFromFile, setupTabListeners, switchToSentHistory, switchToReceivedHistory,
    // updateTabAppearance, loadTransferHistory, filterHistory, formatTimestamp, formatFileSize, TransferRecord)

    private void openReceivedFileSimple(TransferRecord record) {
        Log.d(TAG, "=== OPENING FILE ===");
        Log.d(TAG, "FileName: " + record.fileName);
        Log.d(TAG, "FilePath: " + record.filePath);

        // Method 1: Try stored path first
        if (record.filePath != null && !record.filePath.isEmpty()) {
            File file = new File(record.filePath);
            if (file.exists()) {
                Log.d(TAG, "Opening from stored path: " + record.filePath);
                openFileWithFileProvider(file);
                return;
            }
        }

        // Method 2: Try Downloads directory
        File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File file = new File(downloadsDir, record.fileName);
        if (file.exists()) {
            Log.d(TAG, "Opening from Downloads: " + file.getAbsolutePath());
            openFileWithFileProvider(file);
            return;
        }

        // Method 3: Try numbered files
        String baseName = record.fileName;
        String extension = "";
        int dotIndex = record.fileName.lastIndexOf('.');
        if (dotIndex > 0) {
            baseName = record.fileName.substring(0, dotIndex);
            extension = record.fileName.substring(dotIndex);
        }

        for (int i = 1; i <= 5; i++) {
            File numberedFile = new File(downloadsDir, baseName + " (" + i + ")" + extension);
            if (numberedFile.exists()) {
                Log.d(TAG, "Opening numbered file: " + numberedFile.getAbsolutePath());
                openFileWithFileProvider(numberedFile);
                return;
            }
        }

        Toast.makeText(this, "File not found: " + record.fileName, Toast.LENGTH_LONG).show();
        Log.e(TAG, "File not found anywhere: " + record.fileName);
    }

    private void openFileWithFileProvider(File file) {
        try {
            Log.d(TAG, "Opening file with FileProvider: " + file.getAbsolutePath());
            Log.d(TAG, "File exists: " + file.exists());
            Log.d(TAG, "File size: " + file.length());

            if (!file.exists()) {
                Toast.makeText(this, "File does not exist", Toast.LENGTH_LONG).show();
                return;
            }

            // Get MIME type
            String mimeType = getMimeTypeFromFile(file);
            Log.d(TAG, "MIME type: " + mimeType);

            // Create URI using FileProvider
            Uri fileUri = FileProvider.getUriForFile(
                    this,
                    "com.example.fileshare.fileprovider",
                    file
            );

            Log.d(TAG, "FileProvider URI: " + fileUri.toString());

            // Create intent
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(fileUri, mimeType);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            // Grant permission to all apps that can handle this intent
            List<android.content.pm.ResolveInfo> resolvedIntentActivities = getPackageManager()
                    .queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);

            for (android.content.pm.ResolveInfo resolvedIntentInfo : resolvedIntentActivities) {
                String packageName = resolvedIntentInfo.activityInfo.packageName;
                grantUriPermission(packageName, fileUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }

            // ALWAYS show chooser
            Intent chooser = Intent.createChooser(intent, "Open " + file.getName() + " with:");

            Log.d(TAG, "Starting activity with chooser...");
            startActivity(chooser);
            Log.d(TAG, "Activity started successfully!");

        } catch (Exception e) {
            Log.e(TAG, "Error opening file with FileProvider: " + file.getName(), e);
            Toast.makeText(this, "Error opening file: " + e.getMessage(), Toast.LENGTH_LONG).show();

            // Fallback: Try with legacy file URI (for older Android versions)
            try {
                if (Build.VERSION.SDK_INT < 24) {
                    Intent fallbackIntent = new Intent(Intent.ACTION_VIEW);
                    fallbackIntent.setDataAndType(Uri.fromFile(file), getMimeTypeFromFile(file));
                    fallbackIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    Intent fallbackChooser = Intent.createChooser(fallbackIntent, "Open " + file.getName() + " with:");
                    startActivity(fallbackChooser);
                }
            } catch (Exception ex) {
                Log.e(TAG, "Fallback also failed: " + ex.getMessage(), ex);
            }
        }
    }

    private String getMimeTypeFromFile(File file) {
        String fileName = file.getName().toLowerCase();

        if (fileName.endsWith(".jpg") || fileName.endsWith(".jpeg")) return "image/jpeg";
        if (fileName.endsWith(".png")) return "image/png";
        if (fileName.endsWith(".gif")) return "image/gif";
        if (fileName.endsWith(".bmp")) return "image/bmp";
        if (fileName.endsWith(".webp")) return "image/webp";
        if (fileName.endsWith(".pdf")) return "application/pdf";
        if (fileName.endsWith(".txt")) return "text/plain";
        if (fileName.endsWith(".mp4")) return "video/mp4";
        if (fileName.endsWith(".avi")) return "video/x-msvideo";
        if (fileName.endsWith(".mkv")) return "video/x-matroska";
        if (fileName.endsWith(".mp3")) return "audio/mpeg";
        if (fileName.endsWith(".wav")) return "audio/wav";
        if (fileName.endsWith(".doc")) return "application/msword";
        if (fileName.endsWith(".docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (fileName.endsWith(".xls")) return "application/vnd.ms-excel";
        if (fileName.endsWith(".xlsx")) return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        if (fileName.endsWith(".zip")) return "application/zip";
        if (fileName.endsWith(".apk")) return "application/vnd.android.package-archive";

        return "*/*";
    }

    private void setupTabListeners() {
        sentTab.setOnClickListener(v -> switchToSentHistory());
        receivedTab.setOnClickListener(v -> switchToReceivedHistory());
    }

    private void switchToSentHistory() {
        showSentHistory = true;
        updateTabAppearance();
        filterHistory();
    }

    private void switchToReceivedHistory() {
        showSentHistory = false;
        updateTabAppearance();
        filterHistory();
    }

    private void updateTabAppearance() {
        if (showSentHistory) {
            sentTab.setBackgroundResource(R.drawable.badge_sent);
            sentTab.setTextColor(getResources().getColor(android.R.color.white));
            receivedTab.setBackgroundResource(R.drawable.button_secondary);
            receivedTab.setTextColor(getResources().getColor(R.color.primary_blue));
        } else {
            sentTab.setBackgroundResource(R.drawable.button_secondary);
            sentTab.setTextColor(getResources().getColor(R.color.primary_blue));
            receivedTab.setBackgroundResource(R.drawable.badge_received);
            receivedTab.setTextColor(getResources().getColor(android.R.color.white));
        }
    }

    private void loadTransferHistory() {
        allHistoryItems.clear();

        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String[] projection = {
                TransferHistoryDbHelper.COLUMN_ID,
                TransferHistoryDbHelper.COLUMN_FILE_NAME,
                TransferHistoryDbHelper.COLUMN_DEVICE_NAME,
                TransferHistoryDbHelper.COLUMN_TYPE,
                TransferHistoryDbHelper.COLUMN_FILE_SIZE,
                TransferHistoryDbHelper.COLUMN_TIMESTAMP,
                TransferHistoryDbHelper.COLUMN_FILE_PATH
        };

        Cursor cursor = db.query(
                TransferHistoryDbHelper.TABLE_NAME,
                projection,
                null,
                null,
                null,
                null,
                TransferHistoryDbHelper.COLUMN_TIMESTAMP + " DESC"
        );

        if (cursor != null && cursor.moveToFirst()) {
            do {
                String fileName = cursor.getString(cursor.getColumnIndexOrThrow(TransferHistoryDbHelper.COLUMN_FILE_NAME));
                String deviceName = cursor.getString(cursor.getColumnIndexOrThrow(TransferHistoryDbHelper.COLUMN_DEVICE_NAME));
                String type = cursor.getString(cursor.getColumnIndexOrThrow(TransferHistoryDbHelper.COLUMN_TYPE));
                long fileSize = cursor.getLong(cursor.getColumnIndexOrThrow(TransferHistoryDbHelper.COLUMN_FILE_SIZE));
                long timestamp = cursor.getLong(cursor.getColumnIndexOrThrow(TransferHistoryDbHelper.COLUMN_TIMESTAMP));
                String filePath = cursor.getString(cursor.getColumnIndexOrThrow(TransferHistoryDbHelper.COLUMN_FILE_PATH));

                allHistoryItems.add(new TransferRecord(fileName, deviceName, type, fileSize, timestamp, filePath));

            } while (cursor.moveToNext());

            cursor.close();
        }

        filterHistory();
        updateTabAppearance();
    }

    private void filterHistory() {
        historyItems.clear();

        for (TransferRecord record : allHistoryItems) {
            if (showSentHistory && "SENT".equals(record.type)) {
                historyItems.add(record);
            } else if (!showSentHistory && "RECEIVED".equals(record.type)) {
                historyItems.add(record);
            }
        }

        if (historyItems.isEmpty()) {
            emptyText.setVisibility(View.VISIBLE);
            historyListView.setVisibility(View.GONE);
            emptyText.setText(showSentHistory ? "No sent files history" : "No received files history");
        } else {
            emptyText.setVisibility(View.GONE);
            historyListView.setVisibility(View.VISIBLE);
        }

        historyAdapter.notifyDataSetChanged();
    }

    private class TransferHistoryAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return historyItems.size();
        }

        @Override
        public TransferRecord getItem(int position) {
            return historyItems.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ViewHolder holder;

            if (convertView == null) {
                convertView = LayoutInflater.from(TransferHistoryActivity.this)
                        .inflate(R.layout.item_transfer_history, parent, false);
                holder = new ViewHolder();
                holder.fileIcon = convertView.findViewById(R.id.file_icon);
                holder.fileNameText = convertView.findViewById(R.id.file_name_text);
                holder.detailsText = convertView.findViewById(R.id.details_text);
                holder.typeBadge = convertView.findViewById(R.id.type_badge);
                convertView.setTag(holder);
            } else {
                holder = (ViewHolder) convertView.getTag();
            }

            TransferRecord record = getItem(position);

            holder.fileNameText.setText(record.fileName);

            String formattedDate = formatTimestamp(record.timestamp);
            String formattedSize = formatFileSize(record.fileSize);
            String details = String.format("%s • %s • %s",
                    record.deviceName, formattedSize, formattedDate);
            holder.detailsText.setText(details);

            if ("SENT".equals(record.type)) {
                holder.typeBadge.setText("Sent");
                holder.typeBadge.setBackgroundResource(R.drawable.badge_sent);
                holder.fileNameText.setTextColor(getResources().getColor(R.color.text_primary));
            } else {
                holder.typeBadge.setText("Received");
                holder.typeBadge.setBackgroundResource(R.drawable.badge_received);
                holder.fileNameText.setTextColor(getResources().getColor(R.color.primary_blue));
                holder.fileNameText.setPaintFlags(holder.fileNameText.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
            }

            // Load thumbnail asynchronously
            loadThumbnail(record, holder.fileIcon);

            return convertView;
        }

        private class ViewHolder {
            ImageView fileIcon;
            TextView fileNameText;
            TextView detailsText;
            TextView typeBadge;
        }
    }

    private void loadThumbnail(TransferRecord record, ImageView imageView) {
        // Set default icon first
        setDefaultIcon(record.fileName, imageView);

        // If it's an image file, try to load actual thumbnail
        if (isImageFile(record.fileName)) {
            executorService.execute(() -> {
                File file = findFileForRecord(record);
                if (file != null && file.exists()) {
                    Bitmap thumbnail = createThumbnail(file);
                    new Handler(Looper.getMainLooper()).post(() -> {
                        if (thumbnail != null) {
                            imageView.setImageBitmap(thumbnail);
                        } else {
                            setDefaultIcon(record.fileName, imageView);
                        }
                    });
                }
            });
        }
    }

    private File findFileForRecord(TransferRecord record) {
        // Try stored path first
        if (record.filePath != null && !record.filePath.isEmpty()) {
            File file = new File(record.filePath);
            if (file.exists()) return file;
        }

        // Try Downloads directory
        File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File file = new File(downloadsDir, record.fileName);
        if (file.exists()) return file;

        // Try numbered files
        String baseName = record.fileName;
        String extension = "";
        int dotIndex = record.fileName.lastIndexOf('.');
        if (dotIndex > 0) {
            baseName = record.fileName.substring(0, dotIndex);
            extension = record.fileName.substring(dotIndex);
        }

        for (int i = 1; i <= 5; i++) {
            File numberedFile = new File(downloadsDir, baseName + " (" + i + ")" + extension);
            if (numberedFile.exists()) return numberedFile;
        }

        return null;
    }

    private Bitmap createThumbnail(File file) {
        try {
            // Decode with reduced size for thumbnail
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);

            // Calculate inSampleSize
            options.inSampleSize = calculateInSampleSize(options, 100, 100);

            // Decode bitmap with inSampleSize set
            options.inJustDecodeBounds = false;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        } catch (Exception e) {
            Log.e(TAG, "Error creating thumbnail for: " + file.getName(), e);
            return null;
        }
    }

    private int calculateInSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {
        final int height = options.outHeight;
        final int width = options.outWidth;
        int inSampleSize = 1;

        if (height > reqHeight || width > reqWidth) {
            final int halfHeight = height / 2;
            final int halfWidth = width / 2;

            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return inSampleSize;
    }

    private boolean isImageFile(String fileName) {
        if (fileName == null) return false;
        String lowerName = fileName.toLowerCase();
        return lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
                lowerName.endsWith(".png") || lowerName.endsWith(".gif") ||
                lowerName.endsWith(".bmp") || lowerName.endsWith(".webp");
    }

    private void setDefaultIcon(String fileName, ImageView imageView) {
        if (fileName == null) {
            imageView.setImageResource(R.drawable.ic_file);
            return;
        }

        String lowerName = fileName.toLowerCase();
        if (lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
                lowerName.endsWith(".png") || lowerName.endsWith(".gif") ||
                lowerName.endsWith(".bmp") || lowerName.endsWith(".webp")) {
            imageView.setImageResource(R.drawable.ic_image);
        } else if (lowerName.endsWith(".pdf")) {
            imageView.setImageResource(R.drawable.ic_pdf);
        } else if (lowerName.endsWith(".mp4") || lowerName.endsWith(".avi") ||
                lowerName.endsWith(".mkv") || lowerName.endsWith(".mov")) {
            imageView.setImageResource(R.drawable.videoicon);
        } else if (lowerName.endsWith(".mp3") || lowerName.endsWith(".wav") ||
                lowerName.endsWith(".ogg")) {
            imageView.setImageResource(R.drawable.ic_audio);
        } else if (lowerName.endsWith(".doc") || lowerName.endsWith(".docx")) {
            imageView.setImageResource(R.drawable.ic_document);
        } else if (lowerName.endsWith(".zip") || lowerName.endsWith(".rar")) {
            imageView.setImageResource(R.drawable.ic_archive);
        } else if (lowerName.endsWith(".apk")) {
            imageView.setImageResource(R.drawable.ic_apk);
        } else {
            imageView.setImageResource(R.drawable.ic_file);
        }
    }

    private String formatTimestamp(long timestamp) {
        SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault());
        return sdf.format(new Date(timestamp));
    }

    private String formatFileSize(long size) {
        if (size <= 0) return "0 B";
        final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
        return String.format(Locale.getDefault(), "%.1f %s", size / Math.pow(1024, digitGroups), units[digitGroups]);
    }

    private static class TransferRecord {
        String fileName;
        String deviceName;
        String type;
        long fileSize;
        long timestamp;
        String filePath;

        TransferRecord(String fileName, String deviceName, String type, long fileSize, long timestamp, String filePath) {
            this.fileName = fileName;
            this.deviceName = deviceName;
            this.type = type;
            this.fileSize = fileSize;
            this.timestamp = timestamp;
            this.filePath = filePath;
        }
    }
}