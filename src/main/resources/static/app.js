const state = { page: "dashboard", services: [], staff: [], appointments: [], customers: [], chat: [], payroll: [], payrollRange: null, branches: [], branch: null };
let liveUpdates;
let currentUser;
const branchStorageKey = "nail-system-branch";
const $ = (selector, root = document) => root.querySelector(selector);
const content = $("#content");
const modal = $("#modal");
const modalContent = $("#modal-content");
const currency = value => new Intl.NumberFormat(window.NailI18n.locale === "en" ? "en-US" : "vi-VN", { style: "currency", currency: "USD", minimumFractionDigits: 2, maximumFractionDigits: 2 }).format(Number(value || 0));
const esc = value => String(value ?? "").replace(/[&<>"']/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);
const today = () => {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`;
};
const formatTime = value => value ? /^\d{2}:\d{2}/.test(value) && !value.includes("T")
  ? value.slice(0, 5) : new Date(value).toLocaleTimeString(window.NailI18n.locale === "en" ? "en-US" : "vi-VN", { hour: "2-digit", minute: "2-digit" }) : "—";
const formatDate = value => value ? new Date(value).toLocaleDateString(window.NailI18n.locale === "en" ? "en-US" : "vi-VN", { day: "2-digit", month: "short" }) : "—";
const statusLabel = { BOOKED: "Đã đặt", WAITING: "Đang chờ", IN_SERVICE: "Đang làm", COMPLETED: "Hoàn thành", NO_SHOW: "No-show", CANCELLED: "Đã hủy" };
const api = async (path, options = {}) => {
  const headers = { ...(options.body instanceof FormData ? {} : { "Content-Type": "application/json" }), ...options.headers };
  const method = (options.method || "GET").toUpperCase();
  if (!path.startsWith("/auth/") && !path.startsWith("/branches")) {
    const branchId = localStorage.getItem(branchStorageKey);
    if (branchId) headers["X-Branch-Id"] = branchId;
  }
  const csrfToken = document.cookie.split("; ").find(cookie => cookie.startsWith("XSRF-TOKEN="))?.slice("XSRF-TOKEN=".length);
  if (!["GET", "HEAD", "OPTIONS"].includes(method) && csrfToken) headers["X-XSRF-TOKEN"] = decodeURIComponent(csrfToken);
  const response = await fetch(`/api${path}`, { ...options, headers });
  if (!response.ok) {
    let message = `${window.NailI18n.t("Yêu cầu thất bại")} (${response.status})`;
    try { const body = await response.json(); message = body.detail || body.message || message; } catch { /* use HTTP status */ }
    if (response.status === 401 && !path.startsWith("/auth/") && !path.startsWith("/public/")) {
      currentUser = null;
      showLogin();
    }
    throw new Error(message);
  }
  return response.status === 204 ? null : response.json();
};
async function loadBranches() {
  state.branches = await api("/branches");
  const storedId = localStorage.getItem(branchStorageKey);
  state.branch = state.branches.find(branch => branch.id === storedId)
    || state.branches.find(branch => branch.primary)
    || state.branches[0]
    || null;
  if (!state.branch) throw new Error(window.NailI18n.t("Không tìm thấy chi nhánh đang hoạt động"));
  localStorage.setItem(branchStorageKey, state.branch.id);
  updateBranchSelector();
}
function updateBranchSelector() {
  const selector = $("#branch-select");
  if (!selector || !state.branch) return;
  selector.innerHTML = state.branches.map(branch =>
    `<option value="${esc(branch.id)}">${esc(branch.name)}</option>`).join("");
  selector.value = state.branch.id;
  selector.disabled = state.branches.length < 2;
  $("#branch-crumb").textContent = state.branch.name;
  const color = /^#[0-9a-f]{6}$/i.test(state.branch.color || "") ? state.branch.color : "#BA7D6B";
  document.documentElement.style.setProperty("--branch-color", color);
  const colorControl = $("#branch-color-control");
  const colorPicker = $("#branch-color-picker");
  if (colorControl && colorPicker) {
    colorControl.hidden = currentUser?.role !== "ADMIN";
    colorPicker.value = color;
  }
}
function kioskCheckIn() {
  showModal("Tự check-in", "Nhập mã lịch hẹn và số điện thoại đã dùng khi đặt lịch.", `
    ${field("Mã lịch hẹn", "appointmentId", "number", 'min="1" required')}
    ${field("Số điện thoại", "phone", "tel", "required")}`, "Check-in", async form => {
    await api("/auth/csrf");
    const result = await api("/public/check-in", { method: "POST", body: JSON.stringify({ appointmentId: Number(form.appointmentId), phone: form.phone }) });
    alert(result.message);
  });
}
function aiBook() {
  showModal("AI · Ghi nhận lịch hẹn", "Thu thập thông tin rồi lưu lịch với nguồn AI Receptionist.", `
    ${field("Tên khách", "customerName", "text", "required")}${field("Số điện thoại", "phone", "tel", "required")}
    ${selectField("Dịch vụ", "serviceId", state.services, "id", s => `${s.name} · ${currency(s.price)}`)}
    ${optionalSelectField("Thợ yêu cầu (tùy chọn)", "staffId", state.staff.filter(s => s.active), "id", s => s.name, "Bất kỳ thợ trống")}
    ${field("Ngày giờ", "startTime", "datetime-local", "required")}${field("Tên nhóm (nếu có)", "groupName")}`, "Xác nhận lịch", async form => {
    const result = await api("/ai/chat", { method: "POST", body: JSON.stringify({
      action: "book", message: "Khách yêu cầu đặt lịch", channel: "WEB_CHAT", customerName: form.customerName,
      phone: form.phone, serviceId: Number(form.serviceId), staffId: form.staffId ? Number(form.staffId) : null,
      startTime: form.startTime, groupName: form.groupName
    }) });
    state.chat.push({ text: result.answer, mine: false });
  });
}
const pageTitle = {
  dashboard: ["Tổng quan", "Tình hình hoạt động của tiệm trong hôm nay."],
  appointments: ["Lịch hẹn", "Quản lý lịch đặt, khách vãng lai và trạng thái phục vụ."],
  turns: ["Bảng chia lượt", "Điều phối khách chờ minh bạch và cân bằng cho đội ngũ."],
  pos: ["POS & thanh toán", "Tạo hóa đơn, áp dụng ưu đãi và ghi nhận tip."],
  services: ["Dịch vụ & giá", "Quản lý danh mục, giá bán và thời lượng dịch vụ."],
  customers: ["CRM khách hàng", "Hồ sơ 360°, lịch sử ghé tiệm và sở thích dịch vụ."],
  giftcards: ["Thẻ quà tặng", "Phát hành và quản lý số dư thẻ quà tặng."],
  staff: ["Nhân sự & bảng lương", "Chấm công, kỹ năng, lượt phục vụ và hoa hồng."],
  marketing: ["Marketing tự động", "Phân khúc khách hàng và lên lịch chiến dịch."],
  ai: ["AI Receptionist", "Hỗ trợ hỏi đáp, đặt lịch và chuyển tiếp lễ tân."]
};

async function loadCommon() {
  [state.services, state.staff] = await Promise.all([api("/services"), api("/staff")]);
}
async function navigate(page) {
  if (!currentUser) { showLogin(); return; }
  if (currentUser?.role === "TECHNICIAN" && !["dashboard", "staff"].includes(page)) page = "dashboard";
  state.page = page;
  document.querySelectorAll(".nav-item").forEach(el => el.classList.toggle("active", el.dataset.page === page));
  $("#page-crumb").textContent = pageTitle[page][0];
  $("#today-label").textContent = new Date().toLocaleDateString(window.NailI18n.locale === "en" ? "en-US" : "vi-VN", { weekday: "short", day: "numeric", month: "short", year: "numeric" });
  const roleNames = { ADMIN: "Chủ tiệm · Admin", RECEPTIONIST: "Lễ tân", TECHNICIAN: "Kỹ thuật viên" };
  $("#profile-name").textContent = currentUser?.email || "Nhân viên";
  $("#profile-role").textContent = roleNames[currentUser?.role] || "Tài khoản";
  document.querySelectorAll('[data-action="logout"], .top-actions [data-action="new-appointment"]').forEach(item => { item.hidden = false; });
  document.querySelectorAll(".nav-item").forEach(item => { item.hidden = currentUser?.role === "TECHNICIAN" && !["dashboard", "staff"].includes(item.dataset.page); });
  try {
    if (currentUser?.role !== "TECHNICIAN") await loadCommon();
    await renderPage();
  } catch (error) {
    content.innerHTML = `<div class="error-state">Không tải được dữ liệu: ${esc(error.message)}<br><br><button class="outline-btn" data-action="reload">Thử lại</button></div>`;
    window.NailI18n.apply(content);
  }
}
function showLogin() {
  if (liveUpdates) { liveUpdates.close(); liveUpdates = null; }
  document.querySelectorAll('[data-action="logout"], .top-actions [data-action="new-appointment"]').forEach(button => { button.hidden = true; });
  document.querySelectorAll(".nav-item, .nav-label").forEach(item => { item.hidden = true; });
  content.innerHTML = `<div class="login-wrap"><form class="login-card" id="login-form">
    <span class="brand-mark">N</span><div class="eyebrow" style="margin-top:18px">NAIL STUDIO · STAFF ACCESS</div>
    <h1>Đăng nhập</h1><p>Đăng nhập bằng tài khoản nhân viên được cấp.</p>
    <div class="field"><label>Email</label><input type="email" name="email" autocomplete="username" required></div>
    <div class="field" style="margin-top:13px"><label>Mật khẩu</label><div class="password-input-wrap"><input id="login-password" type="password" name="password" autocomplete="current-password" required><button id="toggle-password" class="password-toggle" type="button" aria-label="Hiện mật khẩu" aria-controls="login-password" aria-pressed="false"><svg viewBox="0 0 24 24" aria-hidden="true"><path data-eye-open d="M2.25 12s3.5-6.5 9.75-6.5 9.75 6.5 9.75 6.5-3.5 6.5-9.75 6.5S2.25 12 2.25 12Z"/><circle data-eye-open cx="12" cy="12" r="3"/><path data-eye-closed hidden d="M3 3l18 18M10.6 10.6a2 2 0 0 0 2.8 2.8M9.9 5.1A11 11 0 0 1 12 4.9c6.2 0 9.8 7.1 9.8 7.1a16 16 0 0 1-3.3 3.9M6.6 6.6C3.8 8.2 2.3 12 2.3 12s3.5 7.1 9.7 7.1c1.4 0 2.6-.3 3.7-.9"/></svg></button></div></div>
    <button type="submit" class="primary-btn" style="width:100%;margin-top:18px">Đăng nhập</button><div class="login-error" id="login-error"></div>
    <div class="login-public-actions"><button type="button" class="outline-btn" data-action="public-book">Đặt lịch</button><button type="button" class="outline-btn" data-action="kiosk-checkin">Tự check-in</button></div>
  </form></div>`;
  window.NailI18n.apply(content);
  $("#toggle-password").addEventListener("click", event => {
    const password = $("#login-password");
    const toggle = event.currentTarget;
    const visible = password.type === "text";
    password.type = visible ? "password" : "text";
    toggle.setAttribute("aria-pressed", String(!visible));
    toggle.setAttribute("aria-label", visible ? "Hiện mật khẩu" : "Ẩn mật khẩu");
    toggle.querySelectorAll("[data-eye-open]").forEach(icon => { icon.hidden = !visible; });
    toggle.querySelector("[data-eye-closed]").hidden = visible;
    window.NailI18n.apply(toggle);
  });
  $("#login-form").addEventListener("submit", async event => {
    event.preventDefault();
    const form = Object.fromEntries(new FormData(event.currentTarget).entries());
    const button = event.currentTarget.querySelector('button[type="submit"]');
    button.disabled = true;
    try {
      const csrf = await fetch("/api/auth/csrf").then(response => response.json());
      const result = await fetch("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": csrf.token },
        body: JSON.stringify(form)
      });
      if (!result.ok) throw new Error(window.NailI18n.t("Email hoặc mật khẩu không đúng"));
      currentUser = await result.json();
      document.body.dataset.role = currentUser.role;
      await loadBranches();
      document.querySelectorAll('[data-action="logout"], .top-actions [data-action="new-appointment"]').forEach(item => { item.hidden = false; });
      document.querySelectorAll(".nav-item, .nav-label").forEach(item => { item.hidden = false; });
      connectLiveUpdates();
      await navigate("dashboard");
    } catch (error) { $("#login-error").textContent = window.NailI18n.t(error.message); }
    finally { button.disabled = false; }
  });
}
function connectLiveUpdates() {
  if (liveUpdates) liveUpdates.close();
  const branchQuery = state.branch ? `?branchId=${encodeURIComponent(state.branch.id)}` : "";
  liveUpdates = new EventSource(`/api/events${branchQuery}`);
  liveUpdates.addEventListener("update", () => {
    clearTimeout(window.liveRefreshTimer);
    window.liveRefreshTimer = setTimeout(() => renderPage().catch(error => {
      content.innerHTML = `<div class="error-state">Không thể cập nhật dữ liệu: ${esc(error.message)}</div>`;
      window.NailI18n.apply(content);
    }), 150);
  });
}
async function renderPage() {
  const [title, subtitle] = pageTitle[state.page];
  const heading = (action = "") => `<div class="page-heading"><div><div class="eyebrow">NAIL STUDIO · AI 360 CX</div><h1>${title}</h1><p>${subtitle}</p></div>${action}</div>`;
  if (state.page === "dashboard") {
    await (currentUser?.role === "TECHNICIAN" ? renderTechnicianDashboard(heading) : renderDashboard(heading));
  } else if (state.page === "appointments") await renderAppointments(heading);
  else if (state.page === "turns") await renderTurns(heading);
  else if (state.page === "pos") await renderPos(heading);
  else if (state.page === "services") await renderServices(heading);
  else if (state.page === "customers") await renderCustomers(heading);
  else if (state.page === "giftcards") await renderGiftCards(heading);
  else if (state.page === "staff") await renderStaff(heading);
  else if (state.page === "marketing") await renderMarketing(heading);
  else if (state.page === "ai") await renderAi(heading);
  window.NailI18n.apply(content);
}
async function renderDashboard(heading) {
  const [d, analytics] = await Promise.all([api("/dashboard"), api("/analytics?period=week")]);
  state.appointments = d.recentAppointments;
  $("#appointment-count").textContent = d.waiting || "";
  const max = Math.max(1, ...analytics.revenueByDay.map(x => x.revenue));
  content.innerHTML = heading(`<button class="subtle-btn" data-action="new-appointment">＋ Đặt lịch mới</button>`) +
    `<div class="stats-grid">
      ${stat("Doanh thu hôm nay", currency(d.revenue), "Tổng thanh toán đã ghi nhận", "↗", "green")}
      ${stat("Lịch hẹn hôm nay", d.appointments, `${d.waiting} khách đang chờ`, "▦")}
      ${stat("Khách hàng CRM", d.customers, "Hồ sơ khách hàng", "♙", "gold")}
      ${stat("Nhân viên hoạt động", d.staff, "Đội ngũ chi nhánh", "♧", "green")}
    </div>
    <div class="dashboard-grid">
      <section class="panel"><div class="panel-heading"><div><h2>Lịch hẹn hôm nay</h2><p>Các lượt phục vụ mới nhất</p></div><button class="text-link" data-page="appointments">Xem tất cả →</button></div>
        <div class="appointment-list">${d.recentAppointments.length ? d.recentAppointments.map(appointmentRow).join("") : `<div class="empty">Chưa có lịch hẹn hôm nay</div>`}</div>
      </section>
      <section class="panel"><div class="panel-heading"><div><h2>Doanh thu 7 ngày</h2><p>Dữ liệu từ hóa đơn đã thanh toán</p></div><span class="pill">Tuần này</span></div>
        <div class="mini-bars">${analytics.revenueByDay.map((x, i) => `<div class="bar-wrap"><div class="bar ${i === analytics.revenueByDay.length - 1 ? "today" : ""}" style="height:${Math.max(5, x.revenue / max * 100)}%"></div><span class="bar-label">${esc(x.label)}</span></div>`).join("")}</div>
        <div class="week-summary"><small>${analytics.invoices} hóa đơn đã thanh toán</small><b>${currency(analytics.revenue)}</b></div>
        <div class="progress-row"><div class="progress-head"><span>Khách đang chờ</span><b>${d.waiting}</b></div><div class="progress"><i style="width:${Math.min(100, d.waiting * 20)}%"></i></div></div>
      </section>
    </div>
    <div class="section-grid" style="margin-top:15px">
      <section class="panel"><div class="panel-heading"><div><h2>Truy cập nhanh</h2><p>Thao tác quầy lễ tân</p></div></div><div class="quick-actions">
        <button class="outline-btn" data-page="turns">⇄ Điều phối lượt</button><button class="outline-btn" data-page="pos">▣ Tạo hóa đơn</button><button class="outline-btn" data-page="customers">♙ Tìm khách hàng</button>
      </div></section>
      <section class="panel"><div class="panel-heading"><div><h2>Trạng thái hệ thống</h2><p>Cơ sở dữ liệu đang hoạt động</p></div><span class="badge completed">Đang chạy</span></div>
      <div class="ai-note">Thanh toán thẻ, SMS/Email, gọi thoại và mô hình AI bên ngoài cần cấu hình thông tin nhà cung cấp trước khi sử dụng thật.</div></section>
    </div>`;
}
async function renderTechnicianDashboard(heading) {
  const view = await api("/me/technician");
  content.innerHTML = heading(`<span class="badge ${view.clockedIn ? "completed" : "draft"}">${view.clockedIn ? "Đang trong ca" : "Chưa vào ca"}</span>`) +
    `     <div class="stats-grid">${stat("Lượt hôm nay", view.turns, "Lượt đã phục vụ", "⇄")}${stat("Doanh thu dịch vụ", currency(view.revenue), "Cá nhân hôm nay", "↗", "green")}${stat("Tiền tip", currency(view.tips), "Tip đã chia cho bạn", "＄", "gold")}${stat("Hoa hồng", currency(view.commission), "Theo dịch vụ hoàn tất", "◇")}</div>
    <section class="panel"><div class="panel-heading"><div><h2>Lịch làm hôm nay</h2><p>Chỉ hiển thị lịch được phân công cho bạn</p></div><button class="outline-btn" data-page="staff">Chấm công & thu nhập</button></div>
    <div class="appointment-list">${view.appointments.map(a => `<div class="appointment-row"><div class="time-col">${formatTime(a.startTime)}</div><div><div class="customer-line">${esc(a.customerName)}</div><div class="service-line">${esc(a.serviceName)}</div></div><span class="badge ${a.status.toLowerCase()}">${statusLabel[a.status] || esc(a.status)}</span></div>`).join("") || `<div class="empty">Hôm nay chưa có lịch được phân công.</div>`}</div></section>`;
}
function stat(label, value, foot, icon, color = "") { return `<article class="stat-card"><span class="stat-icon ${color}">${icon}</span><div class="stat-label">${label}</div><div class="stat-value">${value}</div><div class="stat-foot">${foot}</div></article>`; }
function appointmentRow(a) {
  return `<div class="appointment-row"><div class="time-col">${formatTime(a.startTime)}</div><div><div class="customer-line">${esc(a.customerName)}</div><div class="service-line">${esc(a.serviceName)} · ${esc(a.staffName)}</div></div><span class="badge ${a.status.toLowerCase()}">${statusLabel[a.status] || esc(a.status)}</span></div>`;
}
async function renderAppointments(heading) {
  const date = $("#appointment-date")?.value || today();
  state.appointments = await api(`/appointments?date=${date}`);
  content.innerHTML = heading(`<button class="primary-btn" data-action="new-appointment">＋ Đặt lịch</button>`) +
    `<section class="panel"><div class="toolbar"><input class="search-input" type="date" id="appointment-date" value="${date}"><span class="pill">${state.appointments.length} lịch trong ngày</span><button class="outline-btn calendar-date" data-action="new-appointment">+ Thêm lịch</button></div>
    <div class="table-wrap"><table class="data-table"><thead><tr><th>Giờ</th><th>Khách hàng</th><th>Dịch vụ</th><th>Kỹ thuật viên</th><th>Nguồn</th><th>Trạng thái</th><th></th></tr></thead><tbody>
    ${state.appointments.map(a => `<tr><td><b>${formatTime(a.startTime)}</b></td><td><div class="person"><span class="person-avatar">${initials(a.customerName)}</span><div><div class="person-name">${esc(a.customerName)}</div><div class="muted">${esc(a.phone)}</div></div></div></td><td>${esc(a.serviceName)}<div class="muted">${currency(a.price)}</div></td><td>${esc(a.staffName)}${a.requested ? `<div class="muted">Khách yêu cầu</div>` : ""}</td><td>${esc(sourceLabel(a.source))}</td><td><span class="badge ${a.status.toLowerCase()}">${statusLabel[a.status] || esc(a.status)}</span></td><td><button class="row-actions" data-action="appointment-menu" data-id="${a.id}">···</button></td></tr>`).join("") || `<tr><td colspan="7"><div class="empty">Chưa có lịch hẹn. Tạo lịch mới để bắt đầu.</div></td></tr>`}
    </tbody></table></div></section>`;
  $("#appointment-date").addEventListener("change", renderPage);
}
async function renderTurns(heading) {
  const queue = await api("/turn-board");
  content.innerHTML = heading(`<button class="outline-btn" data-page="appointments">Xem lịch hẹn</button>`) +
    `<div class="panel-heading"><div><h2>Khách đang chờ & đang phục vụ</h2><p>Lượt tiếp theo được sắp xếp theo thứ tự check-in</p></div><span class="pill">${queue.filter(a => a.status === "WAITING").length} đang chờ</span></div>
    <div class="turn-grid">${queue.map((a, i) => `<article class="turn-card"><div class="panel-heading"><span class="pill">${a.status === "WAITING" ? "ĐANG CHỜ" : "ĐANG LÀM"}</span><span class="muted">#${String(i + 1).padStart(2, "0")}</span></div><div class="turn-number">${String(i + 1).padStart(2, "0")}</div><div class="turn-name">${esc(a.customerName)}</div><div class="turn-meta">${esc(a.serviceName)} · ${esc(a.staffName)}</div><div class="turn-meta">${formatTime(a.startTime)} · ${esc(a.source === "WALK_IN" ? "Khách vãng lai" : sourceLabel(a.source))}${a.requested ? " · Khách yêu cầu thợ" : ""}</div>
    ${a.status === "WAITING" ? `<button class="outline-btn" data-action="start-service" data-id="${a.id}">Bắt đầu phục vụ →</button>` : `<button class="outline-btn" data-action="checkout" data-id="${a.id}">Hoàn thành & thanh toán</button>`}</article>`).join("") || `<section class="panel empty">Chưa có khách trong hàng đợi. Check-in lịch hẹn hoặc tạo khách vãng lai.</section>`}</div>
    <div class="panel" style="margin-top:15px"><div class="panel-heading"><div><h2>Nhân viên & lượt trong ngày</h2><p>Thứ tự cơ bản đang ưu tiên thợ có ít lượt hơn</p></div></div><div class="quick-actions">${state.staff.map(s => `<span class="pill">${esc(s.name)} · ${s.turnsToday} lượt ${s.clockedIn ? "· Đang ca" : ""}</span>`).join("")}</div></div>`;
}
async function renderPos(heading) {
  const [appointments, invoices] = await Promise.all([api(`/appointments?date=${today()}`), api("/invoices")]);
  state.appointments = appointments;
  const open = appointments.filter(a => ["WAITING", "IN_SERVICE", "BOOKED"].includes(a.status));
  content.innerHTML = heading(`<button class="outline-btn" data-action="reload">↻ Làm mới</button>`) +
    `<div class="checkout-grid"><section class="panel"><div class="panel-heading"><div><h2>Chọn lượt thanh toán</h2><p>Thanh toán lịch đang mở hoặc khách walk-in</p></div></div>
    <div class="appointment-list">${open.map(a => `<div class="appointment-row"><div class="time-col"><input type="checkbox" aria-label="Chọn lịch ${a.id}" data-pos-appointment="${a.id}"> ${formatTime(a.startTime)}</div><div><div class="customer-line">${esc(a.customerName)}</div><div class="service-line">${esc(a.serviceName)} · ${currency(a.price)}</div></div><button class="outline-btn" data-action="checkout" data-id="${a.id}">Tính tiền</button></div>`).join("") || `<div class="empty">Không có lượt cần thanh toán. Bạn có thể tạo hóa đơn walk-in.</div>`}
    </div><button class="outline-btn" style="margin-top:12px" data-action="checkout-selected">Tính tiền các lịch đã chọn</button> <button class="primary-btn" data-action="walkin-checkout">＋ Hóa đơn walk-in</button></section>
    <section class="panel"><div class="panel-heading"><div><h2>Gợi ý tip</h2><p>Gợi ý cho khách tại quầy thanh toán</p></div></div><div class="quick-actions">${[15,18,20,25].map(n => `<span class="pill">${n}%</span>`).join("")}</div><div class="ai-note" style="margin-top:15px">Tip sẽ được ghi nhận cho thợ phụ trách lượt. POS thẻ thực tế cần cấu hình Stripe, Square hoặc thiết bị thanh toán tương thích; hệ thống không lưu dữ liệu thẻ.</div></section></div>
    <section class="panel" style="margin-top:15px"><div class="panel-heading"><div><h2>Hóa đơn gần đây</h2><p>${invoices.length} giao dịch gần nhất · có thể in biên lai</p></div></div><div class="table-wrap"><table class="data-table"><thead><tr><th>Mã hóa đơn</th><th>Dịch vụ</th><th>Tạm tính</th><th>Tip</th><th>Tổng</th><th>Thanh toán</th><th>Thời gian</th><th></th></tr></thead><tbody>${invoices.map(i => `<tr><td>#${i.id}</td><td>${esc(i.serviceSummary)}</td><td>${currency(i.subtotal)}</td><td>${currency(i.tipAmount)}</td><td><b>${currency(i.total)}</b></td><td>${esc(paymentLabel(i.paymentMethod))}</td><td>${formatDate(i.paidAt)} ${formatTime(i.paidAt)}</td><td><button class="text-link" data-action="receipt" data-id="${i.id}">In biên lai</button></td></tr>`).join("") || `<tr><td colspan="8" class="empty">Chưa có giao dịch</td></tr>`}</tbody></table></div></section>`;
}
async function renderCustomers(heading) {
  const q = $("#customer-search")?.value || "";
  state.customers = await api(`/customers${q ? `?q=${encodeURIComponent(q)}` : ""}`);
  content.innerHTML = heading(`<button class="primary-btn" data-action="new-customer">＋ Thêm khách hàng</button>`) +
    `<section class="panel"><div class="toolbar"><input class="search-input" id="customer-search" placeholder="Tìm theo tên hoặc số điện thoại..." value="${esc(q)}"><span class="pill">${state.customers.length} hồ sơ</span></div>
    <div class="table-wrap"><table class="data-table"><thead><tr><th>Khách hàng</th><th>Số điện thoại</th><th>Lần ghé</th><th>Điểm thưởng</th><th>Thợ quen</th><th>Sở thích</th><th></th></tr></thead><tbody>
    ${state.customers.map(c => `<tr><td><div class="person"><span class="person-avatar">${initials(c.fullName)}</span><div><div class="person-name">${esc(c.fullName)}</div><div class="muted">${esc(c.email || "Khách hàng")}</div></div></div></td><td>${esc(c.phone)}</td><td>${c.visits || 0}</td><td><b>${c.loyaltyPoints}</b> điểm</td><td>${esc(c.preferredStaff || "—")}</td><td>${esc([c.favoriteColor, c.nailShape].filter(Boolean).join(" · ") || c.notes || "—")}</td><td><button class="text-link" data-action="customer-details" data-id="${c.id}">Hồ sơ</button></td></tr>`).join("") || `<tr><td colspan="7"><div class="empty">Chưa có hồ sơ phù hợp</div></td></tr>`}
    </tbody></table></div></section><section class="panel" style="margin-top:15px"><div class="panel-heading"><div><h2>Loyalty & CRM</h2><p>Tích 1 điểm cho mỗi $10 chi tiêu. Ghi chú sở thích được dùng trong hồ sơ khách.</p></div><span class="badge completed">Đang hoạt động</span></div></section>`;
  $("#customer-search").addEventListener("input", debounce(renderPage, 250));
}
async function renderGiftCards(heading) {
  const cards = await api("/gift-cards");
  content.innerHTML = heading(`<button class="primary-btn" data-action="new-giftcard">＋ Phát hành thẻ</button>`) +
    `<div class="stats-grid">${stat("Tổng số thẻ", cards.length, "Thẻ đã phát hành", "◇")}${stat("Tổng số dư", currency(cards.reduce((n, c) => n + c.balance, 0)), "Số dư chưa sử dụng", "＄", "gold")}${stat("Đang hoạt động", cards.filter(c => c.active).length, "Thẻ còn số dư", "✓", "green")}${stat("Thẻ đã dùng hết", cards.filter(c => !c.active).length, "Không còn số dư", "▤")}</div>
    <section class="panel"><div class="panel-heading"><div><h2>Danh sách thẻ quà tặng</h2><p>Quản lý mã, chủ thẻ và số dư khả dụng</p></div><button class="outline-btn" data-action="redeem-giftcard">Trừ số dư</button></div><div class="table-wrap"><table class="data-table"><thead><tr><th>Mã thẻ</th><th>Khách hàng</th><th>Số dư</th><th>Trạng thái</th></tr></thead><tbody>${cards.map(c => `<tr><td><b>${esc(c.code)}</b></td><td>${esc(c.customerName || "—")}</td><td>${currency(c.balance)}</td><td><span class="badge ${c.active ? "completed" : "cancelled"}">${c.active ? "Đang hoạt động" : "Đã sử dụng"}</span></td></tr>`).join("") || `<tr><td colspan="4" class="empty">Chưa có thẻ quà tặng</td></tr>`}</tbody></table></div></section>`;
}
async function renderStaff(heading) {
  if (currentUser?.role === "TECHNICIAN") {
    const own = await api("/me/technician");
    content.innerHTML = heading(`<button class="primary-btn" data-action="clock" data-id="${own.staffId}">${own.clockedIn ? "Kết ca" : "Vào ca"}</button>`) +
      `<div class="stats-grid">${stat("Lượt hôm nay", own.turns, "Đã hoàn thành", "⇄")}${stat("Doanh thu", currency(own.revenue), "Dịch vụ cá nhân", "↗", "green")}${stat("Tip", currency(own.tips), "Tip đã chia cho bạn", "＄", "gold")}${stat("Hoa hồng", currency(own.commission), "Theo dịch vụ hoàn tất", "◇")}</div>
      <section class="panel" style="margin-bottom:15px"><div class="panel-heading"><div><h2>Ca làm hôm nay</h2><p>Ca được quản lý phân công</p></div></div><div class="quick-actions">${own.shifts.map(s => `<span class="pill">${formatTime(s.startTime)} – ${formatTime(s.endTime)}</span>`).join("") || `<span class="ai-note">Chưa có ca cố định; lịch cũ vẫn được giữ theo giờ mở cửa.</span>`}</div></section>
      <section class="panel"><div class="panel-heading"><div><h2>Lịch được giao</h2><p>Không hiển thị dữ liệu doanh thu của nhân viên khác</p></div></div>${own.appointments.map(a => `<div class="appointment-row"><div class="time-col">${formatTime(a.startTime)}</div><div><div class="customer-line">${esc(a.customerName)}</div><div class="service-line">${esc(a.serviceName)}</div></div><span class="badge ${a.status.toLowerCase()}">${statusLabel[a.status] || esc(a.status)}</span></div>`).join("") || `<div class="empty">Không có lịch hôm nay</div>`}</section>`;
    return;
  }
  const payrollFrom = $("#payroll-from")?.value || `${today().slice(0, 7)}-01`;
  const payrollTo = $("#payroll-to")?.value || today();
  const payroll = await api(`/payroll?from=${encodeURIComponent(payrollFrom)}&to=${encodeURIComponent(payrollTo)}`);
  state.payroll = payroll;
  state.payrollRange = { from: payrollFrom, to: payrollTo };
  const shiftDate = $("#staff-shift-date")?.value || today();
  const isAdmin = currentUser?.role === "ADMIN";
  const shifts = await api(`/staff/shifts?date=${encodeURIComponent(shiftDate)}`);
  content.innerHTML = heading(isAdmin ? `<div class="quick-actions"><button class="outline-btn" data-action="new-shift">＋ Xếp ca</button><button class="primary-btn" data-action="new-staff">＋ Thêm nhân viên</button></div>` : "") +
    `<section class="panel" style="margin-bottom:15px"><div class="panel-heading"><div><h2>Lịch làm theo ca</h2><p>Khung giờ đã xếp sẽ giới hạn lịch hẹn nhận cho ngày đó</p></div><input type="date" id="staff-shift-date" value="${esc(shiftDate)}"></div><div class="appointment-list">${shifts.map(s => `<div class="appointment-row"><div class="time-col">${formatTime(s.startTime)}</div><div><div class="customer-line">${esc(s.staffName)}</div><div class="service-line">${formatTime(s.startTime)} – ${formatTime(s.endTime)}</div></div>${isAdmin ? `<button class="danger-btn" data-action="delete-shift" data-id="${s.id}">Xóa ca</button>` : ""}</div>`).join("") || `<div class="empty">Chưa xếp ca cho ngày này.</div>`}</div></section>` +
    `<section class="panel"><div class="panel-heading"><div><h2>Bảng lương theo kỳ</h2><p>Doanh thu dịch vụ, tip, hoa hồng và giờ chấm công</p></div><div class="quick-actions"><label class="muted">Từ <input type="date" id="payroll-from" value="${esc(payrollFrom)}"></label><label class="muted">Đến <input type="date" id="payroll-to" value="${esc(payrollTo)}"></label><button class="outline-btn" data-action="export-payroll">Xuất CSV</button></div></div><div class="table-wrap"><table class="data-table"><thead><tr><th>Nhân viên</th><th>Kỹ năng</th><th>Lượt</th><th>Giờ làm</th><th>Doanh thu</th><th>Tip</th><th>Hoa hồng</th><th>Chấm công</th></tr></thead><tbody>
    ${payroll.map(s => { const member = state.staff.find(x => x.id === s.id); return `<tr><td><div class="person"><span class="person-avatar">${initials(s.name)}</span><div><div class="person-name">${esc(s.name)}</div><div class="muted">${Math.round(s.commissionRate * 100)}% hoa hồng</div></div></div></td><td>${esc(member?.skills || "—")}</td><td>${s.turns}</td><td>${Number(s.hoursWorked || 0).toFixed(2)}</td><td>${currency(s.serviceRevenue)}</td><td>${currency(s.tips)}</td><td><b>${currency(s.commission)}</b></td><td><div class="quick-actions"><button class="outline-btn" data-action="clock" data-id="${s.id}">${s.clockedIn ? "Kết ca" : "Vào ca"}</button>${isAdmin && member?.role === "TECHNICIAN" ? `<button class="outline-btn" data-action="clock-qr" data-id="${s.id}">QR</button>` : ""}</div></td></tr>`; }).join("")}
    </tbody></table></div><p class="ai-note">Bảng CSV gồm giờ đã chấm công, doanh thu đã thanh toán, tip và hoa hồng. Chưa có mức lương theo giờ hoặc quy tắc overtime; cần thiết lập chính sách lương trước khi dùng làm bảng lương pháp lý. Gửi biên lai qua email/SMS cần cấu hình provider.</p></section>`;
  $("#staff-shift-date").addEventListener("change", renderPage);
  $("#payroll-from").addEventListener("change", renderPage);
  $("#payroll-to").addEventListener("change", renderPage);
}
async function renderServices(heading) {
  content.innerHTML = heading(`<button class="primary-btn" data-action="new-service">＋ Thêm dịch vụ</button>`) +
    `<section class="panel"><div class="panel-heading"><div><h2>Danh mục dịch vụ</h2><p>Giá, thời lượng và cấu hình hoa hồng mặc định</p></div><span class="pill">${state.services.length} dịch vụ</span></div>
    <div class="table-wrap"><table class="data-table"><thead><tr><th>Dịch vụ</th><th>Danh mục</th><th>Thời lượng</th><th>Giá niêm yết</th><th>Hoa hồng</th><th>Trạng thái</th></tr></thead><tbody>${state.services.map(s => `<tr><td><b>${esc(s.name)}</b></td><td>${esc(s.category)}</td><td>${s.durationMins} phút</td><td>${currency(s.price)}</td><td>${Math.round(s.commissionRate * 100)}%</td><td><span class="badge completed">Đang cung cấp</span></td></tr>`).join("")}</tbody></table></div></section>`;
}
async function renderMarketing(heading) {
  const campaigns = await api("/campaigns");
  const segments = [["NEW", "Khách mới"], ["VIP", "Khách VIP"], ["BIRTHDAY", "Sinh nhật tháng này"], ["WINBACK_30", "Lâu chưa quay lại · 30 ngày"], ["ALL", "Tất cả khách hàng"]];
  content.innerHTML = heading(`<button class="primary-btn" data-action="new-campaign">＋ Tạo chiến dịch</button>`) +
    `<div class="section-grid"><section class="panel"><div class="panel-heading"><div><h2>Phân khúc tự động</h2><p>Quy mô ước tính theo dữ liệu khách hàng hiện có</p></div></div>${segments.map(([key, name]) => `<div class="flow-card"><span class="flow-icon">✳</span><div style="flex:1"><b>${name}</b><small>${campaigns.filter(c => c.segment === key).length ? "Có chiến dịch đang dùng" : "Sẵn sàng sử dụng trong chiến dịch"}</small></div><span class="pill">${key}</span></div>`).join("")}</section>
    <section class="panel"><div class="panel-heading"><div><h2>Chuỗi tự động</h2><p>Khung nghiệp vụ mẫu · chưa gửi tin khi chưa cấu hình provider</p></div></div>
    <div class="flow-card"><span class="flow-icon">◷</span><div><b>Nhắc lịch trước 24 giờ & 2 giờ</b><small>SMS xác nhận lịch và liên kết đổi/hủy</small></div></div>
    <div class="flow-card"><span class="flow-icon">☆</span><div><b>Xin đánh giá sau thanh toán</b><small>Gửi sau 1–2 giờ, phản hồi thấp chuyển nội bộ</small></div></div>
    <div class="flow-card"><span class="flow-icon">↗</span><div><b>Win-back khách cũ</b><small>Ưu đãi cá nhân hóa cho khách lâu chưa quay lại</small></div></div>
    <p class="ai-note">Gửi SMS/Email thực tế cần cấu hình Twilio/SendGrid hoặc cổng tương đương và cơ chế đồng ý nhận tin.</p></section></div>
    <section class="panel" style="margin-top:15px"><div class="panel-heading"><div><h2>Chiến dịch</h2><p>Nội dung nháp và lịch gửi</p></div></div><div class="table-wrap"><table class="data-table"><thead><tr><th>Tên chiến dịch</th><th>Phân khúc</th><th>Kênh</th><th>Đối tượng</th><th>Trạng thái</th><th>Lịch gửi</th><th></th></tr></thead><tbody>${campaigns.map(c => `<tr><td><b>${esc(c.name)}</b></td><td>${esc(c.segment)}</td><td>${esc(c.channel)}</td><td>${c.audienceSize}</td><td><span class="badge ${(c.status || "draft").toLowerCase()}">${esc(c.status)}</span></td><td>${c.scheduledAt ? formatDate(c.scheduledAt) + " " + formatTime(c.scheduledAt) : "—"}</td><td>${c.status === "DRAFT" ? `<button class="text-link" data-action="schedule-campaign" data-id="${c.id}">Lên lịch</button>` : ""}</td></tr>`).join("") || `<tr><td colspan="7" class="empty">Chưa có chiến dịch nào</td></tr>`}</tbody></table></div></section>`;
}
async function renderAi(heading) {
  const conversations = await api("/conversations");
  content.innerHTML = heading(`<span class="badge draft">AI demo · chưa kết nối LLM/thoại</span>`) +
    `<div class="section-grid"><section class="panel"><div class="panel-heading"><div><h2>Trợ lý lễ tân</h2><p>Hỏi đáp dịch vụ và ghi nhận lịch hẹn có cấu trúc</p></div><span class="badge completed">● Sẵn sàng</span></div>
    <div class="message-list" id="chat-messages">${state.chat.map(m => `<div class="bubble ${m.mine ? "mine" : ""}">${esc(m.text)}</div>`).join("") || `<div class="bubble">Xin chào! Tôi có thể hỗ trợ thông tin dịch vụ, giờ mở cửa hoặc chuyển tiếp đến lễ tân.</div>`}</div>
    <form class="chat-form" id="chat-form"><input name="message" placeholder="Nhập câu hỏi của khách..." required><button class="primary-btn">Gửi</button></form>
    <div class="quick-actions" style="margin-top:12px"><button class="outline-btn" data-action="ai-book">＋ Đặt lịch có hỗ trợ AI</button><button class="outline-btn" data-action="ai-handoff">Chuyển tiếp lễ tân</button></div>
    <p class="ai-note">Trợ lý cục bộ chỉ nhận diện một số ý định cơ bản. Để vận hành 24/7 qua SMS, Messenger, Web Chat hoặc thoại cần tích hợp LLM và nhà cung cấp kênh.</p></section>
    <section class="panel"><div class="panel-heading"><div><h2>Hội thoại gần đây</h2><p>Nhật ký tiếp nhận và trạng thái chuyển tiếp</p></div></div><div class="appointment-list">${conversations.map(c => `<div class="appointment-row"><div class="time-col">${formatTime(c.createdAt)}</div><div><div class="customer-line">${esc(c.intent)}</div><div class="service-line">${esc(c.transcript.slice(0, 105))}</div></div><span class="badge ${c.handoffStatus === "PENDING" ? "waiting" : "completed"}">${esc(c.handoffStatus)}</span></div>`).join("") || `<div class="empty">Chưa có hội thoại</div>`}</div></section></div>`;
}
function initials(name) { return String(name || "NA").split(/\s+/).slice(-2).map(x => x[0]).join("").toUpperCase(); }
function sourceLabel(source) { return ({ ONLINE: "Online", AI: "AI", WALK_IN: "Walk-in", PHONE: "Điện thoại" })[source] || source || "—"; }
function paymentLabel(method) { return ({ CASH: "Tiền mặt", CARD: "Thẻ", APPLE_PAY: "Apple Pay", GIFT_CARD: "Gift Card", GOOGLE_PAY: "Google Pay", SPLIT: "Chia thanh toán" })[method] || method || "—"; }
function debounce(fn, delay) { let timer; return (...args) => { clearTimeout(timer); timer = setTimeout(() => fn(...args), delay); }; }
function options(items, valueKey, label) { return items.map(item => `<option value="${item[valueKey]}">${esc(label(item))}</option>`).join(""); }
function showModal(title, subtitle, fields, submitLabel, onSubmit, onComplete) {
  modalContent.innerHTML = `<div class="modal-body"><h2>${title}</h2><p>${subtitle}</p><form id="modal-form"><div class="form-grid">${fields}</div><div class="form-actions"><button type="button" class="outline-btn" data-action="close-modal">Hủy</button><button class="primary-btn">${submitLabel}</button></div></form></div>`;
  window.NailI18n.apply(modalContent);
  modal.showModal();
  $("#modal-form").addEventListener("submit", async event => {
    event.preventDefault();
    const form = Object.fromEntries(new FormData(event.currentTarget).entries());
    try {
      await onSubmit(form);
      modal.close();
      if (currentUser && onComplete) await onComplete();
      else if (currentUser) await renderPage();
      else showLogin();
    } catch (error) { alert(window.NailI18n.t(error.message)); }
  });
}
const field = (label, name, type = "text", extra = "") => `<div class="field"><label>${label}</label><input name="${name}" type="${type}" ${extra}></div>`;
const selectField = (label, name, list, valueKey, labelFn, emptyLabel = "Chọn...") => `<div class="field"><label>${label}</label><select name="${name}" required><option value="">${emptyLabel}</option>${options(list, valueKey, labelFn)}</select></div>`;
const optionalSelectField = (label, name, list, valueKey, labelFn, emptyLabel = "Không chọn") => `<div class="field"><label>${label}</label><select name="${name}"><option value="">${emptyLabel}</option>${options(list, valueKey, labelFn)}</select></div>`;
function newAppointment(prefill = {}) {
  showModal("Đặt lịch hẹn", "Tạo lịch tại quầy, online hoặc từ trợ lý AI.", `
    ${field("Tên khách", "customerName", "text", `value="${esc(prefill.customerName || "")}" required`)}
    ${field("Số điện thoại", "phone", "tel", `value="${esc(prefill.phone || "")}" required`)}
    ${selectField("Dịch vụ", "serviceId", state.services, "id", s => `${s.name} · ${currency(s.price)}`)}
    ${optionalSelectField("Kỹ thuật viên", "staffId", state.staff.filter(s => s.active), "id", s => s.name, "Bất kỳ thợ trống")}
    ${field("Ngày", "bookingDate", "date", `value="${today()}" required`)}
    <div class="field"><label>Khung giờ còn trống</label><select name="startTime" id="booking-slot" required><option value="">Chọn dịch vụ và ngày trước</option></select></div>
    <div class="field"><label>Nguồn</label><select name="source"><option value="${prefill.source || "WALK_IN"}">${sourceLabel(prefill.source || "WALK_IN")}</option><option value="ONLINE">Online</option><option value="AI">AI Receptionist</option><option value="PHONE">Điện thoại</option></select></div>
    ${field("Tên nhóm (nếu có)", "groupName")}`, "Lưu lịch hẹn", async form => {
    await api("/appointments", { method: "POST", body: JSON.stringify({ ...form, serviceId: Number(form.serviceId), staffId: form.staffId ? Number(form.staffId) : null, startTime: form.startTime, requested: !!form.staffId }) });
  });
  const updateSlots = async () => {
    const serviceId = $("#modal-form [name=serviceId]").value;
    const date = $("#modal-form [name=bookingDate]").value;
    const slotSelect = $("#booking-slot");
    if (!serviceId || !date) { slotSelect.innerHTML = `<option value="">Chọn dịch vụ và ngày trước</option>`; window.NailI18n.apply(slotSelect); return; }
    slotSelect.innerHTML = `<option value="">Đang tải khung giờ...</option>`;
    window.NailI18n.apply(slotSelect);
    try {
      const slots = await api(`/availability?date=${encodeURIComponent(date)}&serviceId=${serviceId}`);
      slotSelect.innerHTML = slots.length ? `<option value="">Chọn giờ</option>${slots.map(slot => `<option value="${esc(slot.startTime)}">${esc(slot.label)}</option>`).join("")}` : `<option value="">Không còn giờ trống</option>`;
      window.NailI18n.apply(slotSelect);
    } catch (error) { slotSelect.innerHTML = `<option value="">${esc(error.message)}</option>`; window.NailI18n.apply(slotSelect); }
  };
  $("#modal-form [name=serviceId]").addEventListener("change", updateSlots);
  $("#modal-form [name=bookingDate]").addEventListener("change", updateSlots);
  if (state.services.length) $("#modal-form [name=serviceId]").value = String(state.services[0].id);
  updateSlots();
}
function newCustomer() {
  showModal("Thêm khách hàng", "Tạo hồ sơ CRM với thông tin và sở thích ban đầu.", `
    ${field("Họ và tên", "name", "text", "required")}${field("Số điện thoại", "phone", "tel", "required")}
    ${field("Email", "email", "email")}${field("Ngày sinh", "birthday", "date")}
    ${field("Màu sơn yêu thích", "favoriteColor")}${field("Dáng móng", "nailShape")}
    <div class="field full"><label>Ghi chú / dị ứng</label><textarea name="notes"></textarea></div>`, "Tạo hồ sơ", async form => { await api("/customers", { method: "POST", body: JSON.stringify(form) }); });
}
async function showCustomerDetails(customerId) {
  const customer = state.customers.find(item => item.id === Number(customerId));
  if (!customer) return;
  const [history, photos] = await Promise.all([
    api(`/customers/${customerId}/history`), api(`/customers/${customerId}/photos`)
  ]);
  modalContent.innerHTML = `<div class="modal-body"><h2>${esc(customer.fullName)}</h2><p>${esc(customer.phone)} · ${esc(customer.email || "Chưa có email")}</p><div class="detail-grid"><div class="detail-tile"><small>Điểm loyalty</small><b>${customer.loyaltyPoints} điểm</b></div><div class="detail-tile"><small>Thợ quen</small><b>${esc(customer.preferredStaff || "—")}</b></div><div class="detail-tile"><small>Ngày sinh</small><b>${esc(customer.birthday || "—")}</b></div><div class="detail-tile"><small>Màu yêu thích</small><b>${esc(customer.favoriteColor || "—")}</b></div><div class="detail-tile"><small>Dáng móng</small><b>${esc(customer.nailShape || "—")}</b></div><div class="detail-tile"><small>Ghi chú / dị ứng</small><b>${esc(customer.notes || "—")}</b></div></div><h3>Lịch sử dịch vụ</h3><div class="appointment-list">${history.visits.map(v => `<div class="appointment-row"><div class="time-col">${formatDate(v.startTime)}</div><div><div class="customer-line">${esc(v.serviceName)} · ${currency(v.price)}</div><div class="service-line">${esc(v.staffName)} · ${esc(statusLabel[v.status] || v.status)}</div></div></div>`).join("") || `<div class="empty">Chưa có lịch sử dịch vụ</div>`}</div><h3>Hóa đơn</h3><div class="appointment-list">${history.invoices.map(i => `<div class="appointment-row"><div class="time-col">#${i.id}</div><div><div class="customer-line">${esc(i.serviceSummary)} · ${currency(i.total)}</div><div class="service-line">${formatDate(i.paidAt)} ${formatTime(i.paidAt)} · ${esc(paymentLabel(i.paymentMethod))}</div></div></div>`).join("") || `<div class="empty">Chưa có hóa đơn</div>`}</div><section class="panel" style="margin-top:14px"><div class="panel-heading"><div><h3>Ảnh dịch vụ</h3><p>Ảnh được lưu riêng tư trong hồ sơ khách hàng</p></div><button class="outline-btn" data-action="upload-photo" data-id="${customer.id}">＋ Tải ảnh</button></div><div class="photo-grid">${photos.map(photo => `<figure><img src="${esc(photo.imageUrl)}" alt="${esc(photo.caption || "Ảnh dịch vụ")}" loading="lazy"><figcaption>${esc(photo.caption || "Ảnh dịch vụ")} · ${formatDate(photo.uploadedAt)}</figcaption></figure>`).join("") || `<div class="empty">Chưa có ảnh dịch vụ</div>`}</div></section></div>`;
  window.NailI18n.apply(modalContent);
  modal.showModal();
}
function uploadServicePhoto(customerId) {
  showModal("Tải ảnh dịch vụ", "Chỉ nhận PNG/JPEG tối đa 5 MB; ảnh sẽ được chuẩn hóa trước khi lưu.", `
    ${field("Ảnh (PNG/JPEG)", "file", "file", 'accept="image/png,image/jpeg" required')}
    ${field("Mô tả (tùy chọn)", "caption")}`, "Tải lên", async form => {
    if (!(form.file instanceof File)) throw new Error("Vui lòng chọn ảnh");
    if (form.file.size > 5 * 1024 * 1024) throw new Error("Ảnh không được vượt quá 5 MB");
    const upload = new FormData();
    upload.append("file", form.file);
    upload.append("caption", form.caption || "");
    await api(`/customers/${customerId}/photos`, { method: "POST", body: upload });
  }, async () => showCustomerDetails(customerId));
}
async function checkout(selectedAppointments = []) {
  const ids = (Array.isArray(selectedAppointments) ? selectedAppointments : [selectedAppointments]).filter(Boolean).map(Number);
  const appointments = ids.map(id => state.appointments.find(a => a.id === id)).filter(Boolean);
  if (ids.length !== appointments.length) throw new Error("Không tải được thông tin một hoặc nhiều lịch hẹn. Hãy làm mới POS.");
  const techs = new Map();
  appointments.forEach(a => { if (a.staffId) techs.set(a.staffId, a.staffName); });
  const walkInFields = appointments.length ? "" :
    `${selectField("Dịch vụ", "serviceId", state.services, "id", s => `${s.name} · ${currency(s.price)}`)}
     ${optionalSelectField("Kỹ thuật viên", "staffId", state.staff.filter(s => s.active), "id", s => s.name, "Chọn thợ trước khi nhận tip")}
     ${optionalSelectField("Khách hàng (tùy chọn)", "customerId", state.customers.length ? state.customers : await api("/customers"), "id", c => `${c.fullName} · ${c.phone}`, "Khách vãng lai")}`;
  const appointmentFields = appointments.length
    ? `<div class="field full"><label>Khách & dịch vụ đã chọn</label><input value="${esc(appointments.map(a => `${a.customerName} · ${a.serviceName}`).join(" / "))}" disabled></div>`
    : walkInFields;
  const tipFields = appointments.length
    ? [...techs].map(([id, name]) => field(`Tip · ${name} ($)`, `tipShare-${id}`, "number", 'min="0" step="0.01" value="0"')).join("")
    : "";
  showModal("Thanh toán", "Cho phép tiền mặt hoặc Gift Card; thanh toán thẻ cần tích hợp nhà cung cấp.", `${appointmentFields}
    ${field("Phụ phí ($)", "extraCharge", "number", 'min="0" step="0.01" value="0"')}
    ${field("Giảm giá ($)", "discount", "number", 'min="0" step="0.01" value="0"')}
    ${field("Đổi điểm loyalty (100 điểm = $10)", "redeemPoints", "number", 'min="0" step="1" value="0"')}
    ${field("Tip ($)", "tip", "number", 'min="0" step="0.01" value="0"')}
    ${appointments.length && techs.size > 1 ? `<div class="field full"><label>Chia tip theo thợ (để trống để chia theo giá dịch vụ)</label>${tipFields}</div>` : appointments.length ? "" : tipFields}
    <div class="field"><label>Phương thức</label><select name="paymentMode"><option value="CASH">Tiền mặt</option><option value="GIFT_CARD">Gift Card</option><option value="SPLIT">Tiền mặt + Gift Card</option><option disabled>Thẻ/Apple Pay/Google Pay — chưa kết nối</option></select></div>
    ${field("Mã Gift Card", "giftCardCode")}
    <div class="field" data-split-field hidden><label>Tiền mặt ($)</label><input name="cashAmount" type="number" min="0" step="0.01" value="0"></div>
    <div class="field" data-split-field hidden><label>Gift Card ($)</label><input name="giftCardAmount" type="number" min="0" step="0.01" value="0"></div>
    ${field("Thuế (%)", "taxPercent", "number", 'min="0" step="0.001" value="0"')}
    <div class="field full"><b id="checkout-total">Tổng dự kiến: ${currency(0)}</b></div>`, "Xác nhận thanh toán", async form => {
    const paymentParts = form.paymentMode === "SPLIT" ? [
      { method: "CASH", amount: Number(form.cashAmount) },
      { method: "GIFT_CARD", amount: Number(form.giftCardAmount), giftCardCode: form.giftCardCode }
    ].filter(part => part.amount > 0) : null;
    const tipShares = appointments.length && techs.size > 1
      ? [...techs.keys()].map(staffId => ({ staffId, amount: Number(form[`tipShare-${staffId}`] || 0) })).filter(share => share.amount > 0)
      : !appointments.length && form.staffId ? [{ staffId: Number(form.staffId), amount: Number(form.tip) }] : null;
    await api("/invoices", { method: "POST", body: JSON.stringify({
      appointmentIds: ids, serviceId: Number(form.serviceId) || null, staffId: Number(form.staffId) || null,
      customerId: Number(form.customerId) || null, extraCharge: Number(form.extraCharge), discount: Number(form.discount),
      redeemPoints: Number(form.redeemPoints), tip: Number(form.tip), taxRate: Number(form.taxPercent) / 100,
      paymentMethod: form.paymentMode === "SPLIT" ? "CASH" : form.paymentMode,
      giftCardCode: form.giftCardCode, paymentParts, tipShares
    }) });
  });
  const form = $("#modal-form");
  const updateTotal = () => {
    const servicePrice = appointments.length
      ? appointments.reduce((sum, a) => sum + Number(a.price), 0)
      : Number(state.services.find(s => s.id === Number(form.elements.serviceId?.value))?.price || 0);
    const subtotal = servicePrice + Number(form.elements.extraCharge.value || 0);
    const discount = Number(form.elements.discount.value || 0) + Number(form.elements.redeemPoints.value || 0) * .1;
    const taxable = Math.max(0, subtotal - discount);
    const total = Math.round((taxable + taxable * Number(form.elements.taxPercent.value || 0) / 100 +
      Number(form.elements.tip.value || 0)) * 100) / 100;
    $("#checkout-total").textContent = `${window.NailI18n.t("Tổng dự kiến")}: ${currency(total)}`;
    const split = form.elements.paymentMode.value === "SPLIT";
    form.querySelectorAll("[data-split-field]").forEach(node => { node.hidden = !split; });
  };
  form.addEventListener("input", updateTotal);
  form.addEventListener("change", updateTotal);
  updateTotal();
}
function appointmentActions(id) {
  const appointment = state.appointments.find(a => a.id === Number(id));
  if (!appointment) return;
  showModal(`Lịch hẹn #${appointment.id}`, `${esc(appointment.customerName)} · ${formatTime(appointment.startTime)}`, `
  <div class="field full"><label>Trạng thái</label><select name="status">${Object.entries(statusLabel).map(([key, val]) => `<option value="${key}" ${appointment.status === key ? "selected" : ""}>${val}</option>`).join("")}</select></div>
  ${field("Đổi ngày giờ", "startTime", "datetime-local")}
  ${optionalSelectField("Đổi kỹ thuật viên", "staffId", state.staff, "id", s => s.name, "Giữ nguyên")}`, "Cập nhật lịch", async form => {
    const update = { status: form.status };
    if (form.startTime) update.startTime = form.startTime;
    if (form.staffId) update.staffId = Number(form.staffId);
    await api(`/appointments/${id}`, { method: "PATCH", body: JSON.stringify(update) });
  });
}
async function sendChat(event, action = null) {
  event?.preventDefault();
  const form = event?.currentTarget ? new FormData(event.currentTarget) : new FormData();
  const message = action === "handoff" ? "Khách cần lễ tân hỗ trợ" : form.get("message");
  if (!message) return;
  state.chat.push({ text: message, mine: true });
  await renderPage();
  try {
    const result = await api("/ai/chat", { method: "POST", body: JSON.stringify({ message, channel: "WEB_CHAT", action }) });
    state.chat.push({ text: result.answer, mine: false });
  } catch (error) { state.chat.push({ text: `Không thể xử lý: ${error.message}`, mine: false }); }
  await renderPage();
}
function createCampaign() {
  const segments = [{ code: "NEW", name: "Khách mới" }, { code: "VIP", name: "Khách VIP" }, { code: "BIRTHDAY", name: "Sinh nhật tháng này" }, { code: "WINBACK_30", name: "Quay lại · 30 ngày" }, { code: "ALL", name: "Tất cả khách hàng" }];
  showModal("Tạo chiến dịch", "Lưu nháp; gửi thật cần tích hợp kênh SMS hoặc Email.", `
  ${field("Tên chiến dịch", "name", "text", "required")}${selectField("Phân khúc", "segment", segments, "code", s => s.name, "Chọn phân khúc")}
  <div class="field"><label>Kênh</label><select name="channel"><option>SMS</option><option>EMAIL</option></select></div>
  <div class="field full"><label>Nội dung</label><textarea name="message" required placeholder="Xin chào {{name}}, ..."></textarea></div>`, "Lưu bản nháp", async form => { await api("/campaigns", { method: "POST", body: JSON.stringify(form) }); });
}
function scheduleCampaign(id) {
  showModal("Lên lịch chiến dịch", "Lưu thời điểm dự kiến. Chức năng gửi thực tế cần cấu hình nhà cung cấp tin nhắn.", `
    ${field("Ngày giờ dự kiến", "scheduledAt", "datetime-local", "required")}`, "Lưu lịch", async form => {
    await api(`/campaigns/${id}/schedule`, { method: "POST", body: JSON.stringify({ scheduledAt: form.scheduledAt }) });
  });
}
function newGiftCard() {
  showModal("Phát hành thẻ quà tặng", "Mã thẻ được tạo tự động nếu bạn không nhập mã.", `${field("Tên người nhận", "customerName")}${field("Mã thẻ (tùy chọn)", "code")}  ${field("Số tiền ($)", "balance", "number", 'min="0.01" step="0.01" required')}`, "Phát hành", async form => {
    await api("/gift-cards", { method: "POST", body: JSON.stringify({ ...form, balance: Number(form.balance) }) });
  });
}
function createStaff() {
  showModal("Thêm nhân viên", "Tạo tài khoản đăng nhập và hồ sơ nhân viên.", `${field("Họ tên", "name", "text", "required")}${field("Số điện thoại", "phone", "tel")}${field("Email đăng nhập", "email", "email", "required")}${field("Mật khẩu (tối thiểu 12 ký tự)", "password", "password", 'minlength="12" required')}${field("Mã PIN (4–8 chữ số)", "pinCode", "password", 'pattern="[0-9]{4,8}" required')}${field("Hoa hồng (%)", "commission", "number", 'min="1" max="100" value="40"')}<div class="field"><label>Vai trò</label><select name="role"><option value="TECHNICIAN">Kỹ thuật viên</option><option value="RECEPTIONIST">Lễ tân</option><option value="ADMIN">Admin</option></select></div><div class="field"><label>Kỹ năng (phân cách bằng dấu phẩy)</label><input name="skills" placeholder="Manicure, Pedicure, Acrylic"></div>`, "Thêm nhân viên", async form => {
    await api("/staff", { method: "POST", body: JSON.stringify({ name: form.name, phone: form.phone, email: form.email, password: form.password, pinCode: form.pinCode, skills: form.skills, role: form.role, commissionRate: Number(form.commission) / 100 }) });
  });
}
function createStaffShift() {
  const technicians = state.staff.filter(s => s.active && s.role === "TECHNICIAN");
  showModal("Xếp ca nhân viên", "Lịch hẹn trong ngày sẽ chỉ được xếp vào ca đã khai báo.", `
    ${selectField("Kỹ thuật viên", "staffId", technicians, "id", member => member.name)}
    ${field("Ngày", "shiftDate", "date", `value="${$("#staff-shift-date")?.value || today()}" required`)}
    ${field("Bắt đầu", "startTime", "time", 'value="09:00" required')}
    ${field("Kết thúc", "endTime", "time", 'value="17:00" required')}`, "Lưu ca", async form => {
    await api("/staff/shifts", { method: "POST", body: JSON.stringify({
      staffId: Number(form.staffId), shiftDate: form.shiftDate, startTime: form.startTime, endTime: form.endTime
    }) });
  });
}
async function createTimeClockQr(staffId) {
  const result = await api(`/staff/${staffId}/time-clock-qr`, { method: "POST", body: JSON.stringify({}) });
  modalContent.innerHTML = `<div class="modal-body qr-modal"><h2>QR chấm công · ${esc(result.staffName)}</h2><p>Mã chỉ dùng một lần và hết hạn lúc ${esc(result.expiresAt)}.</p><img class="qr-image" src="data:image/svg+xml;base64,${btoa(result.qrSvg)}" alt="QR chấm công"><p class="ai-note">Nhân viên quét bằng camera điện thoại để vào ca hoặc kết ca. Mã hết hạn sau 2 phút.</p><div class="form-actions"><button class="outline-btn" data-action="close-modal">Đóng</button></div></div>`;
  window.NailI18n.apply(modalContent);
  modal.showModal();
}
function createService() {
  showModal("Thêm dịch vụ", "Cấu hình tên, nhóm, thời lượng và giá.", `${field("Tên dịch vụ", "name", "text", "required")}${field("Danh mục", "category", "text", "required")}${field("Thời lượng (phút)", "durationMins", "number", 'min="1" value="60" required')}${field("Giá ($)", "price", "number", 'min="0" step="0.01" required')}`, "Lưu dịch vụ", async form => {
    await api("/services", { method: "POST", body: JSON.stringify({ ...form, durationMins: Number(form.durationMins), price: Number(form.price), commissionRate: .4 }) });
  });
}
document.addEventListener("click", async event => {
  const page = event.target.closest("[data-page]");
  if (page) { event.preventDefault(); navigate(page.dataset.page); return; }
  const button = event.target.closest("[data-action]");
  if (!button) return;
  const { action, id } = button.dataset;
  try {
    if (action === "new-appointment") return newAppointment();
    if (action === "public-book") {
      await api("/auth/csrf");
      state.services = await api("/services");
      state.staff = [];
      return newAppointment({ source: "ONLINE" });
    }
    if (action === "kiosk-checkin") { await api("/auth/csrf"); return kioskCheckIn(); }
    if (action === "new-customer") return newCustomer();
    if (action === "checkout" || action === "walkin-checkout") return checkout(action === "checkout" ? [id] : []);
    if (action === "checkout-selected") {
      const ids = [...document.querySelectorAll("[data-pos-appointment]:checked")].map(input => input.dataset.posAppointment);
      if (!ids.length) { alert(window.NailI18n.t("Chọn ít nhất một lịch hẹn để thanh toán.")); return; }
      return checkout(ids);
    }
    if (action === "appointment-menu") return appointmentActions(id);
    if (action === "close-modal") return modal.close();
    if (action === "reload") return renderPage();
    if (action === "start-service") { await api(`/appointments/${id}`, { method: "PATCH", body: JSON.stringify({ status: "IN_SERVICE" }) }); return renderPage(); }
    if (action === "clock") {
      const pin = prompt(window.NailI18n.t("Nhập mã PIN nhân viên:"));
      if (pin === null) return;
      const endpoint = currentUser?.role === "TECHNICIAN" ? "/me/time-clock" : "/time-clock";
      const result = await api(endpoint, { method: "POST", body: JSON.stringify({ staffId: Number(id), pin, method: "PIN" }) });
      alert(window.NailI18n.t(`${result.staff}: ${result.clockedIn ? "Đã vào ca" : "Đã kết ca"}`)); return renderPage();
    }
    if (action === "clock-qr") return createTimeClockQr(id);
    if (action === "logout") {
      await api("/auth/logout", { method: "POST" });
      currentUser = null;
      return showLogin();
    }
    if (action === "new-campaign") return createCampaign();
    if (action === "schedule-campaign") return scheduleCampaign(id);
    if (action === "new-giftcard") return newGiftCard();
    if (action === "new-staff") return createStaff();
    if (action === "upload-photo") return uploadServicePhoto(id);
    if (action === "export-payroll") return exportPayroll();
    if (action === "receipt") return showReceipt(id);
    if (action === "print-receipt") return window.print();
    if (action === "new-shift") return createStaffShift();
    if (action === "delete-shift") {
      await api(`/staff/shifts/${id}`, { method: "DELETE" });
      return renderPage();
    }
    if (action === "new-service") return createService();
    if (action === "redeem-giftcard") {
      const code = prompt(window.NailI18n.t("Nhập mã thẻ quà tặng:")); if (!code) return;
      const amount = Number(prompt(window.NailI18n.t("Số tiền cần trừ (USD):"))); if (!amount) return;
      await api("/gift-cards/redeem", { method: "POST", body: JSON.stringify({ code, amount }) }); return renderPage();
    }
    if (action === "customer-details") {
      return showCustomerDetails(id);
    }
    if (action === "ai-book") return aiBook();
    if (action === "ai-handoff") { await sendChat(null, "handoff"); return; }
  } catch (error) { alert(window.NailI18n.t(error.message)); }
});
document.addEventListener("submit", event => {
  if (event.target.id === "chat-form") sendChat(event);
});
function exportPayroll() {
  const quote = value => {
    const text = String(value ?? "");
    const safe = /^[\s]*[=+\-@]/.test(text) ? `'${text}` : text;
    return `"${safe.replaceAll('"', '""')}"`;
  };
  const rows = [
    window.NailI18n.locale === "en"
      ? ["Period from", state.payrollRange.from, "Period to", state.payrollRange.to]
      : ["Từ ngày", state.payrollRange.from, "Đến ngày", state.payrollRange.to],
    window.NailI18n.locale === "en"
      ? ["Staff", "Turns", "Hours worked", "Service revenue", "Tips", "Commission"]
      : ["Nhân viên", "Lượt", "Giờ làm", "Doanh thu dịch vụ", "Tiền tip", "Hoa hồng"],
    ...state.payroll.map(row => [row.name, row.turns, row.hoursWorked, row.serviceRevenue, row.tips, row.commission])
  ];
  const content = `\uFEFF${rows.map(row => row.map(quote).join(",")).join("\r\n")}`;
  const url = URL.createObjectURL(new Blob([content], { type: "text/csv;charset=utf-8" }));
  const link = document.createElement("a");
  link.href = url;
  link.download = `payroll-${state.payrollRange.from}-${state.payrollRange.to}.csv`;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
async function showReceipt(invoiceId) {
  const invoice = await api(`/invoices/${invoiceId}`);
  const lines = (invoice.lines || []).map(line => {
    const service = state.services.find(item => item.id === line.serviceId);
    return `<tr><td>${esc(service?.name || "Dịch vụ")}</td><td>${currency(line.amount)}</td></tr>`;
  }).join("");
  const payments = (invoice.payments || []).map(payment =>
    `<div class="receipt-total"><span>${esc(paymentLabel(payment.paymentMethod))}</span><b>${currency(payment.amount)}</b></div>`).join("");
  modalContent.innerHTML = `<div class="modal-body receipt-document"><h2>Nail Studio</h2><p>Biên lai #${invoice.id}<br>${esc(invoice.paidAt || "")}</p>
    <table class="data-table"><tbody>${lines || `<tr><td>${esc(invoice.serviceSummary || "Dịch vụ")}</td><td>${currency(invoice.subtotal)}</td></tr>`}</tbody></table>
    <div class="receipt-total"><span>Tạm tính</span><b>${currency(invoice.subtotal)}</b></div>
    <div class="receipt-total"><span>Thuế</span><b>${currency(invoice.tax)}</b></div>
    <div class="receipt-total"><span>Giảm giá</span><b>-${currency(invoice.discount)}</b></div>
    <div class="receipt-total"><span>Tip</span><b>${currency(invoice.tipAmount)}</b></div>
    <div class="receipt-total receipt-grand"><span>Tổng thanh toán</span><b>${currency(invoice.total)}</b></div>
    ${payments || `<div class="receipt-total"><span>${esc(paymentLabel(invoice.paymentMethod))}</span><b>${currency(invoice.total)}</b></div>`}
    <div class="form-actions receipt-actions"><button class="outline-btn" data-action="close-modal">Đóng</button><button class="primary-btn" data-action="print-receipt">In biên lai</button></div></div>`;
  window.NailI18n.apply(modalContent);
  modal.showModal();
}
document.addEventListener("nail-language-change", () => {
  updateBranchSelector();
  if (currentUser) navigate(state.page);
});
document.addEventListener("change", async event => {
  if (event.target.id === "branch-color-picker") {
    const branch = state.branch;
    if (!branch || currentUser?.role !== "ADMIN") { updateBranchSelector(); return; }
    const picker = event.target;
    picker.disabled = true;
    try {
      const updated = await api(`/branches/${encodeURIComponent(branch.id)}/color`, {
        method: "PATCH", body: JSON.stringify({ color: picker.value })
      });
      Object.assign(branch, updated);
      updateBranchSelector();
    } catch (error) {
      updateBranchSelector();
      alert(window.NailI18n.t(error.message));
    } finally {
      picker.disabled = false;
    }
    return;
  }
  if (event.target.id !== "branch-select") return;
  const previousBranch = state.branch;
  const selected = state.branches.find(branch => branch.id === event.target.value);
  if (!selected) return;
  state.branch = selected;
  localStorage.setItem(branchStorageKey, selected.id);
  updateBranchSelector();
  if (!currentUser) return;
  connectLiveUpdates();
  try {
    await navigate(state.page);
  } catch (error) {
    state.branch = previousBranch;
    if (previousBranch) localStorage.setItem(branchStorageKey, previousBranch.id);
    updateBranchSelector();
    alert(window.NailI18n.t(error.message));
  }
});
document.addEventListener("DOMContentLoaded", async () => {
  const pageUrl = new URL(location.href);
  const requestedBranchId = pageUrl.searchParams.get("branchId");
  if (requestedBranchId) localStorage.setItem(branchStorageKey, requestedBranchId);
  const clockToken = pageUrl.searchParams.get("clockToken");
  if (clockToken) {
    history.replaceState(null, "", pageUrl.pathname);
    showLogin();
    content.innerHTML = `<div class="loading">Đang xác minh mã chấm công...</div>`;
    try {
      await api("/auth/csrf");
      const result = await api("/public/time-clock/qr", {
        method: "POST", body: JSON.stringify({ token: clockToken })
      });
      content.innerHTML = `<div class="login-wrap"><div class="login-card"><span class="brand-mark">N</span><h1>${result.clockedIn ? "Đã vào ca" : "Đã kết ca"}</h1><p>${esc(result.staff)} · ${formatTime(result.time)}</p></div></div>`;
    } catch (error) {
      content.innerHTML = `<div class="login-wrap"><div class="login-card"><h1>Không thể chấm công</h1><p>${esc(error.message)}</p></div></div>`;
    }
    window.NailI18n.apply(content);
    return;
  }
  try {
    const session = await api("/auth/me");
    await loadBranches();
    if (!session.authenticated) { showLogin(); return; }
    currentUser = session;
    document.body.dataset.role = currentUser.role;
    updateBranchSelector();
    connectLiveUpdates();
    await navigate("dashboard");
  } catch { showLogin(); }
});
