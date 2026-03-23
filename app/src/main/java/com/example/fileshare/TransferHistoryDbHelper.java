package com.example.fileshare;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

public class TransferHistoryDbHelper extends SQLiteOpenHelper {

    public static final String DATABASE_NAME = "transfer_history.db";
    public static final int DATABASE_VERSION = 2;

    public static final String TABLE_NAME = "transfer_history";
    public static final String COLUMN_ID = "_id";
    public static final String COLUMN_FILE_NAME = "file_name";
    public static final String COLUMN_DEVICE_NAME = "device_name";
    public static final String COLUMN_TYPE = "type"; // "SENT" or "RECEIVED"
    public static final String COLUMN_FILE_SIZE = "file_size";
    public static final String COLUMN_TIMESTAMP = "timestamp";
    public static final String COLUMN_FILE_PATH = "file_path";

    private static final String SQL_CREATE_ENTRIES =
            "CREATE TABLE " + TABLE_NAME + " (" +
                    COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT," +
                    COLUMN_FILE_NAME + " TEXT," +
                    COLUMN_DEVICE_NAME + " TEXT," +
                    COLUMN_TYPE + " TEXT," +
                    COLUMN_FILE_SIZE + " INTEGER," +
                    COLUMN_TIMESTAMP + " INTEGER," +
                    COLUMN_FILE_PATH + " TEXT)";

    public TransferHistoryDbHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(SQL_CREATE_ENTRIES);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            // Add file_path column for storing received file locations
            db.execSQL("ALTER TABLE " + TABLE_NAME + " ADD COLUMN " + COLUMN_FILE_PATH + " TEXT");
        }
    }

    public void addTransferRecord(String fileName, String deviceName, String type, long fileSize) {
        addTransferRecord(fileName, deviceName, type, fileSize, null);
    }

    public void addTransferRecord(String fileName, String deviceName, String type, long fileSize, String filePath) {
        SQLiteDatabase db = getWritableDatabase();

        ContentValues values = new ContentValues();
        values.put(COLUMN_FILE_NAME, fileName);
        values.put(COLUMN_DEVICE_NAME, deviceName);
        values.put(COLUMN_TYPE, type);
        values.put(COLUMN_FILE_SIZE, fileSize);
        values.put(COLUMN_TIMESTAMP, System.currentTimeMillis());
        values.put(COLUMN_FILE_PATH, filePath);

        db.insert(TABLE_NAME, null, values);
        db.close();
    }
}