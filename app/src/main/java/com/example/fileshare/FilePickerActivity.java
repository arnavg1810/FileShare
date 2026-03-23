package com.example.fileshare;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

public class FilePickerActivity extends AppCompatActivity {

    private static final int FILE_PICKER_REQUEST_CODE = 1001;

    private ListView filesListView;
    private Button pickFilesBtn, startTransferBtn;
    private TextView selectedFilesText;

    private ArrayAdapter<String> filesAdapter;
    private List<Uri> selectedFiles = new ArrayList<>();
    private List<String> fileNames = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_file_picker);

        filesListView = findViewById(R.id.files_list);
        pickFilesBtn = findViewById(R.id.pick_files_btn);
        startTransferBtn = findViewById(R.id.start_transfer_btn);
        selectedFilesText = findViewById(R.id.selected_files_text);

        filesAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, fileNames);
        filesListView.setAdapter(filesAdapter);

        pickFilesBtn.setOnClickListener(v -> pickFiles());
        startTransferBtn.setOnClickListener(v -> startTransfer());

        updateUI();
    }

    private void pickFiles() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addCategory(Intent.CATEGORY_OPENABLE);

        try {
            startActivityForResult(Intent.createChooser(intent, "Select Files"), FILE_PICKER_REQUEST_CODE);
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(this, "No file picker app available", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == FILE_PICKER_REQUEST_CODE && resultCode == RESULT_OK) {
            if (data != null) {
                if (data.getClipData() != null) {
                    // Multiple files selected
                    int count = data.getClipData().getItemCount();
                    for (int i = 0; i < count; i++) {
                        Uri fileUri = data.getClipData().getItemAt(i).getUri();
                        addFile(fileUri);
                    }
                    Toast.makeText(this, "Selected " + count + " files", Toast.LENGTH_SHORT).show();
                } else if (data.getData() != null) {
                    // Single file selected
                    Uri fileUri = data.getData();
                    addFile(fileUri);
                    Toast.makeText(this, "File selected", Toast.LENGTH_SHORT).show();
                }
                updateUI();
            }
        } else if (requestCode == FILE_PICKER_REQUEST_CODE && resultCode == RESULT_CANCELED) {
            Toast.makeText(this, "File selection cancelled", Toast.LENGTH_SHORT).show();
        }
    }

    private void addFile(Uri fileUri) {
        selectedFiles.add(fileUri);
        String fileName = getFileName(fileUri);
        fileNames.add(fileName);
        filesAdapter.notifyDataSetChanged();
    }

    private String getFileName(Uri uri) {
        String result = null;
        if (uri.getScheme().equals("content")) {
            try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (nameIndex != -1) {
                        result = cursor.getString(nameIndex);
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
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

    private void updateUI() {
        if (selectedFiles.isEmpty()) {
            selectedFilesText.setText("No files selected");
            startTransferBtn.setEnabled(false);
        } else {
            selectedFilesText.setText("Selected " + selectedFiles.size() + " file(s)");
            startTransferBtn.setEnabled(true);
        }
    }

    private void startTransfer() {
        if (!selectedFiles.isEmpty()) {
            // Start file transfer service with selected files
            Intent serviceIntent = new Intent(this, FileTransferService.class);
            serviceIntent.setAction("START_SEND");
            serviceIntent.putParcelableArrayListExtra("fileUris", new ArrayList<>(selectedFiles));
            startService(serviceIntent);

            // Go to transfer activity
            Intent intent = new Intent(this, TransferActivity.class);
            intent.putParcelableArrayListExtra("selectedFiles", new ArrayList<>(selectedFiles));
            startActivity(intent);
            finish();
        } else {
            Toast.makeText(this, "Please select files first", Toast.LENGTH_SHORT).show();
        }
    }
}