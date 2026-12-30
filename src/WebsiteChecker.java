import java.io.IOException;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.net.UnknownHostException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import javax.net.ssl.SSLException;

public class WebsiteChecker {
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static CheckResult check(String rawUrl, int timeoutMs) {
        String now = LocalDateTime.now().format(TIME_FMT);
        long start = System.nanoTime();
        HttpURLConnection conn = null;

        try {
            URL url = URI.create(rawUrl.trim()).toURL();
            String protocol = url.getProtocol().toLowerCase();
            if (!protocol.equals("http") && !protocol.equals("https")) {
                return new CheckResult(false, -1, 0, "INVALID_URL",
                        "Chi ho tro giao thuc http/https", now);
            }

            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("User-Agent", "InternalUptimeChecker/2.0");

            int code = conn.getResponseCode();
            long elapsedMs = (System.nanoTime() - start) / 1_000_000L;

            if (code >= 200 && code < 400) {
                return new CheckResult(true, code, elapsedMs, "NONE",
                        "Hoat dong binh thuong", now);
            }
            if (code >= 400 && code < 500) {
                return new CheckResult(false, code, elapsedMs, "HTTP_4XX",
                        "Loi phia client (HTTP " + code + ")", now);
            }
            return new CheckResult(false, code, elapsedMs, "HTTP_5XX",
                    "Loi phia server (HTTP " + code + ")", now);

        } catch (IllegalArgumentException | MalformedURLException e) {
            return new CheckResult(false, -1, elapsed(start), "INVALID_URL",
                    "URL khong hop le", now);
        } catch (UnknownHostException e) {
            return new CheckResult(false, -1, elapsed(start), "DNS_ERROR",
                    "Khong phan giai duoc ten mien", now);
        } catch (SocketTimeoutException e) {
            return new CheckResult(false, -1, elapsed(start), "TIMEOUT",
                    "Qua thoi gian cho (" + timeoutMs + " ms)", now);
        } catch (ConnectException e) {
            return new CheckResult(false, -1, elapsed(start), "CONNECTION_REFUSED",
                    "May chu tu choi ket noi hoac dang tat", now);
        } catch (SSLException e) {
            return new CheckResult(false, -1, elapsed(start), "SSL_ERROR",
                    "Loi chung chi hoac bat tay TLS/SSL", now);
        } catch (IOException e) {
            return new CheckResult(false, -1, elapsed(start), "IO_ERROR",
                    e.getMessage() == null ? "Loi mang" : e.getMessage(), now);
        } catch (Exception e) {
            return new CheckResult(false, -1, elapsed(start), "UNKNOWN_ERROR",
                    e.getMessage() == null ? "Loi khong xac dinh" : e.getMessage(), now);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static long elapsed(long startNano) {
        return (System.nanoTime() - startNano) / 1_000_000L;
    }
}