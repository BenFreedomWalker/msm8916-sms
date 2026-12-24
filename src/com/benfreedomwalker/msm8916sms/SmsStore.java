package com.benfreedomwalker.msm8916sms;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONArray;
import org.json.JSONObject;

public final class SmsStore extends SQLiteOpenHelper {
    public SmsStore(Context context) {
        super(context, "messages.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE messages (_id INTEGER PRIMARY KEY AUTOINCREMENT, sender TEXT, received INTEGER, body TEXT)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) { }

    public long insert(String sender, long received, String body) {
        ContentValues values = new ContentValues();
        values.put("sender", sender);
        values.put("received", received);
        values.put("body", body);
        return getWritableDatabase().insert("messages", null, values);
    }

    public JSONArray list() throws Exception {
        JSONArray result = new JSONArray();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT _id,sender,received,body FROM messages ORDER BY received DESC LIMIT 300", null);
        try {
            while (c.moveToNext()) {
                JSONObject item = new JSONObject();
                item.put("id", c.getLong(0));
                item.put("sender", c.getString(1));
                item.put("received", c.getLong(2));
                item.put("body", c.getString(3));
                result.put(item);
            }
        } finally {
            c.close();
        }
        return result;
    }
}