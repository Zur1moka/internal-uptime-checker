import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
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
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

public class UptimeCheckerApp extends JFrame {
    private static final String[] COLUMNS = {
        "Ten website", "URL", "Trang thai", "HTTP", "Phan hoi (ms)",
        "Loai loi", "Loi lien tiep", "Cap nhat luc"
    };

    private final List<SiteMonitor> sites = new ArrayList<>();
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

    private final File historyFile = new File("uptime_history.csv");
    private final MockInternalServers mockServers = new MockInternalServers();
    private ScheduledExecutorService scheduler;

    public UptimeCheckerApp() {
        setTitle("Internal Website Uptime Checker - Nhom 2 thanh vien");
        setSize(1080, 620);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        buildUi();
        seedDefaultSites();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                stopMonitoring();
                mockServers.stopAll();
            }
        });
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
        controlPanel.add(btnStartStop);
        controlPanel.add(btnCheckNow);
        controlPanel.add(btnMock8081);
        controlPanel.add(btnMock8082);

        topPanel.add(addPanel, BorderLayout.NORTH);
        topPanel.add(controlPanel, BorderLayout.SOUTH);
        add(topPanel, BorderLayout.NORTH);

        table.setRowHeight(24);
        table.setDefaultRenderer(Object.class, new StatusRowRenderer());
        logArea.setEditable(false);

        JScrollPane tableScroll = new JScrollPane(table);
        tableScroll.setBorder(BorderFactory.createTitledBorder("Bang trang thai website noi bo"));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder(
                "Canh bao & nhat ky (lich su luu tai uptime_history.csv)"));

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableScroll, logScroll);
        split.setResizeWeight(0.68);
        add(split, BorderLayout.CENTER);

        btnAdd.addActionListener(e -> addSiteFromInput());
        btnRemove.addActionListener(e -> removeSelectedSite());
        btnCheckNow.addActionListener(e -> runOneRoundAsync());
        btnStartStop.addActionListener(e -> toggleMonitoring());
        btnMock8081.addActionListener(e -> toggleMock8081());
        btnMock8082.addActionListener(e -> toggleMock8082());
    }

    private void seedDefaultSites() {
        String loopback = "127.0.0" + ".1";
        addSite(new SiteMonitor("Cong noi bo (8081)", "http://" + loopback + ":8081/intranet"));
        addSite(new SiteMonitor("He thong HR (8082)", "http://" + loopback + ":8082/hr"));
        addSite(new SiteMonitor("Ten mien loi DNS", "http://web-khong-ton-tai.local"));
        appendLog("San sang. Bam 'Bat web noi bo 8081' roi 'Bat dau giam sat' de test nhanh.");
    }

    private void addSiteFromInput() {
        String name = txtName.getText().trim();
        String url = txtUrl.getText().trim();
        if (url.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui long nhap URL (bat dau bang http:// hoac https://).");
            return;
        }
        if (name.isEmpty()) {
            name = url;
        }
        addSite(new SiteMonitor(name, url));
        txtName.setText("");
        txtUrl.setText("");
    }

    private void addSite(SiteMonitor site) {
        sites.add(site);
        tableModel.addRow(toRow(site));
    }

    private void removeSelectedSite() {
        int row = table.getSelectedRow();
        if (row >= 0 && row < sites.size()) {
            sites.remove(row);
            tableModel.removeRow(row);
        }
    }

    private void toggleMonitoring() {
        if (scheduler != null) {
            stopMonitoring();
            return;
        }
        int intervalSec = (Integer) spInterval.getValue();
        scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleWithFixedDelay(this::checkAllSites, 0, intervalSec, TimeUnit.SECONDS);
        btnStartStop.setText("Dung giam sat");
        appendLog("Da bat giam sat dinh ky moi " + intervalSec + " giay.");
    }

    private void stopMonitoring() {
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
            btnStartStop.setText("Bat dau giam sat");
            appendLog("Da dung giam sat dinh ky.");
        }
    }

    private void runOneRoundAsync() {
        new Thread(this::checkAllSites).start();
    }

    private void checkAllSites() {
        int threshold = (Integer) spThreshold.getValue();
        List<SiteMonitor> snapshot;
        synchronized (sites) {
            snapshot = new ArrayList<>(sites);
        }

        for (SiteMonitor site : snapshot) {
            CheckResult result = WebsiteChecker.check(site.url, 3000);
            boolean recovered = site.applyResult(result, threshold);
            SiteMonitor.appendHistoryCsv(historyFile, site, result);

            SwingUtilities.invokeLater(() -> {
                refreshTableRow(site);
                if (site.alerting && site.consecutiveFailures >= threshold) {
                    appendLog("[CANH BAO] " + site.name + " (" + site.url + ") loi "
                            + site.consecutiveFailures + " lan lien tiep - "
                            + result.errorType + ": " + result.detail);
                } else if (recovered) {
                    appendLog("[PHUC HOI] " + site.name + " da hoat dong tro lai (HTTP "
                            + result.statusCode + ", " + result.responseTimeMs + " ms).");
                }
            });
        }
    }

    private void refreshTableRow(SiteMonitor site) {
        int idx = sites.indexOf(site);
        if (idx < 0) {
            return;
        }
        Object[] row = toRow(site);
        for (int col = 0; col < row.length; col++) {
            tableModel.setValueAt(row[col], idx, col);
        }
    }

    private Object[] toRow(SiteMonitor s) {
        String codeText = s.lastStatusCode > 0 ? String.valueOf(s.lastStatusCode) : "-";
        return new Object[] {
            s.name, s.url, s.state, codeText, s.lastResponseMs,
            s.lastErrorType, s.consecutiveFailures, s.lastCheckedAt
        };
    }

    private void toggleMock8081() {
        try {
            boolean running = mockServers.toggleIntranet();
            btnMock8081.setText(running ? "Tat web noi bo 8081" : "Bat web noi bo 8081 (200 OK)");
            appendLog(running ? "Da bat web gia lap cong 8081 (200 OK)."
                              : "Da tat web gia lap 8081.");
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Khong mo duoc cong 8081: " + ex.getMessage());
        }
    }

    private void toggleMock8082() {
        try {
            boolean running = mockServers.toggleHr500();
            btnMock8082.setText(running ? "Tat web noi bo 8082" : "Bat web noi bo 8082 (500 Error)");
            appendLog(running ? "Da bat web gia lap cong 8082 (500 Error)."
                              : "Da tat web gia lap 8082.");
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Khong mo duoc cong 8082: " + ex.getMessage());
        }
    }

    private void appendLog(String line) {
        logArea.append(line + "\n");
logArea.setCaretPosition(logArea.getDocument().getLength());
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