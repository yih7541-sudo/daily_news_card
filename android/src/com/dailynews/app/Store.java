package com.dailynews.app;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** 기기에 저장된 회차와, 서버(GitHub)에서 받아오는 일을 맡는다. */
final class Store {
    // Pages가 안 되면 같은 저장소의 원본 주소로 받는다
    private static final String[] BASES = {
        "https://yih7541-sudo.github.io/daily_news_card/",
        "https://raw.githubusercontent.com/yih7541-sudo/daily_news_card/main/"
    };
    private static final Pattern KEY = Pattern.compile("\\d{4}-\\d{2}-\\d{2}-[12]");
    private static final Pattern BUILD = Pattern.compile("<meta name=\"build\" content=\"(\\d+)\">");

    private Store() {}

    static File file(Context c, String name) { return new File(c.getFilesDir(), name); }

    static String all(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) {
                o.write(b, 0, n);
                if (o.size() > 5000000) throw new IOException("too large");
            }
            return o.toString("UTF-8");
        } finally { in.close(); }
    }

    static String read(File f) {
        try { return f.exists() ? all(new FileInputStream(f)) : ""; }
        catch (IOException e) { return ""; }
    }

    /** 쓰다가 꺼져도 기존 파일이 깨지지 않게 임시 파일에 쓴 뒤 바꾼다. */
    static void write(File f, String s) throws IOException {
        File t = new File(f.getPath() + ".tmp");
        FileOutputStream o = new FileOutputStream(t);
        try { o.write(s.getBytes("UTF-8")); o.getFD().sync(); } finally { o.close(); }
        if (!t.renameTo(f)) throw new IOException("rename");
    }

    static String get(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(15000);
        h.setUseCaches(false);
        h.setRequestProperty("Cache-Control", "no-cache");
        try {
            if (h.getResponseCode() != 200) throw new IOException("HTTP " + h.getResponseCode());
            return all(h.getInputStream());
        } finally { h.disconnect(); }
    }

    static File edition(Context c, String key) {
        return KEY.matcher(key).matches() ? file(c, "ed-" + key + ".json") : null;
    }

    static JSONObject index(Context c) {
        try { return new JSONObject(read(file(c, "index.json"))); }
        catch (Exception e) { return new JSONObject(); }
    }

    static JSONObject newest(Context c) {
        JSONArray a = index(c).optJSONArray("editions");
        return a == null ? null : a.optJSONObject(0);
    }

    /** 새 회차를 받고, 서버에서 지워진 회차는 기기에서도 지운다. 서버에 닿았으면 true. */
    static synchronized boolean sync(Context c) {
        for (String base : BASES) {
            try {
                syncFrom(c, base);
                updateScreen(c, base);
                return true;
            } catch (Exception e) { /* 다음 주소로 */ }
        }
        return false;
    }

    private static void syncFrom(Context c, String base) throws Exception {
        JSONObject remote = new JSONObject(get(base + "index.json?t=" + System.currentTimeMillis() / 60000));
        if (remote.optLong("updated") < index(c).optLong("updated")) return; // 캐시된 옛 목록
        JSONArray list = remote.getJSONArray("editions"), have = new JSONArray();
        Set<String> keep = new HashSet<String>();
        boolean complete = true;
        for (int i = 0; i < list.length(); i++) {
            JSONObject e = list.getJSONObject(i);
            String key = e.getString("key"), rev = e.getString("rev");
            File f = edition(c, key);
            if (f == null) continue;
            if (!rev.equals(rev(read(f)))) {
                try {
                    String body = get(base + "editions/" + key + ".json?r=" + rev);
                    if (rev.equals(rev(body))) write(f, body); else complete = false;
                } catch (IOException x) { complete = false; }
            }
            if (f.exists()) { have.put(e); keep.add(f.getName()); }
        }
        // 일부를 못 받았으면 시각을 0으로 두어 다음 확인 때 다시 받는다
        if (!complete) remote.put("updated", 0);
        remote.put("editions", have);
        write(file(c, "index.json"), remote.toString());
        File[] fs = c.getFilesDir().listFiles();
        if (fs != null && complete) for (File f : fs)
            if (f.getName().startsWith("ed-") && !keep.contains(f.getName())) f.delete();
    }

    static String rev(String body) {
        try { return new JSONObject(body).optString("rev"); } catch (Exception e) { return ""; }
    }

    static int build(String html) {
        Matcher m = BUILD.matcher(html);
        return m.find() && html.trim().endsWith("<!--END-->") ? Integer.parseInt(m.group(1)) : 0;
    }

    /** 앱 화면(index.html)도 새 버전이 있으면 받아 두고 다음 실행부터 쓴다. */
    private static void updateScreen(Context c, String base) {
        try {
            String html = get(base + "index.html?t=" + System.currentTimeMillis() / 60000);
            if (build(html) > build(screen(c))) write(file(c, "screen.html"), html);
        } catch (Exception e) { /* 화면은 지금 것을 계속 쓴다 */ }
    }

    static String screen(Context c) {
        String saved = read(file(c, "screen.html")), bundled = "";
        try { bundled = all(c.getAssets().open("index.html")); } catch (IOException e) { /* 없음 */ }
        return build(saved) > build(bundled) ? saved : bundled;
    }
}
