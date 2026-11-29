// ==========================================================================
// BillSnoop Multi-Tab Application Controller
// Aesthetic Theme Engine, User PDF Upload, & Data Synchronization
// ==========================================================================

let myChart = null;
let currentAuthMode = 'login'; // 'login' or 'register'

// Initialize on DOM load
document.addEventListener("DOMContentLoaded", () => {
    initTheme();
    initDragAndDrop();
    checkAuthState();
    initChart();
    fetchDashboardData();
});

// ==========================================================================
// Shared helpers
// ==========================================================================
const SESSION_KEY = 'billsnoop-user';

function getSession() {
    try {
        return JSON.parse(localStorage.getItem(SESSION_KEY));
    } catch (e) {
        return null;
    }
}

// Escapes text taken from bills or the server before it goes into innerHTML.
function esc(value) {
    return String(value ?? '').replace(/[&<>"']/g, c => (
        { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]
    ));
}

function inr(amount) {
    return '₹' + Number(amount).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

// fetch wrapper: sends the session token and turns API errors into exceptions.
async function api(path, options = {}) {
    const session = getSession();
    const headers = { ...(options.headers || {}) };
    if (session && session.token) headers['Authorization'] = 'Bearer ' + session.token;

    const response = await fetch(path, { ...options, headers });
    if (response.status === 401 && session) {
        // The saved session is no longer valid on the server.
        localStorage.removeItem(SESSION_KEY);
        checkAuthState();
        fetchDashboardData();
    }
    if (!response.ok) {
        let message = 'Request failed (' + response.status + ')';
        try {
            message = (await response.json()).error || message;
        } catch (e) { /* non-JSON error body */ }
        throw new Error(message);
    }
    return response;
}

// ==========================================================================
// Authentication State & Modal Controls
// ==========================================================================
function checkAuthState() {
    const user = getSession();
    const authBtn = document.getElementById('authBtn');
    const userBadge = document.getElementById('userProfileBadge');
    const userNameDisplay = document.getElementById('userNameDisplay');

    if (user && user.token) {
        if (authBtn) authBtn.classList.add('hidden');
        if (userBadge) userBadge.classList.remove('hidden');
        if (userNameDisplay) userNameDisplay.innerText = user.name || user.email;
    } else {
        if (authBtn) authBtn.classList.remove('hidden');
        if (userBadge) userBadge.classList.add('hidden');
    }
}

function openAuthModal() {
    const modal = document.getElementById('authModal');
    if (modal) modal.classList.add('active');
    switchAuthTab('login');
}

function closeAuthModal() {
    const modal = document.getElementById('authModal');
    if (modal) modal.classList.remove('active');
    const feedback = document.getElementById('authFeedback');
    if (feedback) feedback.classList.add('hidden');
}

function switchAuthTab(mode) {
    currentAuthMode = mode;
    const tabLogin = document.getElementById('authTabLogin');
    const tabRegister = document.getElementById('authTabRegister');
    const groupName = document.getElementById('authFieldGroup-name');
    const groupAddress = document.getElementById('authFieldGroup-address');
    const submitBtn = document.getElementById('authSubmitBtn');
    const modalTitle = document.getElementById('authModalTitle');
    const feedback = document.getElementById('authFeedback');
    if (feedback) feedback.classList.add('hidden');

    if (mode === 'login') {
        tabLogin.style.background = 'var(--accent-primary)';
        tabLogin.style.color = '#ffffff';
        tabRegister.style.background = 'transparent';
        tabRegister.style.color = 'var(--text-secondary)';
        groupName.classList.add('hidden');
        groupAddress.classList.add('hidden');
        submitBtn.innerText = 'Sign In';
        modalTitle.innerText = 'Sign In to BillSnoop';
    } else {
        tabRegister.style.background = 'var(--accent-primary)';
        tabRegister.style.color = '#ffffff';
        tabLogin.style.background = 'transparent';
        tabLogin.style.color = 'var(--text-secondary)';
        groupName.classList.remove('hidden');
        groupAddress.classList.remove('hidden');
        submitBtn.innerText = 'Create Account';
        modalTitle.innerText = 'Register with BillSnoop';
    }
}

async function handleAuthSubmit(event) {
    event.preventDefault();
    const feedback = document.getElementById('authFeedback');
    const submitBtn = document.getElementById('authSubmitBtn');

    const email = document.getElementById('authInput-email').value.trim();
    const password = document.getElementById('authInput-password').value;
    const name = document.getElementById('authInput-name').value.trim();
    const address = document.getElementById('authInput-address').value.trim();

    // Reset feedback
    feedback.classList.remove('hidden');

    // 1. Validate Email constraint (RFC compliant format)
    const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    if (!email) {
        showAuthError("Please enter your email address.");
        return;
    }
    if (!emailRegex.test(email)) {
        showAuthError("Please enter a valid email address (e.g., name@example.com).");
        return;
    }

    // 2. Validate Password constraint (min 6 characters)
    if (!password) {
        showAuthError("Please enter your password.");
        return;
    }
    if (password.length < 6) {
        showAuthError("Password must be at least 6 characters long.");
        return;
    }

    // 3. Validate Registration specific constraints
    if (currentAuthMode === 'register') {
        if (!name) {
            showAuthError("Please enter your full name.");
            return;
        }
        if (name.length < 2) {
            showAuthError("Full name must be at least 2 characters.");
            return;
        }
        if (!/^[a-zA-Z\s.'-]+$/.test(name)) {
            showAuthError("Name must contain only alphabetic letters and spaces.");
            return;
        }
    }

    feedback.style.background = 'var(--nav-active-bg)';
    feedback.style.color = 'var(--text-primary)';
    feedback.innerText = currentAuthMode === 'login' ? 'Signing in...' : 'Creating your account...';
    submitBtn.disabled = true;

    const endpoint = currentAuthMode === 'login' ? '/api/auth/login' : '/api/auth/register';
    const payload = currentAuthMode === 'login' 
        ? { email, password }
        : { name, email, password, address };

    try {
        const response = await fetch(endpoint, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(payload)
        });

        const data = await response.json();

        if (!response.ok || !data.success || !data.token) {
            throw new Error(data.error || "Authentication failed");
        }

        feedback.style.background = 'rgba(16, 185, 129, 0.12)';
        feedback.style.color = 'var(--accent-success)';
        feedback.innerText = data.message || "Success!";

        // Save session in localStorage
        localStorage.setItem(SESSION_KEY, JSON.stringify({
            token: data.token,
            userId: data.userId,
            name: data.name,
            email: data.email
        }));

        setTimeout(() => {
            closeAuthModal();
            checkAuthState();
            fetchDashboardData();
            document.getElementById('authForm').reset();
            submitBtn.disabled = false;
        }, 600);

    } catch (err) {
        showAuthError(err.message);
        submitBtn.disabled = false;
    }
}

function showAuthError(message) {
    const feedback = document.getElementById('authFeedback');
    const submitBtn = document.getElementById('authSubmitBtn');
    if (feedback) {
        feedback.classList.remove('hidden');
        feedback.style.background = 'var(--accent-danger-bg)';
        feedback.style.color = 'var(--accent-danger)';
        feedback.innerText = '⚠️ ' + message;
    }
    if (submitBtn) {
        submitBtn.disabled = false;
    }
}

async function logoutUser() {
    try {
        await api('/api/auth/logout', { method: 'POST' });
    } catch (e) { /* the local session is cleared either way */ }
    localStorage.removeItem(SESSION_KEY);
    checkAuthState();
    fetchDashboardData();
}

// ==========================================================================
// 1. Sidebar Drawer On-Demand Toggle
// ==========================================================================
function toggleSidebar() {
    const drawer = document.getElementById('sidebarDrawer');
    const overlay = document.getElementById('sidebarOverlay');
    if (!drawer || !overlay) return;

    drawer.classList.toggle('open');
    overlay.classList.toggle('active');
}

// ==========================================================================
// 2. Tab Navigation System (Professional Multi-Page Routing)
// ==========================================================================
function switchTab(tabId) {
    // Hide all tabs
    document.querySelectorAll('.tab-content').forEach(tab => {
        tab.classList.remove('active');
    });

    // Remove active class from all nav buttons
    document.querySelectorAll('.nav-tab-btn').forEach(btn => {
        btn.classList.remove('active');
    });

    // Show chosen tab
    const targetTab = document.getElementById('tab-' + tabId);
    const targetNav = document.getElementById('nav-' + tabId);
    
    if (targetTab) targetTab.classList.add('active');
    if (targetNav) targetNav.classList.add('active');

    // Update Header Titles based on section
    const titleEl = document.getElementById('page-title');
    const subtitleEl = document.getElementById('page-subtitle');

    switch (tabId) {
        case 'dashboard':
            titleEl.innerText = "Executive Overview";
            subtitleEl.innerText = "Summary of your audited utility bills and tariff reconciliation";
            break;
        case 'upload':
            titleEl.innerText = "Upload & Audit Bill";
            subtitleEl.innerText = "Upload a bill PDF to recalculate it against the tariff slabs";
            break;
        case 'ledger':
            titleEl.innerText = "Audit Ledger";
            subtitleEl.innerText = "Every audited bill: billed amount against the tariff calculation";
            break;
        case 'analytics':
            titleEl.innerText = "Usage Analysis & Forecast";
            subtitleEl.innerText = "Z-score anomaly detection and a linear-regression forecast of next month";
            if (myChart) myChart.resize();
            break;
        case 'dispute':
            titleEl.innerText = "Dispute Notice";
            subtitleEl.innerText = "Generate a printable dispute letter for an overcharged bill";
            break;
    }
}

// ==========================================================================
// 2. Theme Management (Light / Dark Mode)
// ==========================================================================
function initTheme() {
    const savedTheme = localStorage.getItem('billsnoop-theme');
    const prefersDark = window.matchMedia('(prefers-color-scheme: dark)').matches;
    const initialTheme = savedTheme || (prefersDark ? 'dark' : 'light');
    applyTheme(initialTheme);
}

function toggleTheme() {
    const currentTheme = document.documentElement.getAttribute('data-theme') || 'dark';
    const newTheme = currentTheme === 'dark' ? 'light' : 'dark';
    localStorage.setItem('billsnoop-theme', newTheme);
    applyTheme(newTheme);
}

function applyTheme(theme) {
    document.documentElement.setAttribute('data-theme', theme);
    document.body.setAttribute('data-theme', theme);

    const iconEl = document.getElementById('themeIcon');
    const textEl = document.getElementById('themeText');
    const topIconEl = document.getElementById('topThemeIcon');
    const topTextEl = document.getElementById('topThemeText');
    const isDark = theme === 'dark';

    if (iconEl) iconEl.innerText = isDark ? '🌙' : '☀️';
    if (textEl) textEl.innerText = isDark ? 'Dark Mode' : 'Light Mode';
    if (topIconEl) topIconEl.innerText = isDark ? '🌙' : '☀️';
    if (topTextEl) topTextEl.innerText = isDark ? 'Dark' : 'Light';

    if (myChart) {
        updateChartTheme(theme);
    }
}

// ==========================================================================
// 3. PDF Drag-and-Drop & Upload
// ==========================================================================
function initDragAndDrop() {
    const dropzone = document.getElementById('dropzone');
    if (!dropzone) return;

    ['dragenter', 'dragover', 'dragleave', 'drop'].forEach(eventName => {
        dropzone.addEventListener(eventName, e => {
            e.preventDefault();
            e.stopPropagation();
        }, false);
    });
    ['dragenter', 'dragover'].forEach(eventName => {
        dropzone.addEventListener(eventName, () => dropzone.classList.add('dragover'), false);
    });
    ['dragleave', 'drop'].forEach(eventName => {
        dropzone.addEventListener(eventName, () => dropzone.classList.remove('dragover'), false);
    });
    dropzone.addEventListener('drop', e => {
        if (e.dataTransfer.files.length > 0) uploadPdfFile(e.dataTransfer.files[0]);
    });
}

function handleFileSelect(event) {
    if (event.target.files.length > 0) uploadPdfFile(event.target.files[0]);
    event.target.value = ''; // allow selecting the same file again
}

function showUploadStatus(html, tone) {
    const statusEl = document.getElementById('uploadStatus');
    const tones = {
        info: ['var(--nav-active-bg)', 'var(--accent-primary)'],
        danger: ['var(--accent-danger-bg)', 'var(--accent-danger-border)'],
        success: ['rgba(16, 185, 129, 0.1)', 'rgba(16, 185, 129, 0.3)']
    };
    statusEl.classList.remove('hidden');
    statusEl.style.background = tones[tone][0];
    statusEl.style.border = '1px solid ' + tones[tone][1];
    statusEl.style.color = 'var(--text-primary)';
    statusEl.innerHTML = html;
}

async function uploadPdfFile(file) {
    const isPdf = file && (file.type === 'application/pdf' || /\.pdf$/i.test(file.name));
    if (!isPdf) {
        showUploadStatus('<p class="text-red-500"><strong>Error:</strong> Please select a PDF file (.pdf).</p>', 'danger');
        return;
    }
    showUploadStatus(`<span>⏳ Reading <strong>${esc(file.name)}</strong> and recalculating the tariff...</span>`, 'info');
    try {
        const res = await api('/api/upload-audit', {
            method: 'POST',
            headers: { 'Content-Type': 'application/pdf' },
            body: file
        });
        renderAuditResult(await res.json());
        fetchDashboardData();
    } catch (e) {
        showUploadStatus(`<p class="text-red-500"><strong>Error:</strong> ${esc(e.message)}</p>`, 'danger');
    }
}

async function triggerSampleAudit() {
    showUploadStatus('<span>⏳ Auditing the sample bill...</span>', 'info');
    try {
        const res = await api('/api/audit-sample', { method: 'POST' });
        renderAuditResult(await res.json());
        fetchDashboardData();
    } catch (e) {
        showUploadStatus(`<p class="text-red-500"><strong>Error:</strong> ${esc(e.message)}</p>`, 'danger');
    }
}

function renderAuditResult(data) {
    const over = data.delta > 0.05;
    const breakdown = (data.breakdown || []).map(line => `
        <div class="flex justify-between">
            <span>${esc(line.label)} <span style="color: var(--text-tertiary)">(${esc(line.detail)})</span></span>
            <span class="font-mono">${inr(line.amount)}</span>
        </div>`).join('');
    const savedNote = data.saved
        ? 'Saved to your audit ledger.'
        : 'Not saved: sign in to keep bills in your own ledger.';

    showUploadStatus(`
        <div class="space-y-2">
            <p class="font-bold text-sm ${over ? 'text-red-500' : 'text-emerald-500'}">
                ${over ? '⚠️ Overcharge found' : '✓ Bill matches the tariff'}
            </p>
            <div class="grid grid-cols-2 gap-2 text-[11px]">
                <div>Provider: <strong>${esc(data.provider)}</strong></div>
                <div>Account: <strong>${esc(data.account)}</strong></div>
                <div>Billing month: <strong>${esc(data.month)}</strong></div>
                <div>Consumption: <strong>${esc(data.units)} ${esc(data.unit)}</strong></div>
                <div>Amount billed: <strong>${inr(data.billed)}</strong></div>
                <div>Due under tariff: <strong class="text-emerald-500">${inr(data.legal)}</strong></div>
                <div>Overcharge: <strong class="${over ? 'text-red-500' : ''}">${inr(data.delta)}</strong></div>
            </div>
            <div class="text-[11px] pt-2 space-y-1 border-t" style="border-color: var(--surface-border-subtle)">
                <p class="font-semibold">Tariff recalculation</p>
                ${breakdown}
            </div>
            <p class="text-[11px] pt-1 border-t" style="border-color: var(--surface-border-subtle)">${esc(data.reason)}</p>
            <p class="text-[11px]" style="color: var(--text-tertiary)">${savedNote}</p>
        </div>`, over ? 'danger' : 'success');
}

// ==========================================================================
// 4. Dashboard, Ledger and Dispute data (/api/dashboard)
// ==========================================================================
let ledgerRecords = [];
let isGuest = true;

function setText(id, text) {
    const el = document.getElementById(id);
    if (el) el.innerText = text;
}

async function fetchDashboardData() {
    try {
        const data = await (await api('/api/dashboard')).json();
        ledgerRecords = data.records;
        isGuest = data.guest;

        const banner = document.getElementById('guestBanner');
        if (banner) banner.classList.toggle('hidden', !data.guest);

        // KPI cards
        setText('kpi-total-bills', data.totalBills + (data.totalBills === 1 ? ' Bill' : ' Bills'));
        setText('kpi-total-sub', data.totalBills ? 'Parsed from PDF and audited' : 'Upload a bill to get started');
        setText('kpi-overcharge', inr(data.totalOvercharge));
        setText('kpi-overcharge-sub', data.overchargedBills
            ? `Across ${data.overchargedBills} overcharged bill${data.overchargedBills === 1 ? '' : 's'}`
            : 'No overcharges found');
        setText('kpi-units', data.latestUnits !== undefined ? `${data.latestUnits.toFixed(1)} ${data.latestUnit}` : '—');
        if (data.surgePercent !== undefined) {
            const sign = data.surgePercent >= 0 ? '+' : '';
            setText('kpi-units-sub', `${data.latestMonth}: ${sign}${data.surgePercent}% vs baseline${data.anomalous ? ' (abnormal)' : ''}`);
        } else {
            setText('kpi-units-sub', data.latestMonth || 'No bills yet');
        }
        const unitsSub = document.getElementById('kpi-units-sub');
        if (unitsSub) unitsSub.style.color = data.anomalous ? 'var(--accent-warning)' : 'var(--text-tertiary)';
        setText('kpi-forecast', data.forecast ? inr(data.forecast.cost) : '—');
        setText('kpi-forecast-sub', data.forecast
            ? `${data.forecast.month}: ${data.forecast.units} ${data.forecast.unit} (R² ${data.forecast.rSquared}%)`
            : 'Needs at least 3 bills');

        renderLedger(data.records);
        renderDisputeTab(data.records);
        updateChartData(data.chart);
    } catch (e) {
        console.error("Dashboard sync error:", e);
    }
}

function renderLedger(records) {
    const tbody = document.getElementById('table-body');
    if (!tbody) return;
    if (records.length === 0) {
        tbody.innerHTML = `<tr><td colspan="9" class="text-center text-xs py-6" style="color: var(--text-tertiary)">
            No bills audited yet. Upload a bill PDF or audit the sample bill.</td></tr>`;
        return;
    }
    // Newest first
    tbody.innerHTML = records.slice().reverse().map(item => {
        const isOver = item.delta > 0.05;
        const deltaBadge = isOver
            ? `<span class="px-2 py-0.5 rounded-full text-xs font-semibold" style="background: var(--accent-danger-bg); color: var(--accent-danger); border: 1px solid var(--accent-danger-border);">+${inr(item.delta)}</span>`
            : `<span class="text-xs" style="color: var(--text-tertiary)">₹0.00</span>`;
        const statusColor = item.severity === 'CRITICAL' ? 'var(--accent-danger)'
            : item.severity === 'WARNING' ? 'var(--accent-warning)' : 'var(--accent-success)';
        const statusText = item.status === 'DISPUTED' ? 'Disputed'
            : item.severity === 'CRITICAL' ? 'Overcharged'
            : item.severity === 'WARNING' ? 'Check billing cycle' : 'OK';
        const actions = [
            isOver ? `<button class="btn-secondary text-[11px] py-1 px-2" onclick="openDispute(${Number(item.id)})">Dispute</button>` : '',
            isGuest ? '' : `<button class="btn-secondary text-[11px] py-1 px-2 text-red-400" onclick="deleteBill(${Number(item.id)})" title="Remove this bill">Delete</button>`
        ].join(' ');
        return `<tr>
            <td class="font-medium" style="color: var(--text-primary)">${esc(item.month)}</td>
            <td class="font-mono text-xs" style="color: var(--text-tertiary)">${esc(item.account)}</td>
            <td><span class="px-2 py-0.5 rounded-full text-[11px] font-semibold" style="background: var(--nav-active-bg); color: var(--accent-primary)">${esc(item.utility)}</span></td>
            <td style="color: var(--text-secondary)">${item.units.toFixed(1)} ${esc(item.unit)}</td>
            <td class="font-semibold" style="color: ${isOver ? 'var(--accent-danger)' : 'var(--text-primary)'}">${inr(item.billed)}</td>
            <td class="font-semibold" style="color: var(--accent-success)">${inr(item.legal)}</td>
            <td>${deltaBadge}</td>
            <td class="text-xs font-medium" style="color: ${statusColor}" title="${esc(item.reason)}">${statusText}</td>
            <td class="whitespace-nowrap">${actions}</td>
        </tr>`;
    }).join('');
}

async function deleteBill(id) {
    if (!confirm('Remove this bill from your ledger?')) return;
    try {
        await api('/api/bills?id=' + id, { method: 'DELETE' });
        fetchDashboardData();
    } catch (e) {
        alert('Could not delete the bill: ' + e.message);
    }
}

// ==========================================================================
// 5. Dispute notice
// ==========================================================================
function renderDisputeTab(records) {
    const container = document.getElementById('disputeContent');
    if (!container) return;
    const disputable = records.filter(r => r.delta > 0.05).reverse();
    if (disputable.length === 0) {
        container.innerHTML = `<p class="text-xs" style="color: var(--text-secondary)">
            None of your audited bills is overcharged, so there is nothing to dispute.</p>`;
        return;
    }
    const previous = document.getElementById('disputeSelect');
    const selectedId = previous ? previous.value : String(disputable[0].id);
    container.innerHTML = `
        <div class="space-y-1 text-xs">
            <label for="disputeSelect" class="font-medium" style="color: var(--text-secondary)">Bill to dispute</label>
            <select id="disputeSelect" onchange="renderDisputeDetails()" class="w-full px-3 py-2 rounded-lg border outline-none text-xs"
                    style="background: var(--surface-bg-subtle); border-color: var(--surface-border); color: var(--text-primary)">
                ${disputable.map(r => `<option value="${Number(r.id)}" ${String(r.id) === selectedId ? 'selected' : ''}>${esc(r.month)} · ${esc(r.account)} · +${inr(r.delta)}</option>`).join('')}
            </select>
        </div>
        <div id="disputeDetails"></div>
        <div class="flex justify-center">
            <button onclick="downloadDispute()" class="btn-primary py-3 px-6 text-sm">
                <span>⚖️</span><span>Open Dispute Notice (PDF)</span>
            </button>
        </div>
        <p id="disputeError" class="hidden text-xs text-red-500 text-center"></p>`;
    renderDisputeDetails();
}

function renderDisputeDetails() {
    const select = document.getElementById('disputeSelect');
    const details = document.getElementById('disputeDetails');
    const record = ledgerRecords.find(r => String(r.id) === select.value);
    if (!record || !details) return;
    const row = (label, value, style = 'color: var(--text-primary)') => `
        <div class="flex justify-between">
            <span style="color: var(--text-secondary)">${label}</span>
            <span class="font-semibold" style="${style}">${value}</span>
        </div>`;
    details.innerHTML = `
        <div class="p-4 rounded-xl border space-y-2 text-xs" style="background: var(--surface-bg-subtle); border-color: var(--surface-border)">
            ${row('Provider', esc(record.provider))}
            ${row('Account', esc(record.account))}
            ${row('Billing month', esc(record.month))}
            ${row('Amount billed', inr(record.billed))}
            ${row('Due under tariff', inr(record.legal))}
            ${row('Contested overcharge', inr(record.delta), 'color: var(--accent-danger)')}
        </div>`;
}

function openDispute(id) {
    switchTab('dispute');
    const select = document.getElementById('disputeSelect');
    if (select) {
        select.value = String(id);
        renderDisputeDetails();
    }
}

async function downloadDispute() {
    const select = document.getElementById('disputeSelect');
    const errorEl = document.getElementById('disputeError');
    errorEl.classList.add('hidden');
    // Open the tab now, inside the click, so the browser does not block it as a pop-up.
    const tab = window.open('', '_blank');
    try {
        const res = await api('/api/dispute-pdf?billId=' + encodeURIComponent(select.value));
        const url = URL.createObjectURL(await res.blob());
        if (tab) tab.location = url; else window.location = url;
        setTimeout(() => URL.revokeObjectURL(url), 60000);
        if (!isGuest) fetchDashboardData(); // the bill is now marked as disputed
    } catch (e) {
        if (tab) tab.close();
        errorEl.innerText = 'Could not generate the notice: ' + e.message;
        errorEl.classList.remove('hidden');
    }
}

// ==========================================================================
// 6. Chart.js visualization
// ==========================================================================
const CHART_COLORS = { actual: '#4f46e5', anomaly: '#ef4444', forecast: '#10b981' };

function chartThemeColors() {
    const isDark = document.documentElement.getAttribute('data-theme') !== 'light';
    return {
        grid: isDark ? 'rgba(255, 255, 255, 0.05)' : 'rgba(0, 0, 0, 0.05)',
        text: isDark ? '#94a3b8' : '#64748b'
    };
}

function initChart() {
    const canvas = document.getElementById('consumptionChart');
    if (!canvas || typeof Chart === 'undefined') return;
    const colors = chartThemeColors();
    myChart = new Chart(canvas.getContext('2d'), {
        type: 'bar',
        data: { labels: [], datasets: [{ label: 'Consumption', data: [], backgroundColor: [], borderRadius: 6 }] },
        options: {
            responsive: true,
            maintainAspectRatio: false,
            plugins: { legend: { display: false } },
            scales: {
                y: { beginAtZero: true, grid: { color: colors.grid }, ticks: { color: colors.text } },
                x: { grid: { display: false }, ticks: { color: colors.text } }
            }
        }
    });
}

function updateChartTheme() {
    if (!myChart) return;
    const colors = chartThemeColors();
    myChart.options.scales.y.grid.color = colors.grid;
    myChart.options.scales.y.ticks.color = colors.text;
    myChart.options.scales.x.ticks.color = colors.text;
    myChart.update('none');
}

function updateChartData(chart) {
    const empty = document.getElementById('chartEmpty');
    if (empty) empty.classList.toggle('hidden', chart.values.length > 0);
    if (!myChart) return;
    myChart.data.labels = chart.labels;
    myChart.data.datasets[0].label = 'Consumption' + (chart.unit ? ` (${chart.unit})` : '');
    myChart.data.datasets[0].data = chart.values;
    myChart.data.datasets[0].backgroundColor = chart.kinds.map(kind => CHART_COLORS[kind]);
    myChart.update();
}

// ==========================================================================
// 7. Anomaly detection & forecast tab
// ==========================================================================
async function runMlDiagnosticsTab() {
    const content = document.getElementById('mlResultsContent');
    if (!content) return;
    content.innerHTML = '<div class="animate-pulse">Computing Z-score and regression...</div>';

    try {
        const data = await (await api('/api/ml-diagnostics')).json();
        let html = '';

        if (!data.ready) {
            html += `<div class="p-4 rounded-xl border" style="background: var(--surface-bg-subtle); border-color: var(--surface-border)">${esc(data.message)}</div>`;
        } else {
            const bad = data.anomalous;
            const sign = data.percentageSurge >= 0 ? '+' : '';
            html += `
            <div class="p-4 rounded-xl border space-y-1" style="background: ${bad ? 'var(--accent-danger-bg)' : 'rgba(16, 185, 129, 0.1)'}; border-color: ${bad ? 'var(--accent-danger-border)' : 'rgba(16, 185, 129, 0.3)'}">
                <p class="font-bold text-sm" style="color: ${bad ? 'var(--accent-danger)' : 'var(--accent-success)'}">Anomaly detection: ${esc(data.severity.replace('_', ' '))}</p>
                <p class="text-[11px]" style="color: var(--text-secondary)">
                    Latest ${esc(data.currentUnits)} ${esc(data.unit)} against a baseline mean of ${esc(data.meanUnits)} ${esc(data.unit)}
                    (${sign}${esc(data.percentageSurge)}%) · Z-score <strong>${esc(data.zScore)}</strong>
                </p>
            </div>
            <div class="p-4 rounded-xl border space-y-1.5" style="background: var(--surface-bg-subtle); border-color: var(--surface-border)">
                <p class="font-bold text-xs" style="color: var(--text-primary)">Findings</p>
                ${data.suggestions.map(s => `<p class="text-[11px]" style="color: var(--text-secondary)">• ${esc(s)}</p>`).join('')}
            </div>`;
        }

        if (data.forecast) {
            const f = data.forecast;
            html += `
            <div class="p-4 rounded-xl border space-y-2" style="background: var(--surface-bg-subtle); border-color: var(--surface-border)">
                <p class="font-bold text-xs" style="color: var(--text-primary)">Linear regression forecast for ${esc(f.month)}</p>
                <div class="grid grid-cols-2 gap-3 text-xs">
                    <div>
                        <span style="color: var(--text-tertiary)">Expected consumption</span>
                        <p class="font-bold text-base" style="color: var(--accent-primary)">${esc(f.units)} ${esc(f.unit)}</p>
                    </div>
                    <div>
                        <span style="color: var(--text-tertiary)">Expected bill under the tariff</span>
                        <p class="font-bold text-base" style="color: var(--accent-primary)">${inr(f.cost)}</p>
                    </div>
                </div>
                <p class="text-[11px]" style="color: var(--text-secondary)">
                    Trend: ${f.slope >= 0 ? '+' : ''}${esc(f.slope)} ${esc(f.unit)} per month · fit R² ${esc(f.rSquared)}% over ${esc(data.billCount)} bills
                </p>
            </div>`;
        }
        content.innerHTML = html;
    } catch (e) {
        content.innerHTML = `<p class="text-red-500">Failed to load diagnostics: ${esc(e.message)}</p>`;
    }
}
