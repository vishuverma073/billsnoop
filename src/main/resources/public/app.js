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
    fetchDashboardData();
    initChart();
});

// ==========================================================================
// Authentication State & Modal Controls
// ==========================================================================
function checkAuthState() {
    const userJson = localStorage.getItem('billsnoop-user');
    const authBtn = document.getElementById('authBtn');
    const userBadge = document.getElementById('userProfileBadge');
    const userNameDisplay = document.getElementById('userNameDisplay');

    if (userJson) {
        try {
            const user = JSON.parse(userJson);
            if (authBtn) authBtn.classList.add('hidden');
            if (userBadge) userBadge.classList.remove('hidden');
            if (userNameDisplay) userNameDisplay.innerText = user.name || user.email;
        } catch (e) {
            localStorage.removeItem('billsnoop-user');
        }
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
    feedback.innerText = 'Verifying credentials with database...';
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

        if (!response.ok || !data.success) {
            throw new Error(data.error || "Authentication failed");
        }

        feedback.style.background = 'rgba(16, 185, 129, 0.12)';
        feedback.style.color = 'var(--accent-success)';
        feedback.innerText = data.message || "Success!";

        // Save session in localStorage
        localStorage.setItem('billsnoop-user', JSON.stringify({
            userId: data.userId,
            name: data.name,
            email: data.email
        }));

        setTimeout(() => {
            closeAuthModal();
            checkAuthState();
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
        feedback.innerHTML = `<span>⚠️ ${message}</span>`;
    }
    if (submitBtn) {
        submitBtn.disabled = false;
    }
}

function logoutUser() {
    localStorage.removeItem('billsnoop-user');
    checkAuthState();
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
            subtitleEl.innerText = "Real-time summary of audited utility statements and tariff reconciliation";
            break;
        case 'upload':
            titleEl.innerText = "Upload & Audit Bill";
            subtitleEl.innerText = "Ingest utility statements via Apache PDFBox for automated forensic audit";
            break;
        case 'ledger':
            titleEl.innerText = "Statutory Reconciliation Ledger";
            subtitleEl.innerText = "Line-by-line verification against state regulatory commission approved tariff slabs";
            break;
        case 'analytics':
            titleEl.innerText = "Predictive Intelligence & Forecaster";
            subtitleEl.innerText = "OLS regression forward forecasting & weather-normalized statistical anomaly detection";
            if (myChart) myChart.resize();
            break;
        case 'dispute':
            titleEl.innerText = "Formal Legal Dispute Notice";
            subtitleEl.innerText = "Generate statutory grievance letters citing tariff commission directives";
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
// 3. User PDF Drag-and-Drop & Upload
// ==========================================================================
function initDragAndDrop() {
    const dropzone = document.getElementById('dropzone');
    if (!dropzone) return;

    ['dragenter', 'dragover', 'dragleave', 'drop'].forEach(eventName => {
        dropzone.addEventListener(eventName, preventDefaults, false);
    });

    function preventDefaults(e) {
        e.preventDefault();
        e.stopPropagation();
    }

    ['dragenter', 'dragover'].forEach(eventName => {
        dropzone.addEventListener(eventName, () => dropzone.classList.add('dragover'), false);
    });

    ['dragleave', 'drop'].forEach(eventName => {
        dropzone.addEventListener(eventName, () => dropzone.classList.remove('dragover'), false);
    });

    dropzone.addEventListener('drop', (e) => {
        const dt = e.dataTransfer;
        const files = dt.files;
        if (files.length > 0) {
            uploadPdfFile(files[0]);
        }
    });
}

function handleFileSelect(event) {
    const files = event.target.files;
    if (files.length > 0) {
        uploadPdfFile(files[0]);
    }
}

async function uploadPdfFile(file) {
    if (!file || file.type !== 'application/pdf') {
        alert("Please select a valid PDF file (.pdf)");
        return;
    }

    const statusEl = document.getElementById('uploadStatus');
    statusEl.classList.remove('hidden');
    statusEl.style.background = 'var(--nav-active-bg)';
    statusEl.style.border = '1px solid var(--accent-primary)';
    statusEl.style.color = 'var(--text-primary)';
    statusEl.innerHTML = `
        <div class="flex items-center space-x-2">
            <span class="animate-spin text-sm">⏳</span>
            <span>Parsing <strong>${file.name}</strong> via Apache PDFBox &amp; calculating tariff reconciliation...</span>
        </div>
    `;

    try {
        const res = await fetch('/api/upload-audit', {
            method: 'POST',
            body: file
        });

        if (!res.ok) {
            const err = await res.json();
            throw new Error(err.error || "Upload failed");
        }

        const data = await res.json();

        statusEl.style.background = data.delta > 0.05 ? 'var(--accent-danger-bg)' : 'rgba(16, 185, 129, 0.1)';
        statusEl.style.borderColor = data.delta > 0.05 ? 'var(--accent-danger-border)' : 'rgba(16, 185, 129, 0.3)';
        statusEl.innerHTML = `
            <div class="space-y-2">
                <p class="font-bold text-sm ${data.delta > 0.05 ? 'text-red-500' : 'text-emerald-500'}">
                    ${data.delta > 0.05 ? '⚠️ Tariff Discrepancy Found!' : '✓ Bill Reconciled Lawfully'}
                </p>
                <div class="grid grid-cols-2 gap-2 text-[11px]">
                    <div>Account: <strong>${data.account}</strong></div>
                    <div>Cycle: <strong>${data.month}</strong></div>
                    <div>Units Invoiced: <strong>${data.units} kWh</strong></div>
                    <div>Amount Billed: <strong>₹${data.billed.toFixed(2)}</strong></div>
                    <div>Statutory Due: <strong class="text-emerald-500">₹${data.legal.toFixed(2)}</strong></div>
                    <div>Overcharge Delta: <strong class="text-red-500">₹${data.delta.toFixed(2)}</strong></div>
                </div>
                <p class="text-[11px] pt-1 border-t" style="border-color: var(--surface-border-subtle)">
                    Reason: ${data.reason}
                </p>
            </div>
        `;

        // Refresh dashboard tables
        fetchDashboardData();

    } catch (e) {
        statusEl.style.background = 'var(--accent-danger-bg)';
        statusEl.style.borderColor = 'var(--accent-danger-border)';
        statusEl.innerHTML = `<p class="text-red-500"><strong>Error:</strong> ${e.message}</p>`;
    }
}

// ==========================================================================
// 4. REST Backend Communication (/api/dashboard)
// ==========================================================================
async function fetchDashboardData() {
    try {
        const response = await fetch('/api/dashboard');
        if (!response.ok) throw new Error("Failed to reach backend");
        const data = await response.json();

        // Update KPIs
        const totalBillsEl = document.getElementById('kpi-total-bills');
        const overchargeEl = document.getElementById('kpi-overcharge');
        const unitsEl = document.getElementById('kpi-units');
        const forecastEl = document.getElementById('kpi-forecast');

        if (totalBillsEl) totalBillsEl.innerText = data.totalBills + " Cycles";
        if (overchargeEl) overchargeEl.innerText = "₹" + data.totalOvercharge.toLocaleString('en-IN', { minimumFractionDigits: 2 });
        if (unitsEl) unitsEl.innerText = data.latestUnits.toFixed(1) + " kWh";
        if (forecastEl) forecastEl.innerText = "₹" + data.forecastCost.toLocaleString('en-IN', { minimumFractionDigits: 2 });

        // Update Table
        const tbody = document.getElementById('table-body');
        if (tbody) {
            tbody.innerHTML = '';
            data.records.forEach(item => {
                const tr = document.createElement('tr');
                const isOver = item.delta > 0.05;

                const deltaBadge = isOver 
                    ? `<span class="px-2 py-0.5 rounded-full text-xs font-semibold" style="background: var(--accent-danger-bg); color: var(--accent-danger); border: 1px solid var(--accent-danger-border);">+₹${item.delta.toFixed(2)} OVER</span>`
                    : `<span class="text-xs" style="color: var(--text-tertiary)">₹0.00</span>`;

                tr.innerHTML = `
                    <td class="font-medium" style="color: var(--text-primary)">${item.month}</td>
                    <td class="font-mono text-xs" style="color: var(--text-tertiary)">${item.account}</td>
                    <td><span class="px-2 py-0.5 rounded-full text-[11px] font-semibold" style="background: var(--nav-active-bg); color: var(--accent-primary)">${item.utility}</span></td>
                    <td style="color: var(--text-secondary)">${item.units.toFixed(1)} kWh</td>
                    <td class="font-semibold ${isOver ? 'text-red-500' : ''}" style="color: ${isOver ? 'var(--accent-danger)' : 'var(--text-primary)'}">₹${item.billed.toFixed(2)}</td>
                    <td class="font-semibold" style="color: var(--accent-success)">₹${item.legal.toFixed(2)}</td>
                    <td>${deltaBadge}</td>
                    <td class="text-xs font-medium" style="color: ${isOver ? 'var(--accent-danger)' : 'var(--accent-success)'}">${item.verdict}</td>
                `;
                tbody.appendChild(tr);
            });
        }

        // Update Chart
        updateChartData(data.chartLabels, data.chartValues);

    } catch (e) {
        console.error("Dashboard sync error:", e);
    }
}

// ==========================================================================
// 5. Chart.js Data Visualization
// ==========================================================================
function initChart() {
    const canvas = document.getElementById('consumptionChart');
    if (!canvas) return;

    const isDark = document.documentElement.getAttribute('data-theme') !== 'light';
    const gridColor = isDark ? 'rgba(255, 255, 255, 0.05)' : 'rgba(0, 0, 0, 0.05)';
    const textColor = isDark ? '#94a3b8' : '#64748b';

    const ctx = canvas.getContext('2d');
    myChart = new Chart(ctx, {
        type: 'bar',
        data: {
            labels: ['Apr 2026', 'May 2026', 'Jun 2026', 'Jul 2026', 'Aug 2026', 'Sep 2026', 'Oct 2026 (AI)'],
            datasets: [{
                label: 'Consumption Units (kWh)',
                data: [280, 295, 320, 340, 330, 412, 395],
                backgroundColor: [
                    '#4f46e5', '#4f46e5', '#4f46e5', '#4f46e5', '#4f46e5',
                    '#ef4444', // Red for Sep surge
                    '#10b981'  // Emerald for AI projection
                ],
                borderRadius: 6
            }]
        },
        options: {
            responsive: true,
            maintainAspectRatio: false,
            plugins: { legend: { display: false } },
            scales: {
                y: {
                    grid: { color: gridColor },
                    ticks: { color: textColor }
                },
                x: {
                    grid: { display: false },
                    ticks: { color: textColor }
                }
            }
        }
    });
}

function updateChartTheme(theme) {
    if (!myChart) return;
    const isDark = theme === 'dark';
    const gridColor = isDark ? 'rgba(255, 255, 255, 0.05)' : 'rgba(0, 0, 0, 0.05)';
    const textColor = isDark ? '#94a3b8' : '#64748b';

    myChart.options.scales.y.grid.color = gridColor;
    myChart.options.scales.y.ticks.color = textColor;
    myChart.options.scales.x.ticks.color = textColor;
    myChart.update('none');
}

function updateChartData(labels, values) {
    if (!myChart || !labels || !values) return;
    myChart.data.labels = labels;
    myChart.data.datasets[0].data = values;
    myChart.update();
}

// ==========================================================================
// 6. Machine Learning Diagnostics Tab Handler
// ==========================================================================
async function runMlDiagnosticsTab() {
    const content = document.getElementById('mlResultsContent');
    if (!content) return;

    content.innerHTML = '<div class="animate-pulse">Computing statistical Z-Score and OLS regression model...</div>';

    try {
        const res = await fetch('/api/ml-diagnostics');
        const data = await res.json();

        content.innerHTML = `
            <div class="p-4 rounded-xl border space-y-1" style="background: var(--accent-danger-bg); border-color: var(--accent-danger-border)">
                <p class="font-bold text-sm" style="color: var(--accent-danger)">Anomaly Detection: ${data.severity}</p>
                <p class="text-[11px]" style="color: var(--accent-danger)">
                    Surge: +${data.percentageSurge}% above historical baseline | Statistical Z-Score: <strong>${data.zScore}</strong>
                </p>
            </div>

            <div class="p-4 rounded-xl border space-y-2" style="background: var(--surface-bg-subtle); border-color: var(--surface-border)">
                <p class="font-bold text-xs" style="color: var(--text-primary)">Apache Commons Math Linear Regression Forecast:</p>
                <div class="grid grid-cols-2 gap-3 text-xs">
                    <div>
                        <span style="color: var(--text-tertiary)">Next Month Units:</span>
                        <p class="font-bold text-base" style="color: var(--accent-primary)">${data.projectedUnits} kWh</p>
                    </div>
                    <div>
                        <span style="color: var(--text-tertiary)">Estimated Invoiced Amount:</span>
                        <p class="font-bold text-base" style="color: var(--accent-primary)">₹${data.projectedCost}</p>
                    </div>
                </div>
                <p class="text-[11px]" style="color: var(--accent-success)">
                    ● Model Confidence (R² Goodness of Fit): <strong>${data.rSquared}%</strong>
                </p>
            </div>

            <div class="p-4 rounded-xl border space-y-1.5" style="background: var(--surface-bg-subtle); border-color: var(--surface-border)">
                <p class="font-bold text-xs" style="color: var(--text-primary)">Root-Cause Diagnostics:</p>
                ${data.suggestions.map(s => `<p class="text-[11px]" style="color: var(--text-secondary)">• ${s}</p>`).join('')}
            </div>
        `;
    } catch (e) {
        content.innerHTML = `<p class="text-red-500">Failed to load diagnostics: ${e.message}</p>`;
    }
}

// Sample Audit trigger
async function triggerSampleAudit() {
    try {
        const res = await fetch('/api/audit-sample', { method: 'POST' });
        const json = await res.json();
        alert(`Sample PDF Ingestion Complete!\n\nAccount: ${json.account}\nUnits: ${json.units} kWh\nBilled: ₹${json.billed}\nLegal Due: ₹${json.legal}\nDelta: ₹${json.delta}\nVerdict: ${json.verdict}`);
        fetchDashboardData();
        switchTab('ledger');
    } catch (e) {
        alert("Error auditing sample: " + e.message);
    }
}
