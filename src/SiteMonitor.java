import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class SiteMonitor {
    public final String id;
    public final String name;
    public final String url;

    public String state = "CHO KIEM TRA";
    public int lastStatusCode = 0;
    public long lastResponseMs = 0;
    public String lastErrorType = "-";
    public String lastDetail = "-";
    public int consecutiveFailures = 0;
    public int totalChecks = 0;
    public int totalFailures = 0;
    public String lastCheckedAt = "-";
    public boolean alerting = false;

    private final List<Long> recentLatencies = new ArrayList<>();

    public SiteMonitor(String id, String name, String url) {
        this.id = id;
        this.name = name;
        this.url = url;
    }

    public synchronized boolean applyResult(CheckResult r, int alertThreshold) {
        this.totalChecks++;
        this.lastStatusCode = r.statusCode;
        this.lastResponseMs = r.responseTimeMs;
        this.lastErrorType = r.errorType;
        this.lastDetail = r.detail;
        this.lastCheckedAt = r.checkedAt;

        recentLatencies.add(r.responseTimeMs);
        if (recentLatencies.size() > 30) {
            recentLatencies.remove(0);
        }

        if (r.up) {
            boolean recovered = this.alerting || "CANH BAO".equals(this.state);
            this.consecutiveFailures = 0;
            this.alerting = false;
            this.state = "UP";
            return recovered;
        }

        this.totalFailures++;
        this.consecutiveFailures++;
        if (this.consecutiveFailures >= alertThreshold) {
            this.alerting = true;
            this.state = "CANH BAO";
        } else {
            this.state = "DOWN";
        }
        return false;
    }

    public synchronized String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"id\":\"").append(json(id)).append("\",");
        sb.append("\"name\":\"").append(json(name)).append("\",");
        sb.append("\"url\":\"").append(json(url)).append("\",");
        sb.append("\"state\":\"").append(json(state)).append("\",");
        sb.append("\"statusCode\":").append(lastStatusCode).append(",");
        sb.append("\"responseMs\":").append(lastResponseMs).append(",");
        sb.append("\"errorType\":\"").append(json(lastErrorType)).append("\",");
        sb.append("\"detail\":\"").append(json(lastDetail)).append("\",");
        sb.append("\"consecutiveFailures\":").append(consecutiveFailures).append(",");
        sb.append("\"totalChecks\":").append(totalChecks).append(",");
        sb.append("\"totalFailures\":").append(totalFailures).append(",");
        sb.append("\"alerting\":").append(alerting).append(",");
        sb.append("\"checkedAt\":\"").append(json(lastCheckedAt)).append("\",");
        sb.append("\"latencies\":[");
        for (int i = 0; i < recentLatencies.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(recentLatencies.get(i));
        }
        sb.append("]}");
        return sb.toString();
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

    public static String json(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n")
                    .replace("\r", "\\r");
    }
}