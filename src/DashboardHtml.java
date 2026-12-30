public class DashboardHtml {
    public static String render() {
        return """
<!DOCTYPE html>
<html lang="vi">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Internal Website Uptime Checker - Dashboard</title>
<style>
  :root {
    --sidebar-bg: #0f2537;
    --sidebar-hover: #1a3852;
    --primary: #0b74b8;
    --bg-main: #f4f7fa;
    --card-bg: #ffffff;
    --text: #1e293b;
    --muted: #64748b;
    --up: #16a34a;
    --down: #d97706;
    --alert: #dc2626;
  }
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body { font-family: 'Segoe UI', Tahoma, sans-serif; background: var(--bg-main); color: var(--text); display: flex; min-height: 100vh; }
  .sidebar { width: 290px; background: var(--sidebar-bg); color: #e2e8f0; padding: 18px; display: flex; flex-direction: column; gap: 14px; }
  .sidebar h2 { font-size: 16px; color: #fff; border-bottom: 1px solid #1e3a52; padding-bottom: 10px; }
  .sidebar label { font-size: 13px; color: #cbd5e1; display: block; margin-bottom: 4px; }
  .sidebar input, .sidebar select { width: 100%; padding: 7px 8px; border-radius: 6px; border: 1px solid #2b4a63; background: #163247; color: #fff; font-size: 13px; }
  .sidebar button { width: 100%; padding: 9px; border: none; border-radius: 6px; background: var(--primary); color: #fff; font-weight: 600; cursor: pointer; font-size: 13px; }
  .sidebar button:hover { background: #09639d; }
  .sidebar button.secondary { background: #1a3852; border: 1px solid #2b4a63; }
  .sidebar button.secondary:hover { background: var(--sidebar-hover); }
  .sidebar .mock-btn { background: #1a3852; margin-bottom: 6px; text-align: left; }
  .sidebar .mock-btn.active { background: #15803d; }
  .main { flex: 1; padding: 20px; display: flex; flex-direction: column; gap: 16px; overflow-x: auto; }
  .topbar { display: flex; justify-content: space-between; align-items: center; }
  .topbar h1 { font-size: 20px; }
  .status-pill { padding: 5px 12px; border-radius: 999px; font-size: 12px; font-weight: 600; background: #e2e8f0; color: #334155; }
  .status-pill.online { background: #dcfce7; color: #166534; }
  .cards { display: grid; grid-template-columns: repeat(5, 1fr); gap: 12px; }
  .card { background: var(--card-bg); padding: 14px; border-radius: 10px; box-shadow: 0 1px 4px rgba(15,37,55,.08); }
  .card .label { font-size: 12px; color: var(--muted); }
  .card .value { font-size: 24px; font-weight: 700; margin-top: 4px; }
  .section { background: var(--card-bg); border-radius: 10px; padding: 14px; box-shadow: 0 1px 4px rgba(15,37,55,.08); }
  .section h3 { font-size: 15px; margin-bottom: 10px; color: #0f2537; }
  table { width: 100%; border-collapse: collapse; font-size: 13px; }
  th, td { padding: 9px 8px; border-bottom: 1px solid #e2e8f0; text-align: left; }
  th { background: #f1f5f9; font-weight: 600; color: #475569; }
  tr.row-up { background: #f0fdf4; }
  tr.row-down { background: #fffbeb; }
  tr.row-alert { background: #fef2f2; }
  .badge { padding: 3px 8px; border-radius: 999px; font-size: 11px; font-weight: 700; display: inline-block; }
  .badge.UP { background: #dcfce7; color: #166534; }
  .badge.DOWN { background: #fef3c7; color: #92400e; }
  .badge.ALERT { background: #fee2e2; color: #991b1b; }
  .badge.WAIT { background: #e2e8f0; color: #475569; }
  .log-box { max-height: 220px; overflow-y: auto; background: #0f172a; color: #e2e8f0; border-radius: 8px; padding: 10px; font-family: Consolas, monospace; font-size: 12px; line-height: 1.5; }
  .del-btn { background: #fee2e2; color: #991b1b; border: none; padding: 4px 8px; border-radius: 5px; cursor: pointer; font-size: 12px; }
  .del-btn:hover { background: #fecaca; }
  .row-flex { display: flex; gap: 8px; }
  .row-flex > div { flex: 1; }
</style>
</head>
<body>
<div class="sidebar">
  <h2>⚙ Uptime Checker</h2>

  <div>
    <label>Thêm website nội bộ</label>
    <input id="inpName" placeholder="Tên website (VD: HR)">
    <div style="height:6px"></div>
    <input id="inpUrl" placeholder="http://127.0.0.1:8081/intranet">
    <div style="height:6px"></div>
    <button onclick="addSite()">+ Thêm URL</button>
  </div>

  <div>
    <label>Cấu hình giám sát</label>
    <div class="row-flex">
      <div>
        <label>Chu kỳ (giây)</label>
        <input id="inpInterval" type="number" min="2" max="300" value="5">
      </div>
      <div>
        <label>Ngưỡng lỗi</label>
        <input id="inpThreshold" type="number" min="1" max="20" value="3">
      </div>
    </div>
    <div style="height:6px"></div>
    <button class="secondary" onclick="saveConfig()">Lưu cấu hình</button>
  </div>

  <div>
    <label>Điều khiển</label>
    <button id="btnMonitor" onclick="toggleMonitor()">⏸ Dừng giám sát</button>
    <div style="height:6px"></div>
    <button class="secondary" onclick="checkNow()">🔍 Kiểm tra ngay</button>
  </div>

  <div>
    <label>Mock Internal Servers</label>
    <button id="btnMock8081" class="mock-btn" onclick="toggleMock(8081)">Cổng 8081 (200 OK)</button>
    <button id="btnMock8082" class="mock-btn" onclick="toggleMock(8082)">Cổng 8082 (500 Error)</button>
    <button id="btnMock8083" class="mock-btn" onclick="toggleMock(8083)">Cổng 8083 (Timeout)</button>
  </div>
</div>

<div class="main">
  <div class="topbar">
    <h1>Hệ thống kiểm tra trạng thái website nội bộ</h1>
    <span id="connStatus" class="status-pill">Đang kết nối...</span>
  </div>

  <div class="cards">
    <div class="card"><div class="label">Tổng website</div><div class="value" id="sumTotal">0</div></div>
    <div class="card"><div class="label">UP</div><div class="value" style="color:var(--up)" id="sumUp">0</div></div>
    <div class="card"><div class="label">DOWN</div><div class="value" style="color:var(--down)" id="sumDown">0</div></div>
    <div class="card"><div class="label">CẢNH BÁO</div><div class="value" style="color:var(--alert)" id="sumAlert">0</div></div>
    <div class="card"><div class="label">Phản hồi TB (ms)</div><div class="value" id="sumAvg">0</div></div>
  </div>

  <div class="section">
    <h3>Bảng trạng thái website — <a href="/api/history">Tải lịch sử (CSV)</a></h3>
    <table>
      <thead>
        <tr>
          <th>Tên website</th>
          <th>URL</th>
          <th>Trạng thái</th>
          <th>HTTP</th>
          <th>Phản hồi (ms)</th>
          <th>Biểu đồ</th>
          <th>Loại lỗi</th>
          <th>Lỗi liên tiếp</th>
          <th>Cập nhật lúc</th>
          <th></th>
        </tr>
      </thead>
      <tbody id="siteTableBody"></tbody>
    </table>
  </div>

  <div class="section">
    <h3>Cảnh báo &amp; Nhật ký hệ thống (Realtime WebSocket)</h3>
    <div id="logBox" class="log-box"></div>
  </div>
</div>

<script>
let ws = null;
let currentMonitoring = true;

function connectWebSocket() {
  const proto = location.protocol === 'https:' ? 'wss://' : 'ws://';
  ws = new WebSocket(proto + location.hostname + ':9091');
  ws.onopen = () => setConn(true);
  ws.onclose = () => { setConn(false); setTimeout(connectWebSocket, 2000); };
  ws.onerror = () => setConn(false);
  ws.onmessage = (ev) => {
    try {
      const msg = JSON.parse(ev.data);
      if (msg.type === 'state') applyState(msg.data);
      else if (msg.type === 'log') appendLog(msg.line);
    } catch (e) {}
  };
}

function setConn(ok) {
  const el = document.getElementById('connStatus');
  if (ok) { el.textContent = 'WebSocket: Đã kết nối'; el.className = 'status-pill online'; }
  else { el.textContent = 'WebSocket: Mất kết nối - Đang thử lại...'; el.className = 'status-pill'; }
}

function applyState(st) {
  if (!st) return;
  currentMonitoring = st.monitoring;
  document.getElementById('btnMonitor').textContent = st.monitoring ? '⏸ Dừng giám sát' : '▶ Bắt đầu giám sát';
  document.getElementById('inpInterval').value = st.intervalSec;
  document.getElementById('inpThreshold').value = st.threshold;

  setMockBtn(8081, st.mock8081);
  setMockBtn(8082, st.mock8082);
  setMockBtn(8083, st.mock8083);

  const sites = st.sites || [];
  let up = 0, down = 0, alert = 0, sumMs = 0, countMs = 0;
  const tbody = document.getElementById('siteTableBody');
  tbody.innerHTML = '';

  sites.forEach(s => {
    if (s.state === 'UP') up++;
    else if (s.state === 'DOWN') down++;
    else if (s.state === 'CANH BAO') alert++;
    if (s.responseMs > 0) { sumMs += s.responseMs; countMs++; }

    const tr = document.createElement('tr');
    tr.className = s.state === 'UP' ? 'row-up' : (s.state === 'CANH BAO' ? 'row-alert' : (s.state === 'DOWN' ? 'row-down' : ''));
    const badgeClass = s.state === 'UP' ? 'UP' : (s.state === 'CANH BAO' ? 'ALERT' : (s.state === 'DOWN' ? 'DOWN' : 'WAIT'));
    const badgeText = s.state === 'CANH BAO' ? 'CẢNH BÁO' : s.state;
    tr.innerHTML = `
      <td><b>${esc(s.name)}</b></td>
      <td>${esc(s.url)}</td>
      <td><span class="badge ${badgeClass}">${badgeText}</span></td>
      <td>${s.statusCode > 0 ? s.statusCode : '-'}</td>
      <td>${s.responseMs}</td>
      <td>${spark(s.latencies)}</td>
      <td>${esc(s.errorType)}</td>
      <td>${s.consecutiveFailures}</td>
      <td>${esc(s.checkedAt)}</td>
      <td><button class="del-btn" onclick="removeSite('${s.id}')">Xóa</button></td>
    `;
    tbody.appendChild(tr);
  });

  document.getElementById('sumTotal').textContent = sites.length;
  document.getElementById('sumUp').textContent = up;
  document.getElementById('sumDown').textContent = down;
  document.getElementById('sumAlert').textContent = alert;
  document.getElementById('sumAvg').textContent = countMs ? Math.round(sumMs / countMs) : 0;

  const logBox = document.getElementById('logBox');
  logBox.innerHTML = (st.logs || []).map(l => `<div>${esc(l)}</div>`).join('');
  logBox.scrollTop = logBox.scrollHeight;
}

function spark(a) {
  if (!a || a.length < 2) return '-';
  const max = Math.max(...a, 1);
  const pts = a.map((v, i) => (i * 90 / (a.length - 1)) + ',' + (22 - v * 20 / max)).join(' ');
  return `<svg width="90" height="24"><polyline fill="none" stroke="#0b74b8" stroke-width="1.5" points="${pts}"/></svg>`;
}

function setMockBtn(port, active) {
  const btn = document.getElementById('btnMock' + port);
  if (!btn) return;
  if (active) btn.classList.add('active');
  else btn.classList.remove('active');
}

function appendLog(line) {
  const box = document.getElementById('logBox');
  const div = document.createElement('div');
  div.textContent = line;
  box.appendChild(div);
  box.scrollTop = box.scrollHeight;
}

function esc(s) {
  return String(s == null ? '' : s)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

async function apiPost(path) {
  await fetch(path, { method: 'POST' });
}

function addSite() {
  const name = document.getElementById('inpName').value.trim();
  const url = document.getElementById('inpUrl').value.trim();
  if (!url) { alert('Vui lòng nhập URL'); return; }
  apiPost('/api/sites?name=' + encodeURIComponent(name) + '&url=' + encodeURIComponent(url));
  document.getElementById('inpName').value = '';
  document.getElementById('inpUrl').value = '';
}

function removeSite(id) {
  fetch('/api/sites?id=' + encodeURIComponent(id), { method: 'DELETE' });
}

function saveConfig() {
  const i = document.getElementById('inpInterval').value;
  const t = document.getElementById('inpThreshold').value;
  apiPost('/api/config?intervalSec=' + i + '&threshold=' + t);
}

function toggleMonitor() {
  apiPost(currentMonitoring ? '/api/monitor/stop' : '/api/monitor/start');
}

function checkNow() { apiPost('/api/check-now'); }

function toggleMock(port) { apiPost('/api/mock/' + port); }

connectWebSocket();
fetch('/api/status').then(r => r.json()).then(st => applyState(st)).catch(() => {});
setInterval(() => {
  if (!ws || ws.readyState !== 1) {
    fetch('/api/status').then(r => r.json()).then(st => applyState(st)).catch(() => {});
  }
}, 3000);
</script>
</body>
</html>
""";
    }
}