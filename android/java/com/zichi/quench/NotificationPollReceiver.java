package com.zichi.quench;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 后台互动通知轮询（v4.12-dev12）：
 * 约每 15 分钟由系统闹钟唤起一次，向云函数拉取未读通知事件，
 * 有好友呼救 / 加好友等事件就弹本地通知并确认已读。
 */
public class NotificationPollReceiver extends BroadcastReceiver {

    private static final String API_URL =
            "https://zichi-d6g4hl1uo44213fbe-1325799323.ap-shanghai.app.tcloudbase.com/api";

    @Override
    public void onReceive(final Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    poll(app);
                } catch (Exception ignored) {
                } finally {
                    try { pending.finish(); } catch (Exception ignored) {}
                }
            }
        }).start();
    }

    private void poll(Context ctx) throws Exception {
        String token = NotificationHelper.getAuthToken(ctx);
        if (token == null || token.isEmpty()) return;
        boolean dev = NotificationHelper.isDevMode(ctx);

        JSONObject req = new JSONObject();
        req.put("action", "notify.poll");
        req.put("token", token);
        if (dev) req.put("env", "dev");
        JSONObject res = new JSONObject(httpPost(API_URL, req.toString()));
        if (!res.optBoolean("ok")) return;
        JSONObject data = res.optJSONObject("data");
        if (data == null) return;
        JSONArray events = data.optJSONArray("events");
        if (events == null || events.length() == 0) return;

        JSONArray ids = new JSONArray();
        boolean foreground = MainActivity.isAppForeground();
        for (int i = 0; i < events.length() && i < 10; i++) {
            JSONObject ev = events.optJSONObject(i);
            if (ev == null) continue;
            String id = ev.optString("id", "");
            if (id.isEmpty()) continue;
            ids.put(id);
            String kind = ev.optString("kind", "");
            String title = ev.optString("title", "");
            String body = ev.optString("body", "");
            JSONObject d = ev.optJSONObject("data");
            String route = "friends:list";
            if ("sos".equals(kind)) {
                String sessionId = d == null ? "" : d.optString("sessionId", "");
                route = "sos:" + sessionId;
                /* 前台时由页面里的 sos.poll 立刻弹出接听页，避免重复提醒 */
                if (foreground) continue;
            } else if ("friend_request".equals(kind)) {
                route = "friends:requests";
            }
            NotificationHelper.showInteractionNotification(ctx, title, body, route);
        }

        if (ids.length() > 0) {
            JSONObject ack = new JSONObject();
            ack.put("action", "notify.ack");
            ack.put("token", token);
            if (dev) ack.put("env", "dev");
            ack.put("ids", ids);
            try { httpPost(API_URL, ack.toString()); } catch (Exception ignored) {}
        }
    }

    private String httpPost(String urlStr, String body) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
            byte[] out = body.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(out.length);
            conn.connect();
            OutputStream os = conn.getOutputStream();
            os.write(out);
            os.flush();
            os.close();
            int code = conn.getResponseCode();
            InputStream is = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            if (is == null) return "";
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            return sb.toString();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}