package com.sxsy.mobile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 轻量 HTTP 客户端：手动维护 Cookie，手动跟随重定向（与脚本的 requests.Session 行为一致） */
public class Http {

    public static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36 Edg/137.0.0.0";

    private static final int TIMEOUT = 20000;
    private static final int MAX_REDIRECT = 5;

    private final LinkedHashMap<String, String> cookies = new LinkedHashMap<>();
    private String referer = "";

    public static class Resp {
        public int code;
        public byte[] data = new byte[0];
        public String text = "";
        public String location = "";

        public boolean ok() {
            return code >= 200 && code < 400;
        }
    }

    public Http() {
    }

    public Http(String cookieHeader) {
        setCookieHeader(cookieHeader);
    }

    public void setCookieHeader(String header) {
        cookies.clear();
        if (header == null) return;
        for (String part : header.split(";")) {
            part = part.trim();
            if (part.isEmpty()) continue;
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            cookies.put(part.substring(0, eq).trim(), part.substring(eq + 1).trim());
        }
    }

    public String cookieHeader() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : cookies.entrySet()) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    public boolean hasCookie() {
        return !cookies.isEmpty();
    }

    /** 可选的 Referer 请求头（推广访问等需要） */
    public void setReferer(String value) {
        this.referer = value == null ? "" : value;
    }

    public Resp get(String url) throws IOException {
        return exec("GET", url, null, 0);
    }

    public Resp postForm(String url, String body) throws IOException {
        return exec("POST", url, body, 0);
    }

    private Resp exec(String method, String url, String body, int depth) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(TIMEOUT);
            conn.setReadTimeout(TIMEOUT);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept", "*/*");
            conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
            String ck = cookieHeader();
            if (!ck.isEmpty()) conn.setRequestProperty("Cookie", ck);
            if (!referer.isEmpty()) conn.setRequestProperty("Referer", referer);

            if (body != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                byte[] payload = body.getBytes(StandardCharsets.UTF_8);
                conn.setFixedLengthStreamingMode(payload.length);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload);
                }
            }

            Resp resp = new Resp();
            resp.code = conn.getResponseCode();
            storeCookies(conn.getHeaderFields());

            String loc = conn.getHeaderField("Location");
            if (loc != null) resp.location = loc;

            InputStream is = resp.code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (is != null) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
                is.close();
                resp.data = bos.toByteArray();
                resp.text = decode(resp.data, conn.getContentType());
            }

            boolean redirect = resp.code == 301 || resp.code == 302 || resp.code == 303
                    || resp.code == 307 || resp.code == 308;
            if (redirect && !resp.location.isEmpty() && depth < MAX_REDIRECT) {
                String next = new URL(new URL(url), resp.location).toString();
                String nextMethod = (resp.code == 303) ? "GET" : method;
                return exec(nextMethod, next, resp.code == 307 || resp.code == 308 ? body : null, depth + 1);
            }
            return resp;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void storeCookies(Map<String, List<String>> headers) {
        if (headers == null) return;
        for (Map.Entry<String, List<String>> e : headers.entrySet()) {
            String key = e.getKey();
            if (key == null || !"set-cookie".equals(key.toLowerCase(Locale.ROOT))) continue;
            List<String> values = e.getValue();
            if (values == null) continue;
            for (String raw : values) {
                if (raw == null) continue;
                String first = raw.split(";", 2)[0];
                int eq = first.indexOf('=');
                if (eq <= 0) continue;
                String name = first.substring(0, eq).trim();
                String value = first.substring(eq + 1).trim();
                if (name.isEmpty()) continue;
                if (value.isEmpty() || "deleted".equalsIgnoreCase(value)) cookies.remove(name);
                else cookies.put(name, value);
            }
        }
    }

    private static final Pattern META_CHARSET =
            Pattern.compile("charset\\s*=\\s*[\"']?([a-zA-Z0-9_\\-]+)", Pattern.CASE_INSENSITIVE);

    private String decode(byte[] data, String contentType) {
        String charset = null;
        if (contentType != null) {
            Matcher m = META_CHARSET.matcher(contentType);
            if (m.find()) charset = m.group(1);
        }
        if (charset == null) {
            String head = new String(data, 0, Math.min(data.length, 2048), StandardCharsets.ISO_8859_1);
            Matcher m = META_CHARSET.matcher(head);
            if (m.find()) charset = m.group(1);
        }
        if (charset != null) {
            try {
                return new String(data, charset);
            } catch (Exception ignored) {
            }
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data)).toString();
        } catch (Exception e) {
            try {
                return new String(data, "GBK");
            } catch (Exception e2) {
                return new String(data, StandardCharsets.UTF_8);
            }
        }
    }
}
