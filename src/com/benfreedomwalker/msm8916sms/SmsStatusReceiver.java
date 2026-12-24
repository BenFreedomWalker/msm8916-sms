package com.benfreedomwalker.msm8916sms;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public final class SmsStatusReceiver extends BroadcastReceiver {
    public static final String ACTION_SENT = "com.benfreedomwalker.msm8916sms.SMS_SENT";
    public static final String ACTION_DELIVERED = "com.benfreedomwalker.msm8916sms.SMS_DELIVERED";

    @Override public void onReceive(Context context, Intent intent) {
        long id = intent.getLongExtra("message_id", -1);
        if (id < 0) return;
        SmsStore store = new SmsStore(context);
        try {
            if (ACTION_SENT.equals(intent.getAction())) {
                String status = getResultCode() == Activity.RESULT_OK ? "sent" : "failed";
                store.updateStatus(id, status);
                Log.i("MSM8916SMS", "SMS_SENT id=" + id + " status=" + status);
            } else if (ACTION_DELIVERED.equals(intent.getAction())) {
                if (getResultCode() == Activity.RESULT_OK) {
                    store.recordDelivery(id);
                    Log.i("MSM8916SMS", "SMS_DELIVERED id=" + id);
                } else {
                    store.updateStatus(id, "delivery failed");
                    Log.w("MSM8916SMS", "SMS_DELIVERY_FAILED id=" + id + " result=" + getResultCode());
                }
            }
        } finally {
            store.close();
        }
    }
}