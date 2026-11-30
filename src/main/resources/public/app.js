// ==========================================================================
// BillSnoop front end
// One page, five views. Every number on screen comes from the REST API.
// ==========================================================================

const SESSION_KEY = 'billsnoop-user';
const THEME_KEY = 'billsnoop-theme';

const TABS = {
    dashboard: { title: 'Overview', subtitle: 'Summary of your audited utility bills' },
    upload: { title: 'Upload bill', subtitle: 'Audit a bill PDF against the tariff slabs' },
    ledger: { title: 'Audit ledger', subtitle: 'Every audited bill: billed amount against the tariff calculation' },
    analytics: { title: 'Analysis & forecast', subtitle: 'Abnormal usage check and next month\'s forecast' },
    dispute: { title: 'Dispute notice', subtitle: 'Generate a printable letter for an overcharged bill' }
};

let myChart = null;
let lastChart = null;          // the chart series last received, kept so a theme change can recolour it
let currentTab = 'dashboard';
let currentAuthMode = 'login'; // 'login' or 'register'
let ledgerRecords = [];
let ledgerFilter = 'all';
let isGuest = true;

const $ = id => document.getElementById(id);

document.addEventListener('DOMContentLoaded', () => {
    bindEvents();
    applyTheme(document.documentElement.getAttribute('data-theme') || 'light');
    checkAuthState();
    initChart();
    const fromHash = location.hash.replace('#', '');
    switchTab(TABS[fromHash] ? fromHash : 'dashboard');
    fetchDashboardData();
});

// ==========================================================================
// Shared helpers
// ==========================================================================

// Escapes text taken from bills or the server before it goes into innerHTML.
function esc(value) {
    return String(value ?? '').replace(/[&<>"']/g, c => (
        { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]
    ));
}

