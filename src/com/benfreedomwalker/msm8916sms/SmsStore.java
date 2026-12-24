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
        super(context, "messages.db", null, 3);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE messages (_id INTEGER PRIMARY KEY AUTOINCREMENT, sender TEXT, received INTEGER, body TEXT, provider_id INTEGER UNIQUE, type INTEGER NOT NULL DEFAULT 1)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE messages ADD COLUMN provider_id INTEGER");
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS messages_provider_id ON messages(provider_id)");
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE messages ADD COLUMN type INTEGER NOT NULL DEFAULT 1");
        }
    }

    public long insert(String sender, long received, String body) {
        ContentValues values = new ContentValues();
        values.put("sender", sender);
        values.put("received", received);
        values.put("body", body);
        values.put("type", 1);
        return getWritableDatabase().insert("messages", null, values);
    }

    public long insertProviderMessage(long providerId, String sender, long received, String body) {
        ContentValues values = new ContentValues();
        values.put("provider_id", providerId);
        values.put("sender", sender);
        values.put("received", received);
        values.put("body", body);
        values.put("type", 1);
        return getWritableDatabase().insertWithOnConflict(
            "messages", null, values, SQLiteDatabase.CONFLICT_IGNORE);
    }

    public long insertOutgoing(String recipient, long sent, String body) {
        ContentValues values = new ContentValues();
        values.put("sender", recipient);
        values.put("received", sent);
        values.put("body", body);
        values.put("type", 2);
        return getWritableDatabase().insert("messages", null, values);
    }

    public JSONArray list() throws Exception {
        JSONArray result = new JSONArray();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT _id,sender,received,body,type FROM messages ORDER BY received DESC LIMIT 1000", null);
        try {
            while (c.moveToNext()) {
                JSONObject item = new JSONObject();
                item.put("id", c.getLong(0));
                item.put("sender", c.getString(1));
                item.put("received", c.getLong(2));
                item.put("body", c.getString(3));
                item.put("type", c.getInt(4));
                result.put(item);
            }
        } finally {
            c.close();
        }
        return result;
    }
}
