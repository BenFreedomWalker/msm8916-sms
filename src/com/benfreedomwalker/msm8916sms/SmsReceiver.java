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
        if (!"android.provider.Telephony.SMS_RECEIVED".equals(intent.getAction())) {
            return;
        }

        Bundle extras = intent.getExtras();
        if (extras == null) {
            Log.e(TAG, "SMS broadcast had no extras");
            return;
        }

        Object[] pdus = (Object[]) extras.get("pdus");
        if (pdus == null || pdus.length == 0) {
            Log.e(TAG, "SMS broadcast contained no PDUs");
            return;
        }

        StringBuilder body = new StringBuilder();
        String sender = "";
        long timestamp = System.currentTimeMillis();

        for (Object pdu : pdus) {
            SmsMessage message = SmsMessage.createFromPdu((byte[]) pdu);
            if (message == null) {
                continue;
            }
            if (sender.length() == 0) {
                String address = message.getOriginatingAddress();
                sender = address == null ? "" : address;
                timestamp = message.getTimestampMillis();
            }
            String part = message.getMessageBody();
            if (part != null) {
                body.append(part);
            }
        }

        Log.i(TAG, "SMS\t" + clean(Long.toString(timestamp))
                + "\t" + clean(sender)
                + "\t" + clean(body.toString()));
    }

    private static String clean(String value) {
        return value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
    }
}