function inr(amount) {
    return '₹' + Number(amount).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

function icon(name) {
    return `<svg class="icon" aria-hidden="true"><use href="#i-${name}"/></svg>`;
}

function getSession() {
    try {
        return JSON.parse(localStorage.getItem(SESSION_KEY));
    } catch (e) {
        return null;
    }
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

function toast(message, type = 'success') {
    const el = document.createElement('div');
    el.className = 'toast toast-' + type;
    el.innerHTML = icon(type === 'error' ? 'alert' : 'check') + `<span>${esc(message)}</span>`;
    $('toasts').appendChild(el);
    setTimeout(() => el.remove(), 3800);
}

// A small replacement for window.confirm that matches the rest of the interface.
function confirmAction(title, text, okLabel) {
    return new Promise(resolve => {
        $('confirmTitle').innerText = title;
        $('confirmText').innerText = text;
        $('confirmOk').innerText = okLabel;
        $('confirmModal').classList.remove('hidden');
        $('confirmCancel').focus();
        const finish = answer => {
            $('confirmModal').classList.add('hidden');
            $('confirmOk').onclick = null;
            $('confirmCancel').onclick = null;
            resolve(answer);
        };
        $('confirmOk').onclick = () => finish(true);
        $('confirmCancel').onclick = () => finish(false);
    });
}

function bindEvents() {
    document.querySelectorAll('.nav-item[data-tab]').forEach(btn => {
        btn.addEventListener('click', () => switchTab(btn.dataset.tab));
    });
    $('themeBtn').addEventListener('click', toggleTheme);
    $('authBtn').addEventListener('click', openAuthModal);
    $('bannerAuthBtn').addEventListener('click', openAuthModal);
    $('logoutBtn').addEventListener('click', logoutUser);
    $('menuBtn').addEventListener('click', () => toggleSidebar(true));
    $('sidebarClose').addEventListener('click', () => toggleSidebar(false));
    $('scrim').addEventListener('click', () => toggleSidebar(false));
    $('topUploadBtn').addEventListener('click', () => switchTab('upload'));
    $('refreshBtn').addEventListener('click', async () => {
        await fetchDashboardData();
        toast('Data refreshed');
    });

    // Sign in / register
    $('authClose').addEventListener('click', closeAuthModal);
    $('authModal').addEventListener('click', e => { if (e.target === $('authModal')) closeAuthModal(); });
    $('authTabLogin').addEventListener('click', () => switchAuthTab('login'));
    $('authTabRegister').addEventListener('click', () => switchAuthTab('register'));
    $('authForm').addEventListener('submit', handleAuthSubmit);
    $('passwordToggle').addEventListener('click', () => {
        const input = $('authInput-password');
        const show = input.type === 'password';
        input.type = show ? 'text' : 'password';
        $('passwordToggle').setAttribute('aria-label', show ? 'Hide password' : 'Show password');
    });

    // Upload
    const dropzone = $('dropzone');
    dropzone.addEventListener('click', () => $('fileInput').click());
    dropzone.addEventListener('keydown', e => {
        if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); $('fileInput').click(); }
    });
    ['dragenter', 'dragover', 'dragleave', 'drop'].forEach(name => {
        dropzone.addEventListener(name, e => { e.preventDefault(); e.stopPropagation(); });
    });
    ['dragenter', 'dragover'].forEach(name => dropzone.addEventListener(name, () => dropzone.classList.add('dragover')));
    ['dragleave', 'drop'].forEach(name => dropzone.addEventListener(name, () => dropzone.classList.remove('dragover')));
    dropzone.addEventListener('drop', e => {
        if (e.dataTransfer.files.length > 0) uploadPdfFile(e.dataTransfer.files[0]);
    });
    $('fileInput').addEventListener('change', e => {
        if (e.target.files.length > 0) uploadPdfFile(e.target.files[0]);
        e.target.value = ''; // allow selecting the same file again
    });
    $('sampleBtn').addEventListener('click', triggerSampleAudit);

    // Ledger search and filter
    $('ledgerSearch').addEventListener('input', renderLedger);
    document.querySelectorAll('.seg[data-filter]').forEach(btn => {
        btn.addEventListener('click', () => {
            ledgerFilter = btn.dataset.filter;
            document.querySelectorAll('.seg[data-filter]').forEach(b => b.classList.toggle('active', b === btn));
            renderLedger();
        });
    });

    // Buttons created later (inside tables and results) are handled here.
    document.addEventListener('click', e => {
        const el = e.target.closest('[data-goto], [data-dispute], [data-delete]');
        if (!el) return;
        if (el.dataset.goto) switchTab(el.dataset.goto);
        if (el.dataset.dispute) openDispute(el.dataset.dispute);
        if (el.dataset.delete) deleteBill(el.dataset.delete);
    });

    document.addEventListener('keydown', e => {
        if (e.key !== 'Escape') return;
        if (!$('authModal').classList.contains('hidden')) closeAuthModal();
        toggleSidebar(false);
    });
    window.addEventListener('hashchange', () => {
        const tab = location.hash.replace('#', '');
        if (TABS[tab] && tab !== currentTab) switchTab(tab);
    });
}

// ==========================================================================
// Navigation and theme
// ==========================================================================
function switchTab(tabId) {
    if (!TABS[tabId]) return;
    currentTab = tabId;
    Object.keys(TABS).forEach(id => { $('tab-' + id).hidden = id !== tabId; });
    document.querySelectorAll('.nav-item[data-tab]').forEach(btn => {
        if (btn.dataset.tab === tabId) btn.setAttribute('aria-current', 'page');
        else btn.removeAttribute('aria-current');
    });
    $('pageTitle').innerText = TABS[tabId].title;
    $('pageSubtitle').innerText = TABS[tabId].subtitle;
    document.title = TABS[tabId].title + ' · BillSnoop';
    if (location.hash !== '#' + tabId) history.replaceState(null, '', '#' + tabId);
    toggleSidebar(false);
    window.scrollTo(0, 0);

    if (tabId === 'analytics') {
        if (myChart) myChart.resize();
        runMlDiagnosticsTab();
    }
}

function toggleSidebar(open) {
    $('sidebar').classList.toggle('open', open);
    $('scrim').classList.toggle('open', open);
}

