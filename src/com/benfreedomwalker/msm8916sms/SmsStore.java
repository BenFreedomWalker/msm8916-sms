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
        super(context, "messages.db", null, 2);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE messages (_id INTEGER PRIMARY KEY AUTOINCREMENT, sender TEXT, received INTEGER, body TEXT, provider_id INTEGER UNIQUE)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE messages ADD COLUMN provider_id INTEGER");
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS messages_provider_id ON messages(provider_id)");
        }
    }

    public long insert(String sender, long received, String body) {
        ContentValues values = new ContentValues();
        values.put("sender", sender);
        values.put("received", received);
        values.put("body", body);
        return getWritableDatabase().insert("messages", null, values);
    }

    public long insertProviderMessage(long providerId, String sender, long received, String body) {
        ContentValues values = new ContentValues();
        values.put("provider_id", providerId);
        values.put("sender", sender);
        values.put("received", received);
        values.put("body", body);
        return getWritableDatabase().insertWithOnConflict(
            "messages", null, values, SQLiteDatabase.CONFLICT_IGNORE);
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