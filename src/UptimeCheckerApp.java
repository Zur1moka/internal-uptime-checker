import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.FlowLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

public class UptimeCheckerApp extends JFrame {
    private static final String BASE_URL = "http://127.0.0.1:" + UptimeServer.HTTP_PORT;
    private static final String[] COLUMNS = {
        "Ten website", "URL", "Trang thai", "HTTP", "Phan hoi (ms)",
        "Loai loi", "Loi lien tiep", "Cap nhat luc"
    };

    private final DefaultTableModel tableModel = new DefaultTableModel(COLUMNS, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(tableModel);
    private final JTextArea logArea = new JTextArea(8, 80);
    private final JTextField txtName = new JTextField(12);
    private final JTextField txtUrl = new JTextField(24);
    private final JSpinner spInterval = new JSpinner(new SpinnerNumberModel(5, 2, 300, 1));
    private final JSpinner spThreshold = new JSpinner(new SpinnerNumberModel(3, 1, 20, 1));
    private final JButton btnStartStop = new JButton("Bat dau giam sat");
    private final JButton btnMock8081 = new JButton("Bat web noi bo 8081 (200 OK)");
    private final JButton btnMock8082 = new JButton("Bat web noi bo 8082 (500 Error)");
    private final JButton btnMock8083 = new JButton("Bat web noi bo 8083 (Timeout)");
    private final JButton btnWebDashboard = new JButton("Mo Web Dashboard");

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    private Timer pollTimer;
    private final java.util.Set<String> alertingUrls = new java.util.HashSet<>();

    public UptimeCheckerApp() {
        setTitle("Internal Website Uptime Checker - Desktop Client (REST/WS Server :9090)");
        setSize(1120, 640);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        ensureServerRunning();
        buildUi();
        startPolling();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                if (pollTimer != null) pollTimer.stop();
            }
        });
    }

    private void ensureServerRunning() {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(BASE_URL + "/api/health"))
                    .timeout(Duration.ofMillis(800))
                    .GET()
                    .build();
            http.send(req, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            new Thread(() -> {
                try {
                    UptimeServer.getInstance().start();
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this,
                            "Khong khoi dong duoc server: " + ex.getMessage()));
                }
            }).start();
        }
    }

    private void buildUi() {
        JPanel topPanel = new JPanel(new BorderLayout(6, 6));
        topPanel.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 8));

        JPanel addPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        addPanel.add(new JLabel("Ten:"));
        addPanel.add(txtName);
        addPanel.add(new JLabel("URL:"));
        addPanel.add(txtUrl);
        JButton btnAdd = new JButton("Them URL");
        JButton btnRemove = new JButton("Xoa dong chon");
        addPanel.add(btnAdd);
        addPanel.add(btnRemove);

        JPanel controlPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        controlPanel.add(new JLabel("Chu ky (giay):"));
        controlPanel.add(spInterval);
        controlPanel.add(new JLabel("Canh bao sau (lan loi):"));
        controlPanel.add(spThreshold);
        JButton btnCheckNow = new JButton("Kiem tra ngay");
        JButton btnSaveConfig = new JButton("Luu cau hinh");
        controlPanel.add(btnStartStop);
        controlPanel.add(btnCheckNow);
        controlPanel.add(btnSaveConfig);
        controlPanel.add(btnMock8081);
        controlPanel.add(btnMock8082);
        controlPanel.add(btnMock8083);
        controlPanel.add(btnWebDashboard);

        topPanel.add(addPanel, BorderLayout.NORTH);
        topPanel.add(controlPanel, BorderLayout.SOUTH);
        add(topPanel, BorderLayout.NORTH);

        table.setRowHeight(24);
        table.setDefaultRenderer(Object.class, new StatusRowRenderer());
        logArea.setEditable(false);

        JScrollPane tableScroll = new JScrollPane(table);
        tableScroll.setBorder(BorderFactory.createTitledBorder("Bang trang thai website noi bo (du lieu tu Server REST)"));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder("Canh bao & nhat ky (lich su luu tai uptime_history.csv)"));

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableScroll, logScroll);
        split.setResizeWeight(0.68);
        add(split, BorderLayout.CENTER);

        btnAdd.addActionListener(e -> addSiteFromInput());
        btnRemove.addActionListener(e -> removeSelectedSite());
        btnCheckNow.addActionListener(e -> postAsync("/api/check-now"));
        btnStartStop.setActionCommand("/api/monitor/start");
        btnStartStop.addActionListener(e -> postAsync(e.getActionCommand()));
        btnSaveConfig.addActionListener(e -> saveConfig());
        btnMock8081.addActionListener(e -> postAsync("/api/mock/8081"));
        btnMock8082.addActionListener(e -> postAsync("/api/mock/8082"));
        btnMock8083.addActionListener(e -> postAsync("/api/mock/8083"));
        btnWebDashboard.addActionListener(e -> openWebDashboard());
    }

    private void startPolling() {
        pollTimer = new Timer(1200, e -> pollStatusAsync());
        pollTimer.start();
        pollStatusAsync();
    }

    private void pollStatusAsync() {
        new Thread(() -> {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(BASE_URL + "/api/status"))
                        .timeout(Duration.ofSeconds(2))
                        .GET()
                        .build();
                HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() == 200) {
                    SwingUtilities.invokeLater(() -> applyStatusJson(res.body()));
                }
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void applyStatusJson(String json) {
        // Simple lightweight parse using known fields from server
        boolean mon = json.contains("\"monitoring\":true");
        btnStartStop.setText(mon ? "Dung giam sat" : "Bat dau giam sat");
        btnStartStop.setActionCommand(mon ? "/api/monitor/stop" : "/api/monitor/start");

        updateMockButton(btnMock8081, "8081 (200 OK)", json.contains("\"mock8081\":true"));
        updateMockButton(btnMock8082, "8082 (500 Error)", json.contains("\"mock8082\":true"));
        updateMockButton(btnMock8083, "8083 (Timeout)", json.contains("\"mock8083\":true"));

        java.util.List<String> newAlerts = new java.util.ArrayList<>();
        tableModel.setRowCount(0);
        int idx = json.indexOf("\"sites\":[");
        int logsIdx = json.indexOf("],\"logs\":[");
        if (idx >= 0 && logsIdx > idx) {
            String sitesPart = json.substring(idx + 9, logsIdx);
            for (String obj : splitJsonArray(sitesPart)) {
                String name = extract(obj, "name");
                String url = extract(obj, "url");
                String state = extract(obj, "state");
                int code = extractInt(obj, "statusCode");
                long ms = extractLong(obj, "responseMs");
                String err = extract(obj, "errorType");
                int fails = extractInt(obj, "consecutiveFailures");
                String checked = extract(obj, "checkedAt");
                if (!"CANH BAO".equals(state)) alertingUrls.remove(url);
                else if (alertingUrls.add(url)) newAlerts.add(name + " (" + url + ")");
                tableModel.addRow(new Object[]{
                        name, url, state,
                        code > 0 ? code : "-",
                        ms, err, fails, checked
                });
            }
        }

        int logStart = json.indexOf("\"logs\":[");
        if (logStart >= 0) {
            String logsPart = json.substring(logStart + 8);
            StringBuilder sb = new StringBuilder();
            for (String l : splitJsonArray(logsPart)) {
                sb.append(l).append("\n");
            }
            logArea.setText(sb.toString());
            logArea.setCaretPosition(logArea.getDocument().getLength());
        }

        if (!newAlerts.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Website loi lien tiep:\n" + String.join("\n", newAlerts),
                    "CANH BAO", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void updateMockButton(JButton btn, String label, boolean active) {
        btn.setText((active ? "Tat " : "Bat ") + label);
    }

    private java.util.List<String> splitJsonArray(String arr) {
        java.util.List<String> list = new java.util.ArrayList<>();
        boolean inStr = false, esc = false;
        int depth = 0, start = -1, strStart = -1;
        for (int i = 0; i < arr.length(); i++) {
            char c = arr.charAt(i);
            if (esc) { esc = false; continue; }
            if (c == '\\' && inStr) { esc = true; continue; }
            if (c == '"') {
                inStr = !inStr;
                if (depth == 0) {
                    if (inStr) strStart = i;
                    else list.add(arr.substring(strStart + 1, i).replace("\\\"", "\"").replace("\\\\", "\\"));
                }
                continue;
            }
            if (!inStr) {
                if (c == '{') { if (depth == 0) start = i; depth++; }
                else if (c == '}') {
                    depth--;
                    if (depth == 0 && start >= 0) {
                        list.add(arr.substring(start, i + 1));
                        start = -1;
                    }
                } else if (c == ']' && depth == 0) {
                    break;
                }
            }
        }
        return list;
    }

    private String extract(String obj, String key) {
        String pat = "\"" + key + "\":\"";
        int i = obj.indexOf(pat);
        if (i < 0) return "-";
        int start = i + pat.length();
        StringBuilder sb = new StringBuilder();
        boolean esc = false;
        for (int j = start; j < obj.length(); j++) {
            char c = obj.charAt(j);
            if (esc) { sb.append(c); esc = false; }
            else if (c == '\\') esc = true;
            else if (c == '"') break;
            else sb.append(c);
        }
        return sb.toString();
    }

    private int extractInt(String obj, String key) {
        String pat = "\"" + key + "\":";
        int i = obj.indexOf(pat);
        if (i < 0) return 0;
        int start = i + pat.length();
        int end = start;
        while (end < obj.length() && (obj.charAt(end) == '-' || Character.isDigit(obj.charAt(end)))) end++;
        try { return Integer.parseInt(obj.substring(start, end)); } catch (Exception e) { return 0; }
    }

    private long extractLong(String obj, String key) {
        String pat = "\"" + key + "\":";
        int i = obj.indexOf(pat);
        if (i < 0) return 0;
        int start = i + pat.length();
        int end = start;
        while (end < obj.length() && (obj.charAt(end) == '-' || Character.isDigit(obj.charAt(end)))) end++;
        try { return Long.parseLong(obj.substring(start, end)); } catch (Exception e) { return 0; }
    }

    private void addSiteFromInput() {
        String name = txtName.getText().trim();
        String url = txtUrl.getText().trim();
        if (url.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui long nhap URL.");
            return;
        }
        try {
            String encodedUrl = java.net.URLEncoder.encode(url, java.nio.charset.StandardCharsets.UTF_8);
            String encodedName = java.net.URLEncoder.encode(name, java.nio.charset.StandardCharsets.UTF_8);
            postAsync("/api/sites?name=" + encodedName + "&url=" + encodedUrl);
            txtName.setText("");
            txtUrl.setText("");
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Loi: " + ex.getMessage());
        }
    }

    private void removeSelectedSite() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        String id = extract(tableModel.getValueAt(row, 1).toString(), "id");
        // Find id from current status by matching URL
        String url = String.valueOf(tableModel.getValueAt(row, 1));
        new Thread(() -> {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(BASE_URL + "/api/status")).GET().build();
                HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
                String json = res.body();
                int pos = json.indexOf("\"url\":\"" + url + "\"");
                if (pos > 0) {
                    int idPos = json.lastIndexOf("\"id\":\"", pos);
                    if (idPos > 0) {
                        int start = idPos + 6;
                        int end = json.indexOf('"', start);
                        String siteId = json.substring(start, end);
                        HttpRequest del = HttpRequest.newBuilder(
                                URI.create(BASE_URL + "/api/sites?id=" + siteId))
                                .DELETE().build();
                        http.send(del, HttpResponse.BodyHandlers.ofString());
                    }
                }
            } catch (Exception ignored) {}
        }).start();
    }

    private void saveConfig() {
        int interval = (Integer) spInterval.getValue();
        int threshold = (Integer) spThreshold.getValue();
        postAsync("/api/config?intervalSec=" + interval + "&threshold=" + threshold);
    }

    private void postAsync(String path) {
        new Thread(() -> {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(BASE_URL + path))
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build();
                http.send(req, HttpResponse.BodyHandlers.ofString());
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void openWebDashboard() {
        try {
            Desktop.getDesktop().browse(URI.create("http://localhost:" + UptimeServer.HTTP_PORT));
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Khong mo duoc trinh duyet: " + e.getMessage());
        }
    }

    private static class StatusRowRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected,
                boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(
                    table, value, isSelected, hasFocus, row, column);
            if (!isSelected) {
                String state = String.valueOf(table.getValueAt(row, 2));
                if ("UP".equals(state)) {
                    c.setBackground(new Color(214, 245, 214));
                } else if ("DOWN".equals(state)) {
                    c.setBackground(new Color(255, 242, 204));
                } else if ("CANH BAO".equals(state)) {
                    c.setBackground(new Color(255, 204, 204));
                } else {
                    c.setBackground(Color.WHITE);
                }
            }
            return c;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new UptimeCheckerApp().setVisible(true));
    }
}