function toggleTheme() {
    const next = document.documentElement.getAttribute('data-theme') === 'dark' ? 'light' : 'dark';
    try { localStorage.setItem(THEME_KEY, next); } catch (e) { /* storage unavailable */ }
    applyTheme(next);
}

function applyTheme(theme) {
    document.documentElement.setAttribute('data-theme', theme);
    // The button names the theme it switches to.
    $('themeIconUse').setAttribute('href', theme === 'dark' ? '#i-sun' : '#i-moon');
    $('themeText').innerText = theme === 'dark' ? 'Light mode' : 'Dark mode';
    if (myChart) applyChartColors();
}

// ==========================================================================
// Sign in, register, sign out
// ==========================================================================
function checkAuthState() {
    const user = getSession();
    const signedIn = Boolean(user && user.token);
    $('authBtn').classList.toggle('hidden', signedIn);
    $('accountBox').classList.toggle('hidden', !signedIn);
    if (signedIn) {
        const name = user.name || user.email || 'User';
        $('userNameDisplay').innerText = name;
        $('userEmailDisplay').innerText = user.email || '';
        $('userInitials').innerText = name.split(/\s+/).map(part => part[0]).slice(0, 2).join('').toUpperCase();
    }
}

function openAuthModal() {
    toggleSidebar(false);
    $('authModal').classList.remove('hidden');
    switchAuthTab('login');
    $('authInput-email').focus();
}

function closeAuthModal() {
    $('authModal').classList.add('hidden');
    $('authFeedback').classList.add('hidden');
}

function switchAuthTab(mode) {
    currentAuthMode = mode;
    const register = mode === 'register';
    $('authTabLogin').classList.toggle('active', !register);
    $('authTabRegister').classList.toggle('active', register);
    $('authTabLogin').setAttribute('aria-selected', String(!register));
    $('authTabRegister').setAttribute('aria-selected', String(register));
    $('authFieldGroup-name').classList.toggle('hidden', !register);
    $('authFieldGroup-address').classList.toggle('hidden', !register);
    $('authSubmitBtn').innerText = register ? 'Create account' : 'Sign in';
    $('authModalTitle').innerText = register ? 'Create your account' : 'Sign in to BillSnoop';
    $('authInput-password').setAttribute('autocomplete', register ? 'new-password' : 'current-password');
    $('authFeedback').classList.add('hidden');
}

function showAuthError(message) {
    $('authFeedback').innerText = message;
    $('authFeedback').classList.remove('hidden');
    $('authSubmitBtn').disabled = false;
    $('authSubmitBtn').innerText = currentAuthMode === 'register' ? 'Create account' : 'Sign in';
}

async function handleAuthSubmit(event) {
    event.preventDefault();
    const email = $('authInput-email').value.trim();
    const password = $('authInput-password').value;
    const name = $('authInput-name').value.trim();
    const address = $('authInput-address').value.trim();
    const register = currentAuthMode === 'register';

    // Check the form in the browser first; the server checks again.
    if (register && name.length < 2) return showAuthError('Please enter your full name.');
    if (register && !/^[a-zA-Z\s.'-]+$/.test(name)) return showAuthError('Name may contain only letters and spaces.');
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) return showAuthError('Please enter a valid email address.');
    if (password.length < 6) return showAuthError('Password must be at least 6 characters long.');

    $('authFeedback').classList.add('hidden');
    $('authSubmitBtn').disabled = true;
    $('authSubmitBtn').innerText = register ? 'Creating account…' : 'Signing in…';

    try {
        const response = await fetch(register ? '/api/auth/register' : '/api/auth/login', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(register ? { name, email, password, address } : { email, password })
        });
        const data = await response.json();
        if (!response.ok || !data.token) throw new Error(data.error || 'Authentication failed');

        localStorage.setItem(SESSION_KEY, JSON.stringify({
            token: data.token, userId: data.userId, name: data.name, email: data.email
        }));
        $('authForm').reset();
        $('authSubmitBtn').disabled = false;
        closeAuthModal();
        checkAuthState();
        fetchDashboardData();
        toast(register ? 'Account created. Welcome, ' + data.name + '.' : 'Signed in as ' + data.name + '.');
    } catch (err) {
        showAuthError(err.message);
    }
}

