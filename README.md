# Internal Website Uptime Checker

Công cụ kiểm tra trạng thái website nội bộ công ty viết bằng Java Swing thuần (JDK 21, không dùng thư viện ngoài).

## Phân công file (mỗi người chỉ sửa đúng file của mình)
- **Người 1 (`feat/network-checker`):**
  - `src/CheckResult.java`
  - `src/WebsiteChecker.java`
  - `src/MockInternalServers.java`
- **Người 2 (`feat/swing-ui`):**
  - `src/SiteMonitor.java`
  - `src/UptimeCheckerApp.java`

## Giao kèo class, thuộc tính và hàm (giữ nguyên tên để merge không lỗi)
- `CheckResult(boolean up, int statusCode, long responseTimeMs, String errorType, String detail, String checkedAt)`
  - Các trường `public final`: `up`, `statusCode`, `responseTimeMs`, `errorType`, `detail`, `checkedAt`.
- `WebsiteChecker.check(String rawUrl, int timeoutMs)` -> trả về `CheckResult`.
- `MockInternalServers`:
  - `boolean toggleIntranet() throws IOException` (bật/tắt `http://127.0.0.1:8081/intranet`, trả về `200`)
  - `boolean toggleHr500() throws IOException` (bật/tắt `http://127.0.0.1:8082/hr`, trả về `500`)
  - `boolean toggleSlowTimeout() throws IOException` (bật/tắt `http://127.0.0.1:8083/slow`, phản hồi chậm 4,5 giây)
  - `void stopAll()`

## Quy trình Git để tránh merge conflict
1. Clone repo: `git clone <URL_REPO>` rồi `cd internal-uptime-checker`.
2. Không commit trực tiếp vào `main`; luôn tạo nhánh đúng tên ở bảng phân công.
3. Chỉ `git add` đúng các file mình phụ trách (không sửa `.gitignore`, `README.md` hay file của người còn lại).
4. Đẩy nhánh lên GitHub và mở Pull Request vào `main`.

## Biên dịch và chạy (JDK 21)
```bash
javac -encoding UTF-8 -d bin src/*.java
java -cp bin UptimeCheckerApp
```

Chạy test: `java -cp bin UptimeTests`

## Server và Web Dashboard
- `src/UptimeServer.java`: REST API + dashboard (`http://localhost:9090`), WebSocket (cổng 9091), chỉ nghe trên `127.0.0.1`.
- `src/DashboardHtml.java`: giao diện web; `src/UptimeTests.java`: kiểm thử.
- Danh sách website lưu ở `sites.txt`, lịch sử ở `uptime_history.csv`.
