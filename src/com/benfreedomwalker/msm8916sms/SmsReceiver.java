package com.benfreedomwalker.msm8916sms;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.telephony.SmsMessage;
import android.util.Log;

public final class SmsReceiver extends BroadcastReceiver {
    private static final String TAG = "MSM8916SMS";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!"android.provider.Telephony.SMS_RECEIVED".equals(intent.getAction())) return;
        Bundle extras = intent.getExtras();
        Object[] pdus = extras == null ? null : (Object[]) extras.get("pdus");
        if (pdus == null || pdus.length == 0) {
            Log.e(TAG, "SMS broadcast had no PDUs");
            return;
        }

        StringBuilder body = new StringBuilder();
        String sender = "";
        long timestamp = System.currentTimeMillis();
        for (Object pdu : pdus) {
            SmsMessage message = SmsMessage.createFromPdu((byte[]) pdu);
            if (message == null) continue;
            if (sender.length() == 0) {
                String address = message.getOriginatingAddress();
                sender = address == null ? "" : address;
                timestamp = message.getTimestampMillis();
            }
            String part = message.getMessageBody();
            if (part != null) body.append(part);
        }

        String text = body.toString();
        SmsStore store = new SmsStore(context);
        long id = store.insert(sender, timestamp, text);
        Log.i(TAG, "SAVED id=" + id + " sender=" + sender + " chars=" + text.length());
    }
}