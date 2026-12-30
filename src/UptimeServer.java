import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class UptimeServer {
    public static final int HTTP_PORT = 9090;
    public static final int WS_PORT = 9091;

    private static UptimeServer instance;

    private final List<SiteMonitor> sites = new ArrayList<>();
    private final List<String> logs = new ArrayList<>();
    private final Set<Socket> wsClients = ConcurrentHashMap.newKeySet();
    private final File historyFile = new File("uptime_history.csv");
    private final MockInternalServers mockServers = new MockInternalServers();
    private final File sitesFile = new File("sites.txt");
    private final Object checkLock = new Object();
    private final ExecutorService checkPool = Executors.newFixedThreadPool(8, r -> {
        Thread t = new Thread(r, "site-check");
        t.setDaemon(true);
        return t;
    });

    private final AtomicBoolean monitoring = new AtomicBoolean(true);
    private volatile int intervalSec = 5;
    private volatile int alertThreshold = 3;
    private final int timeoutMs = 3000;

    private HttpServer httpServer;
    private ServerSocket wsServerSocket;
    private ThreadPoolExecutor httpPool;
    private ScheduledExecutorService scheduler;
    private volatile boolean running = false;

    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    public static synchronized UptimeServer getInstance() {
        if (instance == null) {
            instance = new UptimeServer();
        }
        return instance;
    }

    public static void main(String[] args) throws Exception {
        UptimeServer server = getInstance();
        server.start();
        System.out.println("==========================================================");
        System.out.println(" Uptime Server đang chạy:");
        System.out.println(" - Web Dashboard : http://localhost:" + HTTP_PORT);
        System.out.println(" - REST API      : http://localhost:" + HTTP_PORT + "/api/status");
        System.out.println(" - WebSocket     : ws://localhost:" + WS_PORT);
        System.out.println("==========================================================");
    }

    public synchronized void start() throws IOException {
        if (running) return;
        running = true;

        seedDefaultSites();

        httpPool = new ThreadPoolExecutor(
                4, 32, 60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(1024),
                r -> {
                    Thread t = new Thread(r);
                    t.setName("http-worker");
                    t.setDaemon(true);
                    return t;
                }
        );

        httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", HTTP_PORT), 0);
        httpServer.setExecutor(httpPool);
        httpServer.createContext("/", this::handleHttp);
        httpServer.start();

        startWebSocketServer();

        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "uptime-scheduler");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleWithFixedDelay(this::checkAllSites, 0, intervalSec, TimeUnit.SECONDS);

        addLog("Server khởi động tại cổng HTTP " + HTTP_PORT + ", WS " + WS_PORT + ".");
    }

    private void seedDefaultSites() {
        if (!sites.isEmpty()) return;
        if (sitesFile.exists()) {
            try {
                for (String line : java.nio.file.Files.readAllLines(sitesFile.toPath(), StandardCharsets.UTF_8)) {
                    String[] p = line.split("\t", 2);
                    if (p.length == 2) sites.add(new SiteMonitor(UUID.randomUUID().toString(), p[0], p[1]));
                }
                return;
            } catch (IOException e) {
                addLog("Không đọc được sites.txt: " + e.getMessage());
            }
        }
        sites.add(new SiteMonitor(UUID.randomUUID().toString(), "Cổng nội bộ (8081)", "http://127.0.0.1:8081/intranet"));
        sites.add(new SiteMonitor(UUID.randomUUID().toString(), "Hệ thống HR (8082)", "http://127.0.0.1:8082/hr"));
        sites.add(new SiteMonitor(UUID.randomUUID().toString(), "Tên miền lỗi DNS", "http://web-khong-ton-tai.local"));
    }

    private void saveSites() {
        synchronized (sites) {
            List<String> lines = new ArrayList<>();
            for (SiteMonitor s : sites) lines.add(s.name + "\t" + s.url);
            try {
                java.nio.file.Files.write(sitesFile.toPath(), lines, StandardCharsets.UTF_8);
            } catch (IOException e) {
                addLog("Không lưu được sites.txt: " + e.getMessage());
            }
        }
    }

    private void startWebSocketServer() throws IOException {
        wsServerSocket = new ServerSocket();
        wsServerSocket.setReuseAddress(true);
        wsServerSocket.bind(new InetSocketAddress("127.0.0.1", WS_PORT));
        Thread wsAcceptThread = new Thread(() -> {
            while (running) {
                try {
                    Socket client = wsServerSocket.accept();
                    handleWsHandshake(client);
                } catch (IOException e) {
                    if (running) {
                        // ignore close
                    }
                }
            }
        }, "ws-accept");
        wsAcceptThread.setDaemon(true);
        wsAcceptThread.start();
    }

    private void handleWsHandshake(Socket client) {
        try {
            BufferedReader in = new BufferedReader(
                    new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
            String key = null;
            String line;
            while ((line = in.readLine()) != null && !line.isEmpty()) {
                if (line.toLowerCase().startsWith("sec-websocket-key:")) {
                    key = line.substring(line.indexOf(':') + 1).trim();
                }
            }
            if (key == null) {
                client.close();
                return;
            }
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11")
                    .getBytes(StandardCharsets.US_ASCII));
            String accept = Base64.getEncoder().encodeToString(digest);

            OutputStream out = client.getOutputStream();
            String response = "HTTP/1.1 101 Switching Protocols\r\n" +
                    "Upgrade: websocket\r\n" +
                    "Connection: Upgrade\r\n" +
                    "Sec-WebSocket-Accept: " + accept + "\r\n\r\n";
            out.write(response.getBytes(StandardCharsets.US_ASCII));
            out.flush();

            wsClients.add(client);
            sendWsText(client, buildStateEventJson());
        } catch (Exception e) {
            try { client.close(); } catch (IOException ignored) {}
        }
    }

    private void sendWsText(Socket client, String text) {
        synchronized (client) {
            try {
                OutputStream out = client.getOutputStream();
                byte[] payload = text.getBytes(StandardCharsets.UTF_8);
                out.write(0x81);
                if (payload.length <= 125) {
                    out.write(payload.length);
                } else if (payload.length <= 65535) {
                    out.write(126);
                    out.write((payload.length >> 8) & 0xFF);
                    out.write(payload.length & 0xFF);
                } else {
                    out.write(127);
                    for (int i = 7; i >= 0; i--) {
                        out.write((int) (((long) payload.length >> (8 * i)) & 0xFF));
                    }
                }
                out.write(payload);
                out.flush();
            } catch (IOException e) {
                wsClients.remove(client);
                try { client.close(); } catch (IOException ignored) {}
            }
        }
    }

    private void broadcastState() {
        if (wsClients.isEmpty()) return;
        String json = buildStateEventJson();
        for (Socket s : wsClients) {
            sendWsText(s, json);
        }
    }

    private String buildStateEventJson() {
        return "{\"type\":\"state\",\"data\":" + buildStatusJson() + "}";
    }

    private void handleHttp(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        Map<String, String> query = parseQuery(ex.getRequestURI().getRawQuery());

        try {
            if ("GET".equals(method) && (path.equals("/") || path.equals("/dashboard"))) {
                sendResponse(ex, 200, "text/html; charset=UTF-8", DashboardHtml.render());
            } else if ("GET".equals(method) && path.equals("/api/health")) {
                sendResponse(ex, 200, "application/json; charset=UTF-8",
                        "{\"status\":\"UP\",\"time\":\"" + LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) + "\"}");
            } else if ("GET".equals(method) && path.equals("/api/status")) {
                sendResponse(ex, 200, "application/json; charset=UTF-8", buildStatusJson());
            } else if ("POST".equals(method) && path.equals("/api/sites")) {
                String name = query.getOrDefault("name", "").replaceAll("[\\t\\r\\n]", " ").trim();
                String url = query.getOrDefault("url", "").replaceAll("[\\t\\r\\n]", " ").trim();
                if (url.isEmpty()) {
                    sendResponse(ex, 400, "application/json; charset=UTF-8", "{\"error\":\"URL rong\"}");
                } else {
                    if (name.isEmpty()) name = url;
                    SiteMonitor sm = new SiteMonitor(UUID.randomUUID().toString(), name, url);
                    synchronized (sites) {
                        sites.add(sm);
                    }
                    saveSites();
                    addLog("Đã thêm website: " + name + " (" + url + ")");
                    broadcastState();
                    sendResponse(ex, 200, "application/json; charset=UTF-8", "{\"ok\":true}");
                }
            } else if ("DELETE".equals(method) && path.equals("/api/sites")) {
                String id = query.get("id");
                boolean removed = false;
                synchronized (sites) {
                    removed = sites.removeIf(s -> s.id.equals(id));
                }
                if (removed) {
                    saveSites();
                    addLog("Đã xóa website id=" + id);
                    broadcastState();
                }
                sendResponse(ex, 200, "application/json; charset=UTF-8", "{\"ok\":" + removed + "}");
            } else if ("GET".equals(method) && path.equals("/api/history")) {
                String csv = historyFile.exists()
                        ? java.nio.file.Files.readString(historyFile.toPath())
                        : "Chua co du lieu";
                ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=uptime_history.csv");
                sendResponse(ex, 200, "text/csv; charset=UTF-8", "\uFEFF" + csv);
            } else if ("POST".equals(method) && path.equals("/api/check-now")) {
                new Thread(this::checkAllSites, "manual-check").start();
                sendResponse(ex, 200, "application/json; charset=UTF-8", "{\"ok\":true}");
            } else if ("POST".equals(method) && path.equals("/api/monitor/start")) {
                startScheduler();
                sendResponse(ex, 200, "application/json; charset=UTF-8", "{\"ok\":true}");
            } else if ("POST".equals(method) && path.equals("/api/monitor/stop")) {
                stopScheduler();
                sendResponse(ex, 200, "application/json; charset=UTF-8", "{\"ok\":true}");
            } else if ("POST".equals(method) && path.equals("/api/config")) {
                try {
                    if (query.containsKey("intervalSec")) {
                        intervalSec = Math.max(2, Math.min(300, Integer.parseInt(query.get("intervalSec"))));
                    }
                    if (query.containsKey("threshold")) {
                        alertThreshold = Math.max(1, Math.min(20, Integer.parseInt(query.get("threshold"))));
                    }
                    if (monitoring.get()) {
                        stopScheduler();
                        startScheduler();
                    }
                    addLog("Cập nhật cấu hình: chu kỳ=" + intervalSec + "s, ngưỡng=" + alertThreshold);
                    broadcastState();
                    sendResponse(ex, 200, "application/json; charset=UTF-8", "{\"ok\":true}");
                } catch (NumberFormatException e) {
                    sendResponse(ex, 400, "application/json; charset=UTF-8", "{\"error\":\"So khong hop le\"}");
                }
            } else if ("POST".equals(method) && path.startsWith("/api/mock/")) {
                String port = path.substring("/api/mock/".length());
                try {
                    boolean state;
                    if ("8081".equals(port)) {
                        state = mockServers.toggleIntranet();
                        addLog(state ? "Bật mock 8081 (200 OK)" : "Tắt mock 8081");
                    } else if ("8082".equals(port)) {
                        state = mockServers.toggleHr500();
                        addLog(state ? "Bật mock 8082 (500 Error)" : "Tắt mock 8082");
                    } else if ("8083".equals(port)) {
                        state = mockServers.toggleSlowTimeout();
                        addLog(state ? "Bật mock 8083 (Slow/Timeout)" : "Tắt mock 8083");
                    } else {
                        sendResponse(ex, 404, "application/json; charset=UTF-8", "{\"error\":\"Port khong ho tro\"}");
                        return;
                    }
                    broadcastState();
                    sendResponse(ex, 200, "application/json; charset=UTF-8", "{\"ok\":true,\"running\":" + state + "}");
                } catch (IOException e) {
                    sendResponse(ex, 500, "application/json; charset=UTF-8",
                            "{\"error\":\"" + SiteMonitor.json(e.getMessage()) + "\"}");
                }
            } else {
                sendResponse(ex, 404, "application/json; charset=UTF-8", "{\"error\":\"Not found\"}");
            }
        } catch (Exception e) {
            sendResponse(ex, 500, "application/json; charset=UTF-8",
                    "{\"error\":\"" + SiteMonitor.json(e.getMessage()) + "\"}");
        }
    }

    private synchronized void startScheduler() {
        if (scheduler != null) scheduler.shutdownNow();
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "uptime-scheduler");
            t.setDaemon(true);
            return t;
        });
        monitoring.set(true);
        scheduler.scheduleWithFixedDelay(this::checkAllSites, 0, intervalSec, TimeUnit.SECONDS);
        addLog("Đã bật giám sát định kỳ mỗi " + intervalSec + " giây.");
        broadcastState();
    }

    private synchronized void stopScheduler() {
        monitoring.set(false);
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
        addLog("Đã dừng giám sát định kỳ.");
        broadcastState();
    }

    public void checkAllSites() {
        List<SiteMonitor> snapshot;
        synchronized (sites) {
            snapshot = new ArrayList<>(sites);
        }
        List<java.util.concurrent.Callable<Void>> tasks = new ArrayList<>();
        for (SiteMonitor site : snapshot) {
            tasks.add(() -> {
                checkSite(site);
                return null;
            });
        }
        synchronized (checkLock) {
            try {
                checkPool.invokeAll(tasks);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        broadcastState();
    }

    private void checkSite(SiteMonitor site) {
        CheckResult result = WebsiteChecker.check(site.url, timeoutMs);
        boolean wasAlerting = site.alerting;
        boolean recovered = site.applyResult(result, alertThreshold);
        SiteMonitor.appendHistoryCsv(historyFile, site, result);

        if (!wasAlerting && site.alerting) {
            addLog("[CẢNH BÁO] " + site.name + " lỗi " + site.consecutiveFailures
                    + " lần liên tiếp - " + result.errorType + ": " + result.detail);
        } else if (recovered) {
            addLog("[PHỤC HỒI] " + site.name + " hoạt động trở lại (HTTP "
                    + result.statusCode + ", " + result.responseTimeMs + " ms).");
        }
    }

    private void addLog(String line) {
        String stamped = "[" + LocalDateTime.now().format(LOG_TIME) + "] " + line;
        synchronized (logs) {
            logs.add(stamped);
            if (logs.size() > 100) logs.remove(0);
        }
        if (!wsClients.isEmpty()) {
            String event = "{\"type\":\"log\",\"line\":\"" + SiteMonitor.json(stamped) + "\"}";
            for (Socket s : wsClients) {
                sendWsText(s, event);
            }
        }
    }

    private String buildStatusJson() {
        List<SiteMonitor> snapshot;
        synchronized (sites) {
            snapshot = new ArrayList<>(sites);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"monitoring\":").append(monitoring.get()).append(",");
        sb.append("\"intervalSec\":").append(intervalSec).append(",");
        sb.append("\"threshold\":").append(alertThreshold).append(",");
        sb.append("\"mock8081\":").append(mockServers.isIntranetRunning()).append(",");
        sb.append("\"mock8082\":").append(mockServers.isHr500Running()).append(",");
        sb.append("\"mock8083\":").append(mockServers.isSlowRunning()).append(",");
        sb.append("\"sites\":[");
        for (int i = 0; i < snapshot.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(snapshot.get(i).toJson());
        }
        sb.append("],\"logs\":[");
        synchronized (logs) {
            for (int i = 0; i < logs.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append("\"").append(SiteMonitor.json(logs.get(i))).append("\"");
            }
        }
        sb.append("]}");
        return sb.toString();
    }

    private void sendResponse(HttpExchange ex, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> map = new HashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) return map;
        for (String pair : rawQuery.split("&")) {
            int idx = pair.indexOf('=');
            try {
                if (idx > 0) {
                    String k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                    String v = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                    map.put(k, v);
                } else {
                    map.put(URLDecoder.decode(pair, StandardCharsets.UTF_8), "");
                }
            } catch (Exception ignored) {
            }
        }
        return map;
    }

    public void stop() {
        running = false;
        stopScheduler();
        if (httpServer != null) httpServer.stop(0);
        if (httpPool != null) httpPool.shutdownNow();
        mockServers.stopAll();
        for (Socket s : wsClients) {
            try { s.close(); } catch (IOException ignored) {}
        }
        wsClients.clear();
        try { if (wsServerSocket != null) wsServerSocket.close(); } catch (IOException ignored) {}
    }
}