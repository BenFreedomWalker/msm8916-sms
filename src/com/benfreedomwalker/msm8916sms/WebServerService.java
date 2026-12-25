package com.benfreedomwalker.msm8916sms;

import android.app.Service;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.ContentUris;
import android.database.Cursor;
import android.net.Uri;
import android.os.IBinder;
import android.telephony.SmsManager;
import android.util.Log;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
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
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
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
            socket.setSoTimeout(10000);
            InputStream in = socket.getInputStream();
            ByteArrayOutputStream headerBytes = new ByteArrayOutputStream();
            int state = 0, value;
            while ((value = in.read()) != -1) {
                headerBytes.write(value);
                if ((state == 0 && value == 13) || (state == 2 && value == 13)) state++;
                else if ((state == 1 && value == 10) || (state == 3 && value == 10)) state++;
                else state = value == 13 ? 1 : 0;
                if (state == 4) break;
                if (headerBytes.size() > 16384) throw new Exception("HTTP headers too large");
            }
            if (value == -1) return;
            String headers = new String(headerBytes.toByteArray(), "UTF-8");
            String[] lines = headers.split("\\r\\n");
            if (lines.length == 0) return;
            String[] bits = lines[0].split(" ");
            String method = bits.length > 0 ? bits[0] : "GET";
            String path = bits.length > 1 ? bits[1] : "/";
            int contentLength = 0;
            for (int i = 1; i < lines.length; i++) {
                if (lines[i].toLowerCase().startsWith("content-length:"))
                    contentLength = Integer.parseInt(lines[i].substring(lines[i].indexOf(':') + 1).trim());
            }
            if (contentLength < 0 || contentLength > 65536) throw new Exception("Invalid request size");
            byte[] requestData = new byte[contentLength];
            int offset = 0;
            while (offset < contentLength) {
                int n = in.read(requestData, offset, contentLength - offset);
                if (n < 0) break;
                offset += n;
            }
            String requestBody = new String(requestData, 0, offset, "UTF-8");

            String body;
            String type = "application/json; charset=utf-8";
            int status = 200;
            if ("/api/refresh".equals(path) && "POST".equals(method)) {
                Cursor cursor = null;
                int imported = 0;
                try {
                    cursor = getContentResolver().query(Uri.parse("content://sms/inbox"),
                        new String[] { "_id", "address", "date", "body" },
                        null, null, "date DESC");
                    if (cursor == null) throw new Exception("SMS inbox query returned no data.");
                    SmsStore store = new SmsStore(this);
                    try {
                        while (cursor.moveToNext()) {
                            long providerId = cursor.getLong(0);
                            String sender = cursor.isNull(1) ? "" : cursor.getString(1);
                            long received = cursor.getLong(2);
                            String message = cursor.isNull(3) ? "" : cursor.getString(3);
                            if (store.insertProviderMessage(providerId, sender, received, message) != -1) imported++;
                        }
                    } finally { store.close(); }
                    body = new JSONObject().put("ok", true).put("imported", imported).put("scanned", cursor.getCount()).toString();
                    Log.i(TAG, "SMS_PROVIDER manual refresh scanned=" + cursor.getCount() + " imported=" + imported);
                } catch (Exception e) {
                    status = 400;
                    body = new JSONObject().put("ok", false).put("error", e.getMessage() == null ? "Could not refresh SMS inbox" : e.getMessage()).toString();
                    Log.e(TAG, "SMS_PROVIDER manual refresh failed", e);
                } finally {
                    if (cursor != null) cursor.close();
                }
            } else if ("/api/messages".equals(path) && "GET".equals(method)) {
                SmsStore store = new SmsStore(this);
                try { body = store.list().toString(); } finally { store.close(); }
            } else if ("/api/delete".equals(path) && "POST".equals(method)) {
                try {
                    JSONObject request = new JSONObject(requestBody);
                    org.json.JSONArray idsJson = request.optJSONArray("ids");
                    if (idsJson == null || idsJson.length() == 0) throw new IllegalArgumentException("Select at least one message.");
                    long[] ids = new long[idsJson.length()];
                    SmsStore store = new SmsStore(this);
                    try {
                        for (int i = 0; i < ids.length; i++) {
                            ids[i] = idsJson.getLong(i);
                            long providerId = store.getProviderId(ids[i]);
                            if (providerId >= 0) {
                                int removed = getContentResolver().delete(
                                    ContentUris.withAppendedId(Uri.parse("content://sms"), providerId), null, null);
                                if (removed == 0) throw new SecurityException("The modem did not allow deleting SMS " + providerId + ". The app may need to be the default SMS app.");
                            }
                        }
                        store.deleteLocal(ids);
                    } finally { store.close(); }
                    body = new JSONObject().put("ok", true).put("deleted", ids.length).toString();
                    Log.i(TAG, "SMS_DELETE count=" + ids.length);
                } catch (Exception e) {
                    status = 400;
                    body = new JSONObject().put("ok", false).put("error", e.getMessage() == null ? "Could not delete messages" : e.getMessage()).toString();
                    Log.e(TAG, "SMS_DELETE failed", e);
                }
            } else if ("/api/send".equals(path) && "POST".equals(method)) {
                try {
                    JSONObject data = new JSONObject(requestBody);
                    String number = data.optString("number", "").trim();
                    String message = data.optString("message", "").trim();
                    if (number.length() == 0 || message.length() == 0)
                        throw new IllegalArgumentException("Enter a phone number and message.");
                    SmsManager manager = SmsManager.getDefault();
                    java.util.ArrayList<String> parts = manager.divideMessage(message);
                    SmsStore store = new SmsStore(this);
                    long messageId;
                    try { messageId = store.insertOutgoing(number, System.currentTimeMillis(), message, parts.size()); }
                    finally { store.close(); }
                    java.util.ArrayList<PendingIntent> sentIntents = new java.util.ArrayList<PendingIntent>();
                    java.util.ArrayList<PendingIntent> deliveryIntents = new java.util.ArrayList<PendingIntent>();
                    for (int i = 0; i < parts.size(); i++) {
                        int request = (int)(messageId * 31 + i);
                        Intent sent = new Intent(this, SmsStatusReceiver.class);
                        sent.setAction(SmsStatusReceiver.ACTION_SENT);
                        sent.putExtra("message_id", messageId);
                        Intent delivered = new Intent(this, SmsStatusReceiver.class);
                        delivered.setAction(SmsStatusReceiver.ACTION_DELIVERED);
                        delivered.putExtra("message_id", messageId);
                        sentIntents.add(PendingIntent.getBroadcast(this, request, sent, 0));
                        deliveryIntents.add(PendingIntent.getBroadcast(this, request + 100000, delivered, 0));
                    }
                    try {
                        manager.sendMultipartTextMessage(number, null, parts, sentIntents, deliveryIntents);
                    } catch (Exception sendError) {
                        SmsStore failedStore = new SmsStore(this);
                        try { failedStore.updateStatus(messageId, "failed"); }
                        finally { failedStore.close(); }
                        throw sendError;
                    }
                    body = new JSONObject().put("ok", true).toString();
                    Log.i(TAG, "SMS_SEND submitted to " + number);
                } catch (Exception e) {
                    status = 400;
                    body = new JSONObject().put("ok", false).put("error",
                        e.getMessage() == null ? "Could not send SMS" : e.getMessage()).toString();
                    Log.e(TAG, "SMS_SEND failed", e);
                }
            } else if ("/".equals(path) || "/index.html".equals(path)) {
                body = PAGE;
                type = "text/html; charset=utf-8";
            } else {
                status = 404;
                body = "{\"error\":\"Not found\"}";
            }
            byte[] data = body.getBytes("UTF-8");
            OutputStream out = socket.getOutputStream();
            String reason = status == 200 ? "OK" : (status == 400 ? "Bad Request" : "Not Found");
            String response = "HTTP/1.1 " + status + " " + reason + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + data.length + "\r\n"
                + "Connection: close\r\n"
                + "Cache-Control: no-store\r\n\r\n";
            out.write(response.getBytes("UTF-8"));
            out.write(data);
            out.flush();
        } catch (Exception e) {
            Log.w(TAG, "HTTP request failed", e);
        } finally {
            try { socket.close(); } catch (Exception ignored) { }
        }
    }

    private static final String PAGE =
        "<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>"
      + "<title>SMS Messenger</title><style>"
      + "*{box-sizing:border-box}body{margin:0;font:15px Arial,sans-serif;background:#eef1f5;color:#182230}"
      + ".app{height:100vh;max-width:1100px;margin:auto;background:#fff;display:flex;flex-direction:column}"
      + "header{padding:16px 18px;background:#1769aa;color:#fff}header h1{font-size:21px;margin:0}"
      + ".toolbar{padding:10px;display:flex;gap:8px;border-bottom:1px solid #e4e8ee}"
      + "input,textarea,button{font:inherit;border:1px solid #ccd3dc;border-radius:7px;padding:10px}"
      + "input{min-width:0;flex:1}.layout{display:flex;min-height:0;flex:1}"
      + "#threads{width:36%;min-width:230px;border-right:1px solid #e4e8ee;overflow:auto}"
      + ".thread{padding:13px;border-bottom:1px solid #edf0f3;cursor:pointer}.thread.active{background:#e8f2fc}"
      + ".thread strong{display:block}.preview{font-size:13px;color:#667085;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;margin-top:5px}.manage{display:flex;gap:5px;padding:8px;flex-wrap:wrap}.manage button{font-size:12px;padding:7px}.pick{float:right}.bubble{position:relative}.bubble input{width:auto;flex:none;margin-right:6px}"
      + "#chat{flex:1;display:flex;flex-direction:column;min-width:0}#title{padding:13px;border-bottom:1px solid #e4e8ee;font-weight:bold}"
      + "#messages{flex:1;overflow:auto;padding:14px;background:#f7f9fb}.bubble{max-width:82%;padding:10px 12px;border-radius:12px;margin:7px 0;white-space:pre-wrap;overflow-wrap:anywhere;background:#fff;border:1px solid #e4e8ee}"
      + ".out{margin-left:auto;background:#d9f3df;border-color:#c5e8ce}.time{display:block;font-size:11px;color:#697586;margin-top:5px;text-align:right}.delivery{font-weight:bold;margin-left:5px}"
      + "#composer{display:flex;gap:8px;padding:10px;border-top:1px solid #e4e8ee}#text{flex:1;resize:none;min-height:42px;max-height:120px}"
      + "button{background:#1769aa;color:#fff;border:0;cursor:pointer}button:disabled{opacity:.5}"
      + ".empty{padding:22px;color:#697586;text-align:center}.newrow{display:flex;gap:7px;padding:9px;border-bottom:1px solid #eee}"
      + "@media(max-width:620px){#threads{width:40%;min-width:125px}.thread{padding:10px}header{padding:12px}.toolbar{padding:7px}#messages{padding:8px}}"
      + "</style></head><body><div class='app'><header><h1>SMS Messenger</h1></header>"
      + "<div id='status' style='padding:6px 12px;color:#667085;font-size:12px'>Loading messages…</div><div class='toolbar'><button id='refresh' onclick='syncInbox()'>Refresh inbox</button><input id='search' placeholder='Search messages or numbers…'><select id='sort'><option value='recent'>Latest activity</option><option value='old'>Oldest activity</option><option value='name'>Name / number</option></select></div>"
      + "<div class='layout'><aside id='threads'><div class='newrow'><input id='number' placeholder='Phone number'><button onclick='startNew()'>New</button></div><div class='manage'><button onclick='selectAllThreads()'>Select all chats</button><button onclick='deleteSelectedThreads()'>Delete chats</button></div><div id='threadlist'></div></aside>"
      + "<section id='chat'><div id='title'>Choose a conversation</div><div class='manage'><button onclick='selectAllMessages()'>Select all messages</button><button onclick='deleteSelectedMessages()'>Delete selected</button><button onclick='deleteConversation()'>Delete conversation</button></div><div id='messages' class='empty'>Select a sender or start a new conversation.</div>"
      + "<form id='composer'><textarea id='text' placeholder='Write a message…' disabled></textarea><button id='send' disabled>Send</button></form></section></div></div>"
      + "<script>let all=[],selected=null,threads=[],selectedThreads=[];const $=id=>document.getElementById(id);"
      + "function esc(s){return String(s==null?'':s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/\"/g,'&quot;').replace(/'/g,'&#39;')}"
      + "function group(){let map=Object.create(null);all.forEach(m=>{let k=String(m.sender||'Unknown');(map[k]||(map[k]=[])).push(m)});threads=Object.keys(map).map(k=>({number:k,messages:map[k].sort((a,b)=>Number(a.received)-Number(b.received)),last:Math.max.apply(null,map[k].map(x=>Number(x.received)||0))}));"
      + "let q=$('search').value.toLowerCase();threads=threads.filter(t=>(t.number+' '+t.messages.map(m=>String(m.body||'')).join(' ')).toLowerCase().indexOf(q)!==-1);let s=$('sort').value;"
      + "threads.sort((a,b)=>s==='name'?a.number.toLowerCase().localeCompare(b.number.toLowerCase()):(s==='old'?a.last-b.last:b.last-a.last));"
      + "let list=$('threadlist');list.innerHTML='';threads.forEach(t=>{let m=t.messages[t.messages.length-1],item=document.createElement('div');item.className='thread'+(selected===t.number?' active':'');let pick=document.createElement('input');pick.type='checkbox';pick.className='pick';pick.checked=selectedThreads.indexOf(t.number)!==-1;pick.onclick=e=>{e.stopPropagation();if(pick.checked)selectedThreads.push(t.number);else selectedThreads=selectedThreads.filter(x=>x!==t.number)};item.appendChild(pick);item.onclick=()=>openThread(t.number);let name=document.createElement('strong');name.textContent=t.number;let preview=document.createElement('div');preview.className='preview';preview.textContent=(Number(m.type)===2?'You: ':'')+String(m.body||'');let date=document.createElement('div');date.className='preview';date.textContent=new Date(t.last).toLocaleString();item.appendChild(name);item.appendChild(preview);item.appendChild(date);list.appendChild(item)});if(!threads.length)list.innerHTML='<div class=\\\"empty\\\">No conversations found.</div>'; $('status').textContent=all.length+' messages · '+Object.keys(map).length+' conversations';}"
      + "function renderChat(forceBottom){let box=$('messages'),oldTop=box.scrollTop,wasAtBottom=box.scrollHeight-box.scrollTop-box.clientHeight<40;"
      + "let msgs=all.filter(m=>m.sender===selected).sort((a,b)=>a.received-b.received);$('title').textContent=selected||'Choose a conversation';$('text').disabled=!selected;$('send').disabled=!selected;"
      + "box.className='';box.innerHTML=msgs.map(m=>'<div class=\"bubble '+(m.type===2?'out':'')+'\">'+esc(m.body)+'<span class=\"time\">'+new Date(m.received).toLocaleString()+(m.type===2?'<span class=\\\"delivery\\\">'+esc(m.status||'sending')+'</span>':'')+'</span></div>').join('')||'<div class=\"empty\">No messages in this conversation yet. Send the first one.</div>';box.scrollTop=(forceBottom||wasAtBottom)?box.scrollHeight:oldTop;}"
      + "function openThread(n){selected=n;group();renderChat(true)}function selectAllMessages(){document.querySelectorAll('.message-pick').forEach(x=>x.checked=true)}function selectedMessageIds(){return Array.prototype.slice.call(document.querySelectorAll('.message-pick:checked')).map(x=>Number(x.value))}async function deleteIds(ids){if(!ids.length)return alert('Select at least one message.');if(!confirm('Permanently delete '+ids.length+' message(s) from the modem and messenger?'))return;try{let r=await fetch('/api/delete',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({ids:ids})});let d=await r.json();if(!r.ok)throw Error(d.error||'Delete failed');await refresh()}catch(e){alert(e.message)}}function deleteSelectedMessages(){deleteIds(selectedMessageIds())}function deleteConversation(){if(!selected)return;deleteIds(all.filter(m=>m.sender===selected).map(m=>m.id))}function selectAllThreads(){selectedThreads=threads.map(t=>t.number);group()}function deleteSelectedThreads(){deleteIds(all.filter(m=>selectedThreads.indexOf(m.sender)!==-1).map(m=>m.id));selectedThreads=[]}function startNew(){let n=$('number').value.trim();if(!n)return;selected=n;$('number').value='';group();renderChat()}"
      + "async function refresh(){try{let r=await fetch('/api/messages',{cache:'no-store'});all=await r.json();group();if(selected)renderChat()}catch(e){$('status').textContent='Could not load messages: '+e;$('title').textContent='Connection error: '+e}}"
      + "async function syncInbox(){let b=$('refresh');b.disabled=true;b.textContent='Refreshing…';try{let r=await fetch('/api/refresh',{method:'POST'});let d=await r.json();if(!r.ok)throw Error(d.error||'Refresh failed');await refresh();$('status').textContent='Imported '+d.imported+' new messages · scanned '+d.scanned+' inbox messages'}catch(e){$('status').textContent='Refresh failed: '+e.message}finally{b.disabled=false;b.textContent='Refresh inbox'}}"
      + "$('search').addEventListener('input',group);$('sort').addEventListener('change',group);"
      + "$('composer').addEventListener('submit',async e=>{e.preventDefault();let message=$('text').value.trim();if(!selected||!message)return;$('send').disabled=true;try{let r=await fetch('/api/send',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({number:selected,message})});let d=await r.json();if(!r.ok)throw Error(d.error||'Send failed');$('text').value='';await refresh()}catch(err){alert(err.message)}finally{$('send').disabled=!selected}});"
      + "refresh();</script></body></html>";

    @Override public void onDestroy() {
        running = false;
        try { if (server != null) server.close(); } catch (Exception ignored) { }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
