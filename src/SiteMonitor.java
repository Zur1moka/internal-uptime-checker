import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class SiteMonitor {
    public final String name;
    public final String url;

    public String state = "CHO KIEM TRA";
    public int lastStatusCode = 0;
    public long lastResponseMs = 0;
    public String lastErrorType = "-";
    public int consecutiveFailures = 0;
    public String lastCheckedAt = "-";
    public boolean alerting = false;

    public SiteMonitor(String name, String url) {
        this.name = name;
        this.url = url;
    }

    public boolean applyResult(CheckResult r, int alertThreshold) {
        this.lastStatusCode = r.statusCode;
        this.lastResponseMs = r.responseTimeMs;
        this.lastErrorType = r.errorType;
        this.lastCheckedAt = r.checkedAt;

        if (r.up) {
            boolean recovered = this.alerting;
            this.consecutiveFailures = 0;
            this.alerting = false;
            this.state = "UP";
            return recovered;
        }

        this.consecutiveFailures++;
        if (this.consecutiveFailures >= alertThreshold) {
            this.alerting = true;
            this.state = "CANH BAO";
        } else {
            this.state = "DOWN";
        }
        return false;
    }

    public static synchronized void appendHistoryCsv(File csvFile, SiteMonitor site, CheckResult r) {
        boolean writeHeader = !csvFile.exists() || csvFile.length() == 0;
        try (BufferedWriter bw = new BufferedWriter(
                new FileWriter(csvFile, StandardCharsets.UTF_8, true))) {
            if (writeHeader) {
                bw.write("ThoiGian,TenWeb,URL,TrangThai,HTTPCode,PhanHoiMs,LoaiLoi,LoiLienTiep,ChiTiet");
                bw.newLine();
            }
            bw.write(String.join(",",
                    csv(r.checkedAt),
                    csv(site.name),
                    csv(site.url),
                    csv(site.state),
                    String.valueOf(r.statusCode),
                    String.valueOf(r.responseTimeMs),
                    csv(r.errorType),
                    String.valueOf(site.consecutiveFailures),
                    csv(r.detail)));
            bw.newLine();
        } catch (IOException ignored) {
        }
    }

    private static String csv(String value) {
        String safe = value == null ? "" : value.replace("\"", "\"\"");
        return "\"" + safe + "\"";
    }
}