async function logoutUser() {
    try {
        await api('/api/auth/logout', { method: 'POST' });
    } catch (e) { /* the local session is cleared either way */ }
    localStorage.removeItem(SESSION_KEY);
    checkAuthState();
    fetchDashboardData();
    toast('Signed out.');
}

// ==========================================================================
// Upload and audit result
// ==========================================================================
function showUploadStatus(html) {
    $('uploadStatus').innerHTML = html;
}

function showUploadError(message) {
    showUploadStatus(`
        <div class="verdict verdict-danger">${icon('alert')}
            <div><strong>The bill could not be audited</strong><span>${esc(message)}</span></div>
        </div>
        <p class="note note-muted">Check that the file is a text-based PDF bill with the billing month, units and amount due printed on it.</p>`);
}

async function uploadPdfFile(file) {
    const isPdf = file && (file.type === 'application/pdf' || /\.pdf$/i.test(file.name));
    if (!isPdf) {
        showUploadError('Please choose a PDF file (.pdf).');
        return;
    }
    showUploadStatus(`<div class="loading"><span class="spinner"></span>Reading <strong>${esc(file.name)}</strong> and recalculating the tariff…</div>`);
    try {
        const res = await api('/api/upload-audit', {
            method: 'POST',
            headers: { 'Content-Type': 'application/pdf' },
            body: file
        });
        renderAuditResult(await res.json());
        fetchDashboardData();
    } catch (e) {
        showUploadError(e.message);
    }
}

async function triggerSampleAudit() {
    showUploadStatus('<div class="loading"><span class="spinner"></span>Auditing the sample bill…</div>');
    try {
        const res = await api('/api/audit-sample', { method: 'POST' });
        renderAuditResult(await res.json());
        fetchDashboardData();
    } catch (e) {
        showUploadError(e.message);
    }
}

function renderAuditResult(data) {
    const over = data.delta > 0.05;
    const warning = !over && data.severity === 'WARNING';
    const tone = over ? 'danger' : warning ? 'warning' : 'ok';
    const headline = over ? 'Overcharged by ' + inr(data.delta)
        : warning ? 'Amount is correct, but check the billing cycle'
        : 'The bill matches the tariff';
    const detail = over ? 'The billed amount is higher than the tariff calculation.'
        : warning ? 'A cycle longer than a month can push usage into a higher slab.'
        : 'The billed amount equals the tariff calculation.';

    const highest = Math.max(data.billed, data.legal, 1);
    const lines = (data.breakdown || []).map(line => `
        <li><span>${esc(line.label)}<small>${esc(line.detail)}</small></span><b>${inr(line.amount)}</b></li>`).join('');

    const actions = [];
    if (data.saved) actions.push(`<button class="btn btn-secondary btn-sm" data-goto="ledger">View in ledger</button>`);
    if (data.saved && over) actions.push(`<button class="btn btn-primary btn-sm" data-dispute="${Number(data.id)}">${icon('scale')}Dispute this bill</button>`);

    showUploadStatus(`
        <div class="verdict verdict-${tone}">${icon(tone === 'ok' ? 'check' : 'alert')}
            <div><strong>${headline}</strong><span>${detail}</span></div>
        </div>
        <dl class="facts">
            <div><dt>Provider</dt><dd>${esc(data.provider)}</dd></div>
            <div><dt>Account</dt><dd>${esc(data.account)}</dd></div>
            <div><dt>Billing month</dt><dd>${esc(data.month)} · ${esc(data.billingDays)} days</dd></div>
            <div><dt>Consumption</dt><dd>${esc(data.units)} ${esc(data.unit)}</dd></div>
        </dl>
        <div class="compare">
            <div class="compare-row"><span>Billed</span>
                <div class="bar bar-billed ${over ? '' : 'is-ok'}"><i style="width:${(data.billed / highest * 100).toFixed(1)}%"></i></div><b>${inr(data.billed)}</b></div>
            <div class="compare-row"><span>Due under tariff</span>
                <div class="bar bar-due"><i style="width:${(data.legal / highest * 100).toFixed(1)}%"></i></div><b>${inr(data.legal)}</b></div>
        </div>
        <p class="section-label">Tariff recalculation</p>
        <ul class="lines">${lines}<li><span>Due under the tariff</span><b>${inr(data.legal)}</b></li></ul>
        <p class="note">${esc(data.reason)}</p>
        <p class="note note-muted">${data.saved ? 'Saved to your audit ledger.' : 'Not saved. Sign in to keep bills in your own ledger.'}</p>
        ${actions.length ? `<div class="row-actions">${actions.join('')}</div>` : ''}`);
}

