package com.benfreedomwalker.msm8916sms;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import org.json.JSONArray;
import org.json.JSONObject;

public final class SmsStore extends SQLiteOpenHelper {
    private static final Object DATABASE_LOCK = new Object();

    public SmsStore(Context context) {
        super(context, "messages.db", null, 4);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE messages (_id INTEGER PRIMARY KEY AUTOINCREMENT, sender TEXT, received INTEGER, body TEXT, provider_id INTEGER UNIQUE, type INTEGER NOT NULL DEFAULT 1, status TEXT NOT NULL DEFAULT 'received', part_count INTEGER NOT NULL DEFAULT 1, delivered_parts INTEGER NOT NULL DEFAULT 0)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE messages ADD COLUMN provider_id INTEGER");
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS messages_provider_id ON messages(provider_id)");
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE messages ADD COLUMN type INTEGER NOT NULL DEFAULT 1");
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE messages ADD COLUMN status TEXT NOT NULL DEFAULT 'received'");
            db.execSQL("ALTER TABLE messages ADD COLUMN part_count INTEGER NOT NULL DEFAULT 1");
            db.execSQL("ALTER TABLE messages ADD COLUMN delivered_parts INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE messages SET status='sent' WHERE type=2");
        }
    }

    public long insert(String sender, long received, String body) {
        synchronized (DATABASE_LOCK) {
        ContentValues values = new ContentValues();
        values.put("sender", sender);
        values.put("received", received);
        values.put("body", body);
        values.put("type", 1);
        return getWritableDatabase().insert("messages", null, values);
        }
    }

    public long insertProviderMessage(long providerId, String sender, long received, String body) {
        synchronized (DATABASE_LOCK) {
        ContentValues values = new ContentValues();
        values.put("provider_id", providerId);
        values.put("sender", sender);
        values.put("received", received);
        values.put("body", body);
        values.put("type", 1);
        return getWritableDatabase().insertWithOnConflict(
            "messages", null, values, SQLiteDatabase.CONFLICT_IGNORE);
        }
    }

    public long insertOutgoing(String recipient, long sent, String body, int partCount) {
        synchronized (DATABASE_LOCK) {
        ContentValues values = new ContentValues();
        values.put("sender", recipient);
        values.put("received", sent);
        values.put("body", body);
        values.put("type", 2);
        values.put("status", "sending");
        values.put("part_count", partCount);
        return getWritableDatabase().insert("messages", null, values);
        }
    }

    public void updateStatus(long id, String status) {
        synchronized (DATABASE_LOCK) {
        ContentValues values = new ContentValues();
        values.put("status", status);
        getWritableDatabase().update("messages", values, "_id=?", new String[] { String.valueOf(id) });
        }
    }

    public void recordDelivery(long id) {
        synchronized (DATABASE_LOCK) {
        getWritableDatabase().execSQL("UPDATE messages SET delivered_parts=delivered_parts+1, status=CASE WHEN delivered_parts+1>=part_count THEN 'delivered' ELSE 'sent' END WHERE _id=?", new Object[] { id });
        }
    }

    public JSONArray list() throws Exception {
        synchronized (DATABASE_LOCK) {
        JSONArray result = new JSONArray();
        Cursor c = getReadableDatabase().rawQuery(
            "SELECT _id,sender,received,body,type,status,provider_id FROM messages ORDER BY received DESC LIMIT 1000", null);
        try {
            while (c.moveToNext()) {
                JSONObject item = new JSONObject();
                item.put("id", c.getLong(0));
                item.put("sender", c.getString(1));
                item.put("received", c.getLong(2));
                item.put("body", c.getString(3));
                item.put("type", c.getInt(4));
                item.put("status", c.getString(5));
                item.put("provider_id", c.isNull(6) ? JSONObject.NULL : c.getLong(6));
                result.put(item);
            }
        } finally {
            c.close();
        }
        return result;
        }
    }

    public long getProviderId(long id) {
        synchronized (DATABASE_LOCK) {
            Cursor c = getReadableDatabase().rawQuery("SELECT provider_id FROM messages WHERE _id=?", new String[] { String.valueOf(id) });
            try { return c.moveToFirst() && !c.isNull(0) ? c.getLong(0) : -1; }
            finally { c.close(); }
        }
    }

    public void deleteLocal(long[] ids) {
        synchronized (DATABASE_LOCK) {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                for (long id : ids) db.delete("messages", "_id=?", new String[] { String.valueOf(id) });
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
        }
    }

    @Override public void close() {
        synchronized (DATABASE_LOCK) {
            super.close();
        }
    }
}
