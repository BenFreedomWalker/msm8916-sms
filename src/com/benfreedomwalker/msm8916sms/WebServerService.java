package com.benfreedomwalker.msm8916sms;

import android.app.Service;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.IBinder;
import android.util.Log;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;

public final class WebServerService extends Service {
    private static final String TAG = "MSM8916SMS";
    private static final int PORT = 8080;
    private volatile boolean running;
    private ServerSocket server;
    private Thread thread;

    @Override public void onCreate() {
        super.onCreate();
        running = true;
        thread = new Thread(new Runnable() {
            @Override public void run() { serve(); }
        }, "WebSmsHttp");
        thread.start();
        Thread poller = new Thread(new Runnable() {
            @Override public void run() { pollSmsProvider(); }
        }, "SmsProviderPoller");
        poller.start();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    private void pollSmsProvider() {
        final Uri inbox = Uri.parse("content://sms/inbox");
        while (running) {
            Cursor cursor = null;
            try {
                cursor = getContentResolver().query(inbox,
                    new String[] { "_id", "address", "date", "body" },
                    null, null, "date DESC");
                int imported = 0;
                if (cursor != null) {
                    SmsStore store = new SmsStore(this);
                    while (cursor.moveToNext()) {
                        long providerId = cursor.getLong(0);
                        String sender = cursor.isNull(1) ? "" : cursor.getString(1);
                        long received = cursor.getLong(2);
                        String body = cursor.isNull(3) ? "" : cursor.getString(3);
                        if (store.insertProviderMessage(providerId, sender, received, body) != -1)
                            imported++;
                    }
                    store.close();
                    Log.i(TAG, "SMS_PROVIDER rows=" + cursor.getCount() + " imported=" + imported);
                } else {
                    Log.w(TAG, "SMS_PROVIDER query returned null cursor");
                }
            } catch (SecurityException e) {
                Log.e(TAG, "SMS_PROVIDER permission denied; READ_SMS is required", e);
            } catch (Exception e) {
                Log.e(TAG, "SMS_PROVIDER query failed", e);
            } finally {
                if (cursor != null) cursor.close();
            }
            try { Thread.sleep(3000); }
            catch (InterruptedException e) { return; }
        }
    }

    private void serve() {
        try {
            server = new ServerSocket(PORT, 16);
            Log.i(TAG, "WEB_SERVER http://0.0.0.0:" + PORT + "/");
            logAddresses();
            while (running) {
                final Socket client = server.accept();
                Thread worker = new Thread(new Runnable() {
                    @Override public void run() { handle(client); }
                }, "WebSmsClient");
                worker.start();
            }
        } catch (Exception e) {
            if (running) Log.e(TAG, "HTTP server failed", e);
        }
    }

    private void logAddresses() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                Enumeration<InetAddress> addresses = interfaces.nextElement().getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (!address.isLoopbackAddress() && address.getHostAddress().indexOf(':') < 0)
                        Log.i(TAG, "OPEN http://" + address.getHostAddress() + ":" + PORT + "/");
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not list network addresses", e);
        }
    }

    private void handle(Socket socket) {
        try {
            socket.setSoTimeout(5000);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
            String request = in.readLine();
            if (request == null) return;
            String[] bits = request.split(" ");
            String path = bits.length > 1 ? bits[1] : "/";
            String body;
            String type;
            if ("/api/messages".equals(path)) {
                body = new SmsStore(this).list().toString();
                type = "application/json; charset=utf-8";
            } else if ("/".equals(path) || "/index.html".equals(path)) {
                body = PAGE;
                type = "text/html; charset=utf-8";
            } else {
                body = "Not found";
                type = "text/plain; charset=utf-8";
            }
            byte[] data = body.getBytes("UTF-8");
            OutputStream out = socket.getOutputStream();
            String header = "HTTP/1.1 " + ("/".equals(path) || "/index.html".equals(path) || "/api/messages".equals(path) ? "200 OK" : "404 Not Found") + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + data.length + "\r\n"
                + "Connection: close\r\n"
                + "Cache-Control: no-store\r\n\r\n";
            out.write(header.getBytes("UTF-8"));
            out.write(data);
            out.flush();
        } catch (Exception e) {
            Log.w(TAG, "HTTP request failed", e);
        } finally {
            try { socket.close(); } catch (Exception ignored) { }
        }
    }

    private static final String PAGE =
        "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
      + "<meta charset='utf-8'><title>Web SMS</title><style>"
      + "body{font:16px Arial,sans-serif;background:#f2f4f7;color:#17202a;margin:0;padding:18px}"
      + "header{max-width:850px;margin:auto}h1{font-size:25px}#status{color:#667085;font-size:13px}"
      + "article{background:white;border:1px solid #e1e5eb;border-radius:8px;padding:14px;margin:12px 0;max-width:850px}"
      + ".sender{font-weight:bold}.date{float:right;color:#667085;font-size:12px}.body{white-space:pre-wrap;overflow-wrap:anywhere;margin-top:9px}"
      + "</style></head><body><header><h1>SMS Inbox</h1><div id='status'>Connecting…</div><main id='messages'></main></header>"
      + "<script>async function refresh(){try{let r=await fetch('/api/messages',{cache:'no-store'});let a=await r.json();"
      + "document.getElementById('status').textContent=a.length+' messages · refreshes every 3 seconds';"
      + "document.getElementById('messages').innerHTML=a.map(m=>'<article><b>'+esc(m.sender)+'</b><small>'+new Date(m.received).toLocaleString()+'</small><div>'+esc(m.body)+'</div></article>').join('')||'<p>No messages received yet.</p>'"
      + "}catch(e){document.getElementById('status').textContent='Connection error: '+e}}function esc(s){return String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;')}refresh();setInterval(refresh,3000);</script></body></html>";

    @Override public void onDestroy() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) { }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}