// ==========================================================================
// Dashboard, ledger and dispute data (/api/dashboard)
// ==========================================================================
async function fetchDashboardData() {
    try {
        const data = await (await api('/api/dashboard')).json();
        ledgerRecords = data.records;
        isGuest = data.guest;
        $('guestBanner').classList.toggle('hidden', !data.guest);

        renderKpis(data);
        renderRecent();
        renderLedger();
        renderDisputeTab();
        updateChartData(data.chart);
        if (currentTab === 'analytics') runMlDiagnosticsTab();

        const overcharged = data.records.filter(r => r.delta > 0.05).length;
        $('navLedgerCount').innerText = data.records.length || '';
        $('navDisputeCount').innerText = overcharged || '';
    } catch (e) {
        toast('Could not load your data: ' + e.message, 'error');
    }
}

function renderKpis(data) {
    const bills = data.totalBills;
    $('kpi-total-bills').innerText = bills + (bills === 1 ? ' Bill' : ' Bills');
    $('kpi-total-sub').innerText = bills ? 'Parsed from PDF and audited' : 'Upload a bill to get started';

    $('kpi-overcharge').innerText = inr(data.totalOvercharge);
    $('kpi-overcharge-sub').innerText = data.overchargedBills
        ? `Across ${data.overchargedBills} overcharged bill${data.overchargedBills === 1 ? '' : 's'}`
        : 'No overcharges found';
    $('kpiOverchargeCard').classList.toggle('is-danger', data.totalOvercharge > 0.05);

    $('kpi-units').innerText = data.latestUnits !== undefined ? `${data.latestUnits.toFixed(1)} ${data.latestUnit}` : '—';
    if (data.surgePercent !== undefined) {
        const sign = data.surgePercent >= 0 ? '+' : '';
        $('kpi-units-sub').innerText = `${data.latestMonth}: ${sign}${data.surgePercent}% vs baseline${data.anomalous ? ', abnormal' : ''}`;
    } else {
        $('kpi-units-sub').innerText = data.latestMonth || 'No bills yet';
    }
    $('kpiUsageCard').classList.toggle('is-warning', Boolean(data.anomalous));

    $('kpi-forecast').innerText = data.forecast ? inr(data.forecast.cost) : '—';
    $('kpi-forecast-sub').innerText = data.forecast
        ? `${data.forecast.month}: ${data.forecast.units} ${data.forecast.unit}`
        : 'Needs at least 3 bills';
}

function statusPill(record) {
    if (record.status === 'DISPUTED') return '<span class="pill pill-info">Disputed</span>';
    if (record.severity === 'CRITICAL') return '<span class="pill pill-danger">Overcharged</span>';
    if (record.severity === 'WARNING') return '<span class="pill pill-warning">Check cycle</span>';
    return '<span class="pill pill-ok">Correct</span>';
}

