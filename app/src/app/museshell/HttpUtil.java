package app.museshell;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class HttpUtil {
    public static class Resp {
        public int code;
        public String body;
    }

    // Reused per-thread read buffer: poll loop runs forever, avoid GC churn.
    private static final ThreadLocal<byte[]> BUF = new ThreadLocal<byte[]>() {
        @Override protected byte[] initialValue() { return new byte[8192]; }
    };

    public static Resp request(String method, String urlStr, String token, String deviceId,
                               String body, int connectMs, int readMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(connectMs);
        conn.setReadTimeout(readMs);
        conn.setRequestProperty("X-Token", token == null ? "" : token);
        conn.setRequestProperty("X-Device", deviceId == null ? "" : deviceId);
        if (body != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            OutputStream os = conn.getOutputStream();
            os.write(body.getBytes(StandardCharsets.UTF_8));
            os.flush();
            os.close();
        }
        Resp r = new Resp();
        r.code = conn.getResponseCode();
        InputStream is = r.code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (is == null) {
            r.body = "";
        } else {
            ByteArrayOutputStream out = new ByteArrayOutputStream(1024);
            byte[] buf = BUF.get();
            int n;
            while ((n = is.read(buf)) != -1) out.write(buf, 0, n);
            is.close();
            r.body = new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
        conn.disconnect();
        return r;
    }
}
