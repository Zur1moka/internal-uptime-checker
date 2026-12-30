import java.io.File;
import java.nio.file.Files;

public class UptimeTests {
    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) throws Exception {
        testInvalidUrl();
        testDnsError();
        testStateMachineAndRecovery();
        testMock200And500();
        testCsvExport();

        System.out.println("========================================");
        System.out.println("KẾT QUẢ KIỂM THỬ TỰ ĐỘNG: " + passed + " PASS, " + failed + " FAIL");
        System.out.println("========================================");
        if (failed > 0) System.exit(1);
    }

    private static void assertTrue(String name, boolean cond) {
        if (cond) {
            passed++;
            System.out.println("[PASS] " + name);
        } else {
            failed++;
            System.out.println("[FAIL] " + name);
        }
    }

    private static void testInvalidUrl() {
        CheckResult r = WebsiteChecker.check("ftp://abc", 1000);
        assertTrue("URL sai protocol tra INVALID_URL",
                !r.up && "INVALID_URL".equals(r.errorType));
    }

    private static void testDnsError() {
        CheckResult r = WebsiteChecker.check("http://ten-mien-khong-ton-tai-xyz.local", 1000);
        assertTrue("Ten mien khong ton tai tra DNS_ERROR",
                !r.up && "DNS_ERROR".equals(r.errorType));
    }

    private static void testStateMachineAndRecovery() {
        SiteMonitor sm = new SiteMonitor("t1", "Test", "http://127.0.0.1:8081/intranet");
        int threshold = 3;
        CheckResult fail = new CheckResult(false, -1, 10, "TIMEOUT", "timeout", "2026-01-01 10:00:00");
        CheckResult ok = new CheckResult(true, 200, 15, "NONE", "OK", "2026-01-01 10:00:05");

        sm.applyResult(fail, threshold);
        assertTrue("Lan loi 1 -> DOWN", "DOWN".equals(sm.state) && sm.consecutiveFailures == 1);
        sm.applyResult(fail, threshold);
        assertTrue("Lan loi 2 -> DOWN", "DOWN".equals(sm.state) && sm.consecutiveFailures == 2);
        sm.applyResult(fail, threshold);
        assertTrue("Lan loi 3 -> CANH BAO", "CANH BAO".equals(sm.state) && sm.alerting);

        boolean recovered = sm.applyResult(ok, threshold);
        assertTrue("Thanh cong tro lai -> UP + recovered=true",
                recovered && "UP".equals(sm.state) && !sm.alerting && sm.consecutiveFailures == 0);
    }

    private static void testMock200And500() throws Exception {
        MockInternalServers mock = new MockInternalServers();
        mock.toggleIntranet();
        mock.toggleHr500();
        try {
            CheckResult r200 = WebsiteChecker.check("http://127.0.0.1:8081/intranet", 2000);
            assertTrue("Mock 8081 tra 200 UP", r200.up && r200.statusCode == 200);

            CheckResult r500 = WebsiteChecker.check("http://127.0.0.1:8082/hr", 2000);
            assertTrue("Mock 8082 tra 500 HTTP_5XX", !r500.up && r500.statusCode == 500
                    && "HTTP_5XX".equals(r500.errorType));
        } finally {
            mock.stopAll();
        }
    }

    private static void testCsvExport() throws Exception {
        File f = Files.createTempFile("uptime_test", ".csv").toFile();
        f.delete();
        SiteMonitor sm = new SiteMonitor("t2", "CSV Test", "http://test");
        CheckResult r = new CheckResult(true, 200, 25, "NONE", "OK, \"quoted\"", "2026-01-01 10:00:00");
        sm.applyResult(r, 3);
        SiteMonitor.appendHistoryCsv(f, sm, r);
        String content = Files.readString(f.toPath());
        assertTrue("CSV co header va escape dau ngoac kep",
                content.contains("ThoiGian,TenWeb") && content.contains("\"OK, \"\"quoted\"\"\""));
        f.delete();
    }
}