function renderRecent() {
    const recent = ledgerRecords.slice(-5).reverse();
    if (recent.length === 0) {
        $('recentBody').innerHTML = `<tr class="empty-row"><td colspan="5">No bills audited yet. Upload a bill or audit the sample bill.</td></tr>`;
        return;
    }
    $('recentBody').innerHTML = recent.map(r => `<tr>
        <td class="strong">${esc(r.month)}</td>
        <td><span class="tag">${esc(r.utility)}</span></td>
        <td class="num ${r.delta > 0.05 ? 'neg' : ''}">${inr(r.billed)}</td>
        <td class="num">${inr(r.legal)}</td>
        <td>${statusPill(r)}</td>
    </tr>`).join('');
}

function renderLedger() {
    const query = $('ledgerSearch').value.trim().toLowerCase();
    const rows = ledgerRecords.slice().reverse().filter(r => {
        const over = r.delta > 0.05;
        if (ledgerFilter === 'over' && !over) return false;
        if (ledgerFilter === 'ok' && over) return false;
        return !query || (r.month + ' ' + r.account + ' ' + r.utility).toLowerCase().includes(query);
    });

    const billed = ledgerRecords.reduce((sum, r) => sum + r.billed, 0);
    const overcharge = ledgerRecords.reduce((sum, r) => sum + r.delta, 0);
    $('ledgerSummary').innerText = ledgerRecords.length
        ? `${ledgerRecords.length} bills · ${inr(billed)} billed · ${inr(overcharge)} overcharged`
        : 'No bills audited yet';

    if (rows.length === 0) {
        const message = ledgerRecords.length ? 'No bills match this search or filter.'
            : 'No bills audited yet. Upload a bill PDF or audit the sample bill.';
        $('table-body').innerHTML = `<tr class="empty-row"><td colspan="9">${message}</td></tr>`;
        return;
    }
    $('table-body').innerHTML = rows.map(r => {
        const over = r.delta > 0.05;
        const actions = [
            over ? `<button class="btn btn-secondary btn-sm" data-dispute="${Number(r.id)}">Dispute</button>` : '',
            isGuest ? '' : `<button class="btn btn-ghost btn-sm" data-delete="${Number(r.id)}" aria-label="Delete the ${esc(r.month)} bill">${icon('trash')}</button>`
        ].join('');
        return `<tr title="${esc(r.reason)}">
            <td class="strong">${esc(r.month)}</td>
            <td class="mono">${esc(r.account)}</td>
            <td><span class="tag">${esc(r.utility)}</span></td>
            <td class="num">${r.units.toFixed(1)} ${esc(r.unit)}</td>
            <td class="num strong">${inr(r.billed)}</td>
            <td class="num">${inr(r.legal)}</td>
            <td class="num ${over ? 'neg' : 'muted'}">${over ? '+' + inr(r.delta) : '—'}</td>
            <td>${statusPill(r)}</td>
            <td class="actions">${actions}</td>
        </tr>`;
    }).join('');
}

async function deleteBill(id) {
    const record = ledgerRecords.find(r => String(r.id) === String(id));
    const ok = await confirmAction('Delete this bill?',
        `The ${record ? record.month : ''} bill and its audit result will be removed from your ledger.`, 'Delete');
    if (!ok) return;
    try {
        await api('/api/bills?id=' + encodeURIComponent(id), { method: 'DELETE' });
        await fetchDashboardData();
        toast('Bill deleted.');
    } catch (e) {
        toast('Could not delete the bill: ' + e.message, 'error');
    }
}

// ==========================================================================
// Dispute notice
// ==========================================================================
function renderDisputeTab() {
    const disputable = ledgerRecords.filter(r => r.delta > 0.05).reverse();
    if (disputable.length === 0) {
        $('disputeContent').innerHTML = `<div class="empty">${icon('check')}<p>None of your audited bills is overcharged, so there is nothing to dispute.</p></div>`;
        return;
    }
    const previous = $('disputeSelect');
    const stillThere = previous && disputable.some(r => String(r.id) === previous.value);
    const selectedId = stillThere ? previous.value : String(disputable[0].id);

    $('disputeContent').innerHTML = `
        <div class="field">
            <label for="disputeSelect">Bill to dispute</label>
            <select id="disputeSelect">
                ${disputable.map(r => `<option value="${Number(r.id)}" ${String(r.id) === selectedId ? 'selected' : ''}>${esc(r.month)} · ${esc(r.account)} · +${inr(r.delta)}</option>`).join('')}
            </select>
        </div>
        <dl class="summary" id="disputeDetails"></dl>
        <button class="btn btn-primary btn-block" id="disputeBtn">${icon('file')}Open dispute notice (PDF)</button>
        <p class="form-error hidden" id="disputeError" role="alert" style="margin-top:14px"></p>`;
    $('disputeSelect').addEventListener('change', renderDisputeDetails);
    $('disputeBtn').addEventListener('click', downloadDispute);
    renderDisputeDetails();
}

function renderDisputeDetails() {
    const record = ledgerRecords.find(r => String(r.id) === $('disputeSelect').value);
    if (!record) return;
    const row = (label, value) => `<div><dt>${label}</dt><dd>${value}</dd></div>`;
    $('disputeDetails').innerHTML =
        row('Provider', esc(record.provider)) +
        row('Account', esc(record.account)) +
        row('Billing month', esc(record.month)) +
        row('Amount billed', inr(record.billed)) +
        row('Due under tariff', inr(record.legal)) +
        row('Credit to request', inr(record.delta));
}

function openDispute(id) {
    switchTab('dispute');
    const select = $('disputeSelect');
    if (select) {
        select.value = String(id);
        renderDisputeDetails();
    }
}

async function downloadDispute() {
    const errorEl = $('disputeError');
    errorEl.classList.add('hidden');
    // Open the tab now, inside the click, so the browser does not block it as a pop-up.
    const tab = window.open('', '_blank');
    try {
        const res = await api('/api/dispute-pdf?billId=' + encodeURIComponent($('disputeSelect').value));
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
// Chart
// ==========================================================================
function token(name) {
    return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
}

function initChart() {
    const canvas = $('consumptionChart');
    if (!canvas || typeof Chart === 'undefined') return;
    Chart.defaults.font.family = token('--font');
    Chart.defaults.font.size = 12.5;
    myChart = new Chart(canvas.getContext('2d'), {
        type: 'bar',
        data: { labels: [], datasets: [{ label: 'Consumption', data: [], borderRadius: 7, maxBarThickness: 64 }] },
        options: {
            responsive: true,
            maintainAspectRatio: false,
            plugins: {
                legend: { display: false },
                tooltip: {
                    padding: 10,
                    callbacks: {
                        label: ctx => {
                            const unit = lastChart && lastChart.unit ? ' ' + lastChart.unit : '';
                            const kind = lastChart ? lastChart.kinds[ctx.dataIndex] : 'actual';
                            const note = kind === 'forecast' ? ' (forecast)' : kind === 'anomaly' ? ' (abnormal)' : '';
                            return ctx.parsed.y + unit + note;
                        }
                    }
                }
            },
            scales: {
                y: { beginAtZero: true, border: { display: false }, title: { display: true, text: '' } },
                x: { grid: { display: false }, border: { display: false }, ticks: { maxRotation: 0, autoSkip: false } }
            }
        }
    });
    applyChartColors();
}

// Reads the colours from the CSS tokens, so the chart follows the light or dark theme.
function applyChartColors() {
    if (!myChart) return;
    const kinds = lastChart ? lastChart.kinds : [];
    const forecast = token('--chart-forecast');
    const colours = { actual: token('--chart-actual'), anomaly: token('--chart-anomaly'), forecast: forecast + '55' };
    const dataset = myChart.data.datasets[0];
    dataset.backgroundColor = kinds.map(kind => colours[kind]);
    dataset.borderColor = kinds.map(kind => kind === 'forecast' ? forecast : 'transparent');
    dataset.borderWidth = kinds.map(kind => kind === 'forecast' ? 2 : 0);

    const text = token('--text-3');
    myChart.options.scales.y.grid.color = token('--border');
    myChart.options.scales.y.ticks.color = text;
    myChart.options.scales.x.ticks.color = text;
    myChart.options.scales.y.title.color = text;
    myChart.update('none');
}

function updateChartData(chart) {
    lastChart = chart;
    $('chartEmpty').classList.toggle('hidden', chart.values.length > 0);
    $('consumptionChart').classList.toggle('hidden', chart.values.length === 0);
    $('chartSubtitle').innerText = chart.unit ? `Units billed each month, in ${chart.unit}` : 'Units billed each month';
    if (!myChart) return;
    // A forecast label is split over two lines so the axis labels stay level.
    myChart.data.labels = chart.labels.map(label => label.endsWith(' (forecast)') ? [label.replace(' (forecast)', ''), '(forecast)'] : label);
    myChart.data.datasets[0].data = chart.values;
    myChart.options.scales.y.title.text = chart.unit || '';
    applyChartColors();
}

// ==========================================================================
// Anomaly check and forecast (/api/ml-diagnostics)
// ==========================================================================
async function runMlDiagnosticsTab() {
    const content = $('mlResultsContent');
    if (!content.innerHTML) {
        content.innerHTML = '<div class="card"><div class="loading"><span class="spinner"></span>Checking the latest month against your history…</div></div>';
    }
    try {
        const data = await (await api('/api/ml-diagnostics')).json();
        const stat = (label, value, small) => `<div class="stat"><dt>${label}</dt><dd>${value}${small ? `<small>${small}</small>` : ''}</dd></div>`;
        let html = '';

        if (!data.ready) {
            html += `<div class="card">
                <div class="card-head"><div><h2>Abnormal usage check</h2><p>Z-score of the latest month against earlier bills</p></div></div>
                <div class="verdict verdict-info">${icon('info')}<div><strong>Not enough bills yet</strong><span>${esc(data.message)}</span></div></div>
            </div>`;
        } else {
            const bad = data.anomalous;
            const sign = data.percentageSurge >= 0 ? '+' : '';
            html += `<div class="card">
                <div class="card-head"><div><h2>Abnormal usage check</h2><p>Z-score of the latest month against earlier bills</p></div></div>
                <div class="verdict verdict-${bad ? 'danger' : 'ok'}">${icon(bad ? 'alert' : 'check')}
                    <div><strong>${bad ? esc(data.severity.replace('_', ' ').toLowerCase().replace(/^./, c => c.toUpperCase())) + ' detected' : 'Usage is within the normal range'}</strong>
                    <span>${bad ? 'The latest month is far above your usual consumption.' : 'The latest month is in line with your earlier bills.'}</span></div>
                </div>
                <dl class="stats">
                    ${stat('Latest usage', esc(data.currentUnits), esc(data.unit))}
                    ${stat('Baseline mean', esc(data.meanUnits), esc(data.unit))}
                    ${stat('Change vs baseline', sign + esc(data.percentageSurge) + '%')}
                    ${stat('Z-score', esc(data.zScore), '1.75 = surge, 2.50 = spike')}
                </dl>
                <p class="section-label" style="margin-top:18px">Findings</p>
                <ul class="findings">${data.suggestions.map(s => `<li>${esc(s)}</li>`).join('')}</ul>
            </div>`;
        }

        if (data.forecast) {
            const f = data.forecast;
            html += `<div class="card">
                <div class="card-head"><div><h2>Forecast for ${esc(f.month)}</h2><p>Linear regression over ${esc(data.billCount)} bills, priced with the tariff</p></div></div>
                <dl class="stats">
                    ${stat('Expected consumption', esc(f.units), esc(f.unit))}
                    ${stat('Expected bill', inr(f.cost))}
                    ${stat('Trend', (f.slope >= 0 ? '+' : '') + esc(f.slope), esc(f.unit) + ' per month')}
                    ${stat('Fit (R²)', esc(f.rSquared) + '%', 'higher means a steadier trend')}
                </dl>
            </div>`;
        }
        content.innerHTML = html;
    } catch (e) {
        content.innerHTML = `<div class="card"><div class="verdict verdict-danger">${icon('alert')}<div><strong>Could not load the analysis</strong><span>${esc(e.message)}</span></div></div></div>`;
    }
}
