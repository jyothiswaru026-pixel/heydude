import {
  clearBrowserSupabaseConfig,
  getSupabaseConfig,
  getSupabaseConfigDiagnostics,
  saveBrowserSupabaseConfig
} from "./config.js";
import {
  SUPPORTED_COUNTRIES,
  avatarColorFor,
  buildE164,
  escapeHtml,
  formatClock,
  formatRelative,
  formatShortTime,
  normalizeLocalDigits,
  safeUrl
} from "./phone.js";
import { SupabaseRealtimeWeb, getSupabaseClient } from "./supabase.js";

const PREFS_KEY = "heydude_web_prefs_v1";
const THEMES = [
  { key: "light", label: "Light" },
  { key: "dark", label: "Dark" },
  { key: "blue", label: "Blue" },
  { key: "purple", label: "Purple" },
  { key: "green", label: "Green" }
];
const FONTS = [
  { key: "small", label: "Small" },
  { key: "medium", label: "Medium" },
  { key: "large", label: "Large" }
];
const WALLPAPERS = [
  { key: "default", label: "Soft Sky" },
  { key: "classic", label: "Crisp White" },
  { key: "ocean", label: "Ocean Breeze" },
  { key: "mint", label: "Mint Mist" },
  { key: "slate", label: "Night Slate" }
];

const appEl = document.getElementById("app");
const toastRoot = document.getElementById("toast-root");
const modalRoot = document.getElementById("modal-root");

const client = getSupabaseClient();
const realtime = new SupabaseRealtimeWeb(client, handleRealtimeEvent);

function loadPrefs() {
  try {
    const p = JSON.parse(localStorage.getItem(PREFS_KEY) || "{}");
    return {
      theme: THEMES.some((t) => t.key === p.theme) ? p.theme : "blue",
      font: FONTS.some((f) => f.key === p.font) ? p.font : "medium",
      wallpaper: WALLPAPERS.some((w) => w.key === p.wallpaper) ? p.wallpaper : "default",
      enterToSend: Boolean(p.enterToSend)
    };
  } catch {
    return { theme: "blue", font: "medium", wallpaper: "default", enterToSend: false };
  }
}

function savePrefs(prefs) {
  localStorage.setItem(PREFS_KEY, JSON.stringify(prefs));
  applyPrefs(prefs);
}

function applyPrefs(prefs) {
  document.documentElement.setAttribute("data-theme", prefs.theme);
  document.documentElement.setAttribute("data-font", prefs.font);
  document.documentElement.setAttribute("data-wallpaper", prefs.wallpaper);
}

const state = {
  gate: "checking", // checking | login | otp | retry | profile | app
  tab: "chats", // chats | updates | calls | settings
  prefs: loadPrefs(),
  countryIso: "IN",
  phoneInput: "",
  otpDigits: ["", "", "", "", "", ""],
  pendingPhone: "",
  otpCooldown: 0,
  loading: false,
  error: "",
  notice: "",
  session: null,
  profile: null,
  avatarPreview: "",
  avatarFile: null,
  conversations: [],
  activeConvId: null,
  messages: [],
  signedUrls: {},
  statuses: [],
  calls: [],
  searchQuery: "",
  userResults: [],
  editingMsgId: null,
  editingMsgBody: "",
  recording: false,
  mediaRecorder: null,
  recordedChunks: []
};

let cooldownTimer = null;

applyPrefs(state.prefs);
client.onSessionExpired = () => {
  realtime.disconnect();
  state.gate = "login";
  state.session = null;
  state.profile = null;
  state.error = "Your session expired. Please verify your phone number again.";
  render();
};

function currentCountry() {
  return SUPPORTED_COUNTRIES.find((c) => c.iso === state.countryIso) || SUPPORTED_COUNTRIES[0];
}

function logoSvg(inverse = false) {
  const fill = inverse ? "#FFFFFF" : "var(--primary)";
  const fg = inverse ? "#1769E8" : "#FFFFFF";
  return `<svg viewBox="0 0 100 100" class="logo-svg" aria-hidden="true">
    <path d="M50 8C20 8 6 26 6 47c0 12 5 22 13 29l-7 18c-1 4 4 2 4 2l18-11c5 2 11 3 16 3 30 0 44-18 44-41S80 8 50 8z" fill="${fill}"/>
    <text x="50" y="54" text-anchor="middle" fill="${fg}" font-family="Roboto, sans-serif" font-size="36" font-weight="700" letter-spacing="-1">hd</text>
    <path d="M34 67q16 12 32 0" fill="none" stroke="${fg}" stroke-width="6" stroke-linecap="round"/>
  </svg>`;
}

function toast(msg, kind = "info") {
  const el = document.createElement("div");
  el.className = `toast ${kind === "error" ? "toast-error" : kind === "success" ? "toast-success" : ""}`;
  el.textContent = msg;
  toastRoot.appendChild(el);
  setTimeout(() => el.remove(), 3400);
}

function renderAvatar(name, url, cls = "", online = false) {
  const safe = safeUrl(url);
  const initial = escapeHtml((String(name || "H").trim()[0] || "H").toUpperCase());
  const bg = avatarColorFor(name);
  return `<div class="avatar ${cls}" style="background:${safe ? "transparent" : bg}">
    ${safe ? `<img src="${escapeHtml(safe)}" alt="${escapeHtml(name || "Avatar")}" />` : initial}
    ${online ? `<span class="online-dot" aria-label="Online"></span>` : ""}
  </div>`;
}

async function resolveAvatar(path) {
  if (!path) return "";
  if (safeUrl(path)) return path;
  if (state.signedUrls[path]) return state.signedUrls[path];
  const res = await client.createSignedUrl("avatars", path);
  if (res.ok && res.data) {
    state.signedUrls[path] = res.data;
    return res.data;
  }
  return "";
}

function startCooldown(seconds = 60) {
  clearInterval(cooldownTimer);
  state.otpCooldown = seconds;
  cooldownTimer = setInterval(() => {
    state.otpCooldown = Math.max(0, state.otpCooldown - 1);
    const btn = document.getElementById("resend-otp-btn");
    if (btn) {
      btn.disabled = state.otpCooldown > 0;
      btn.textContent = state.otpCooldown > 0 ? `Resend OTP in 00:${String(state.otpCooldown).padStart(2, "0")}` : "Resend OTP";
    }
    if (state.otpCooldown === 0) clearInterval(cooldownTimer);
  }, 1000);
}

async function bootstrap() {
  const cfg = getSupabaseConfig();
  const diag = getSupabaseConfigDiagnostics();
  console.info("[hey Dude] Supabase init diagnostics:", diag);

  if (!cfg.isConfigured) {
    console.warn("[hey Dude] Supabase configuration missing or invalid. Waiting for setup.");
    state.gate = "login";
    render();
    return;
  }

  // Automatically pick up auth session tokens from URL hash when present (detectSessionInUrl: true).
  client.detectSessionInUrl();

  if (!client.session) {
    state.gate = "login";
    render();
    return;
  }

  const userRes = await client.getUser();
  if (!userRes.ok) {
    if (userRes.code === 401 || userRes.code === 403) {
      state.gate = "login";
      state.error = "";
    } else {
      state.gate = "retry";
      state.error = userRes.error;
    }
    render();
    return;
  }
  await loadProfileAndEnter(userRes.data);
}

async function loadProfileAndEnter(session) {
  state.session = session;
  const pRes = await client.getMyProfile(session.userId);
  if (!pRes.ok) {
    if (pRes.code === 401) {
      await client.signOut();
      state.gate = "login";
      state.error = pRes.error;
    } else if (pRes.code === 404) {
      state.gate = "profile";
      state.profile = null;
      state.error = pRes.error;
    } else {
      state.gate = "retry";
      state.error = pRes.error;
    }
    render();
    return;
  }
  const p = pRes.data;
  if (p && p.full_name?.trim().length >= 2 && p.username?.trim().length >= 3) {
    state.profile = p;
    state.avatarPreview = await resolveAvatar(p.avatar_url);
    state.gate = "app";
    state.error = "";
    render();
    realtime.connect(session.userId);
    refreshAppData();
  } else {
    state.profile = p;
    state.avatarPreview = p?.avatar_url ? await resolveAvatar(p.avatar_url) : "";
    state.gate = "profile";
    state.error = "";
    render();
  }
}

async function refreshAppData() {
  if (!state.session) return;
  const [cRes, sRes, callRes] = await Promise.all([
    client.getConversations(state.session.userId),
    client.getStatuses(),
    client.getCalls()
  ]);
  if (cRes.ok) state.conversations = cRes.data;
  if (sRes.ok) state.statuses = Array.isArray(sRes.data) ? sRes.data : [];
  if (callRes.ok) state.calls = Array.isArray(callRes.data) ? callRes.data : [];
  if (state.activeConvId) {
    await loadMessages(state.activeConvId, false);
  }
  render();
}

async function loadMessages(convId, shouldRender = true) {
  const res = await client.getMessages(convId);
  if (res.ok) state.messages = res.data;
  if (shouldRender) render();
  requestAnimationFrame(() => {
    const scroll = document.getElementById("messages-scroll");
    if (scroll) scroll.scrollTop = scroll.scrollHeight;
  });
}

function handleRealtimeEvent(evt) {
  const table = evt?.table;
  if (!table || !state.session) return;
  if (table === "messages" && state.activeConvId) {
    if (evt.record?.conversation_id === state.activeConvId || evt.type === "DELETE") {
      loadMessages(state.activeConvId);
    }
  }
  if (["messages", "conversations", "conversation_members", "statuses", "calls"].includes(table)) {
    refreshAppData();
  }
}

function closeModal() {
  modalRoot.innerHTML = "";
}

function openConfigModal() {
  const cfg = getSupabaseConfig();
  modalRoot.innerHTML = `<div class="modal-backdrop" id="cfg-backdrop">
    <div class="modal-card" role="dialog" aria-modal="true" aria-labelledby="cfg-title">
      <div class="modal-header">
        <h3 id="cfg-title">Connect Supabase Project</h3>
        <button class="icon-btn" id="cfg-close" aria-label="Close">✕</button>
      </div>
      <p class="auth-subtitle" style="margin-bottom:14px;text-align:left;font-size:0.86rem;">
        Set <code>SUPABASE_URL</code> and <code>SUPABASE_ANON_KEY</code> in your hosting environment variables for production, or enter your public project details here for this browser.
      </p>
      <form id="cfg-form" class="auth-form">
        <div>
          <label class="field-label" for="cfg-url">Supabase Project URL</label>
          <input id="cfg-url" class="text-input" type="url" placeholder="https://your-project.supabase.co" value="${escapeHtml(cfg.url)}" required />
        </div>
        <div>
          <label class="field-label" for="cfg-key">Publishable / Anon Key</label>
          <input id="cfg-key" class="text-input" type="password" placeholder="sb_publishable_... or anon JWT" value="${escapeHtml(cfg.anonKey)}" required />
        </div>
        <div id="cfg-err"></div>
        <div style="display:flex;gap:10px;justify-content:flex-end;">
          ${cfg.source === "browser" ? `<button type="button" class="btn-danger" id="cfg-clear">Clear</button>` : ""}
          <button type="submit" class="btn-primary">Save Connection</button>
        </div>
      </form>
    </div>
  </div>`;
  document.getElementById("cfg-close").onclick = closeModal;
  document.getElementById("cfg-backdrop").onclick = (e) => {
    if (e.target.id === "cfg-backdrop") closeModal();
  };
  const clearBtn = document.getElementById("cfg-clear");
  if (clearBtn) {
    clearBtn.onclick = () => {
      clearBrowserSupabaseConfig();
      closeModal();
      toast("Cleared saved browser connection.");
      render();
    };
  }
  document.getElementById("cfg-form").onsubmit = async (e) => {
    e.preventDefault();
    try {
      saveBrowserSupabaseConfig(
        document.getElementById("cfg-url").value,
        document.getElementById("cfg-key").value
      );
      closeModal();
      state.error = "";
      toast("Supabase project connected and saved.", "success");
      await bootstrap();
    } catch (err) {
      document.getElementById("cfg-err").innerHTML = `<div class="alert alert-error">${escapeHtml(err.message)}</div>`;
    }
  };
}

function extractConvId(data) {
  if (typeof data === "string") return data;
  if (Array.isArray(data) && data[0]) return typeof data[0] === "string" ? data[0] : data[0].id || null;
  if (data && typeof data === "object") return data.id || null;
  return null;
}

function openNewChatModal() {
  modalRoot.innerHTML = `<div class="modal-backdrop" id="dm-backdrop">
    <div class="modal-card" role="dialog" aria-modal="true" aria-labelledby="dm-title">
      <div class="modal-header">
        <h3 id="dm-title">New Private Chat</h3>
        <button class="icon-btn" id="dm-close" aria-label="Close">✕</button>
      </div>
      <div class="auth-form">
        <div>
          <label class="field-label" for="dm-search">Find a user by name or @username</label>
          <input id="dm-search" class="text-input" placeholder="Search registered users..." autofocus />
        </div>
        <div id="dm-results" style="max-height:240px;overflow-y:auto;">
          <div class="empty-list">Type a name or username to start a private Supabase chat.</div>
        </div>
      </div>
    </div>
  </div>`;
  document.getElementById("dm-close").onclick = closeModal;
  document.getElementById("dm-backdrop").onclick = (e) => {
    if (e.target.id === "dm-backdrop") closeModal();
  };
  let timer = null;
  document.getElementById("dm-search").oninput = (e) => {
    const q = e.target.value.trim();
    clearTimeout(timer);
    timer = setTimeout(async () => {
      const box = document.getElementById("dm-results");
      if (!q) {
        box.innerHTML = `<div class="empty-list">Type a name or username to start a private Supabase chat.</div>`;
        return;
      }
      const res = await client.searchUsers(q, state.session.userId);
      if (!res.ok || !Array.isArray(res.data)) {
        box.innerHTML = `<div class="alert alert-error">${escapeHtml(res.error || "Could not search users.")}</div>`;
        return;
      }
      box.innerHTML = res.data.map((u) => `
        <button class="list-item" data-dm-peer="${escapeHtml(u.id)}">
          ${renderAvatar(u.full_name || u.username, u.avatar_url, "avatar-sm")}
          <div class="item-meta">
            <div class="item-title">${escapeHtml(u.full_name || u.username)}</div>
            <div class="item-sub">@${escapeHtml(u.username)}</div>
          </div>
        </button>`).join("") || `<div class="empty-list">No matching users found.</div>`;
      box.querySelectorAll("[data-dm-peer]").forEach((btn) => {
        btn.onclick = async () => {
          const dmRes = await client.createDirectConversation(btn.dataset.dmPeer);
          if (!dmRes.ok) return toast(dmRes.error, "error");
          closeModal();
          state.activeConvId = extractConvId(dmRes.data);
          await refreshAppData();
        };
      });
    }, 240);
  };
}

function openNewGroupModal() {
  modalRoot.innerHTML = `<div class="modal-backdrop" id="grp-backdrop">
    <div class="modal-card" role="dialog" aria-modal="true">
      <div class="modal-header">
        <h3>Create New Group</h3>
        <button class="icon-btn" id="grp-close" aria-label="Close">✕</button>
      </div>
      <form id="grp-form" class="auth-form">
        <div>
          <label class="field-label" for="grp-title">Group Name</label>
          <input id="grp-title" class="text-input" maxlength="60" placeholder="Weekend Crew" required />
        </div>
        <div>
          <label class="field-label" for="grp-search">Add Members (search username or name)</label>
          <input id="grp-search" class="text-input" placeholder="Search users..." />
        </div>
        <div id="grp-results" style="max-height:180px;overflow-y:auto;"></div>
        <button type="submit" class="btn-primary">Create Group</button>
      </form>
    </div>
  </div>`;
  const selected = new Set();
  document.getElementById("grp-close").onclick = closeModal;
  document.getElementById("grp-backdrop").onclick = (e) => {
    if (e.target.id === "grp-backdrop") closeModal();
  };
  document.getElementById("grp-search").oninput = async (e) => {
    const res = await client.searchUsers(e.target.value, state.session.userId);
    const box = document.getElementById("grp-results");
    if (!res.ok || !Array.isArray(res.data)) {
      box.innerHTML = `<div class="empty-list">Could not search users.</div>`;
      return;
    }
    box.innerHTML = res.data.map((u) => `
      <label class="list-item" style="cursor:pointer;">
        <input type="checkbox" value="${escapeHtml(u.id)}" ${selected.has(u.id) ? "checked" : ""} />
        <div class="item-meta">
          <div class="item-title">${escapeHtml(u.full_name || u.username)}</div>
          <div class="item-sub">@${escapeHtml(u.username)}</div>
        </div>
      </label>`).join("") || `<div class="empty-list">No matching users found.</div>`;
    box.querySelectorAll("input[type=checkbox]").forEach((cb) => {
      cb.onchange = () => (cb.checked ? selected.add(cb.value) : selected.delete(cb.value));
    });
  };
  document.getElementById("grp-form").onsubmit = async (e) => {
    e.preventDefault();
    const title = document.getElementById("grp-title").value.trim();
    if (!title) return;
    const res = await client.createGroup(title, Array.from(selected));
    if (!res.ok) {
      toast(res.error, "error");
      return;
    }
    closeModal();
    toast("Group created!", "success");
    const newId = extractConvId(res.data);
    if (newId) state.activeConvId = newId;
    await refreshAppData();
  };
}

function openStatusModal() {
  const colors = ["#1769E8", "#0F9D6B", "#6D28D9", "#E5484D", "#0B1220"];
  let chosen = colors[0];
  modalRoot.innerHTML = `<div class="modal-backdrop" id="st-backdrop">
    <div class="modal-card">
      <div class="modal-header">
        <h3>Post 24-Hour Status</h3>
        <button class="icon-btn" id="st-close" aria-label="Close">✕</button>
      </div>
      <form id="st-form" class="auth-form">
        <div>
          <label class="field-label" for="st-caption">Status text</label>
          <textarea id="st-caption" class="textarea" maxlength="220" placeholder="What's happening today?" required></textarea>
        </div>
        <div class="chip-row">
          ${colors.map((c, i) => `<button type="button" class="chip ${i === 0 ? "active" : ""}" data-color="${c}" style="background:${c};color:#fff;border-color:${c};">Color ${i + 1}</button>`).join("")}
        </div>
        <button type="submit" class="btn-primary">Share Status</button>
      </form>
    </div>
  </div>`;
  document.getElementById("st-close").onclick = closeModal;
  document.getElementById("st-backdrop").onclick = (e) => { if (e.target.id === "st-backdrop") closeModal(); };
  modalRoot.querySelectorAll("[data-color]").forEach((btn) => {
    btn.onclick = () => {
      chosen = btn.dataset.color;
      modalRoot.querySelectorAll("[data-color]").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
    };
  });
  document.getElementById("st-form").onsubmit = async (e) => {
    e.preventDefault();
    const caption = document.getElementById("st-caption").value.trim();
    const res = await client.postStatus({ userId: state.session.userId, caption, backgroundHex: chosen });
    if (!res.ok) return toast(res.error, "error");
    closeModal();
    toast("Status posted!", "success");
    refreshAppData();
  };
}

function renderLogin() {
  const cfg = getSupabaseConfig();
  const c = currentCountry();
  const preview = buildE164(c, state.phoneInput);
  appEl.innerHTML = `<main class="auth-page">
    <section class="auth-card">
      <div class="brand-logo">${logoSvg(false)}</div>
      <h1>Welcome to hey Dude</h1>
      <p class="auth-subtitle">Enter your mobile number to continue with Supabase Phone OTP.</p>
      <form id="phone-form" class="auth-form">
        <div class="phone-row">
          <select id="country-select" class="country-select" aria-label="Country code">
            ${SUPPORTED_COUNTRIES.map((x) => `<option value="${x.iso}" ${x.iso === c.iso ? "selected" : ""}>${x.flag} ${x.dialCode}</option>`).join("")}
          </select>
          <input id="phone-input" class="text-input" type="tel" inputmode="tel" autocomplete="tel" placeholder="98765 43210" value="${escapeHtml(state.phoneInput)}" />
        </div>
        ${preview ? `<p class="e164-preview" id="e164-preview">Will send OTP to: <strong>${escapeHtml(preview)}</strong></p>` : `<p class="e164-preview" id="e164-preview"></p>`}
        ${state.error ? `<div class="alert alert-error">${escapeHtml(state.error)}</div>` : ""}
        <button type="submit" class="btn-primary" ${state.loading ? "disabled" : ""}>
          ${state.loading ? `<span class="spinner-sm"></span> Sending...` : "Send OTP"}
        </button>
      </form>
      ${!cfg.isConfigured ? `<div class="alert alert-info" style="margin-top:16px;">
        <strong>Supabase Setup Needed:</strong> Add <code>SUPABASE_URL</code> and <code>SUPABASE_ANON_KEY</code> to enable real phone authentication.
        <div style="margin-top:8px;"><button type="button" class="btn-secondary" id="open-cfg-btn">Configure Supabase</button></div>
      </div>` : ""}
      <p class="auth-footer">By continuing, you agree to our Privacy Policy and Terms of Service.</p>
    </section>
  </main>`;

  const cfgBtn = document.getElementById("open-cfg-btn");
  if (cfgBtn) cfgBtn.onclick = openConfigModal;

  document.getElementById("country-select").onchange = (e) => {
    state.countryIso = e.target.value;
    state.error = "";
    render();
  };
  document.getElementById("phone-input").oninput = (e) => {
    const cleaned = normalizeLocalDigits(e.target.value, currentCountry());
    state.phoneInput = cleaned;
    e.target.value = cleaned;
    const prev = buildE164(currentCountry(), cleaned);
    document.getElementById("e164-preview").innerHTML = prev ? `Will send OTP to: <strong>${escapeHtml(prev)}</strong>` : "";
  };
  document.getElementById("phone-form").onsubmit = async (e) => {
    e.preventDefault();
    if (!getSupabaseConfig().isConfigured) {
      openConfigModal();
      return;
    }
    const country = currentCountry();
    const local = normalizeLocalDigits(state.phoneInput, country);
    if (local.length < country.minDigits || local.length > country.maxDigits) {
      state.error = `Enter a valid ${country.name} mobile number (${country.minDigits} digits).`;
      render();
      return;
    }
    const e164 = buildE164(country, local);
    state.loading = true;
    state.error = "";
    render();
    const res = await client.signInWithOtp(e164);
    state.loading = false;
    if (!res.ok) {
      state.error = res.error;
      render();
      return;
    }
    state.pendingPhone = e164;
    state.otpDigits = ["", "", "", "", "", ""];
    state.notice = `Verification code sent to ${e164}`;
    state.gate = "otp";
    render();
    startCooldown(60);
    document.getElementById("otp-0")?.focus();
  };
}

function renderOtp() {
  appEl.innerHTML = `<main class="auth-page">
    <section class="auth-card">
      <div class="brand-logo">${logoSvg(false)}</div>
      <h1>Verify OTP</h1>
      <p class="auth-subtitle">Enter the 6-digit code sent to<br/><strong>${escapeHtml(state.pendingPhone)}</strong></p>
      <form id="otp-form" class="auth-form">
        <div class="otp-grid">
          ${state.otpDigits.map((d, i) => `<input id="otp-${i}" data-idx="${i}" class="otp-box" type="text" inputmode="numeric" maxlength="1" value="${escapeHtml(d)}" aria-label="Digit ${i + 1}" />`).join("")}
        </div>
        ${state.notice ? `<div class="alert alert-success">${escapeHtml(state.notice)}</div>` : ""}
        ${state.error ? `<div class="alert alert-error">${escapeHtml(state.error)}</div>` : ""}
        <button type="submit" class="btn-primary" ${state.loading ? "disabled" : ""}>
          ${state.loading ? `<span class="spinner-sm"></span> Verifying...` : "Verify"}
        </button>
        <div style="display:flex;flex-direction:column;align-items:center;gap:4px;margin-top:4px;">
          <button type="button" class="btn-link" id="resend-otp-btn" ${state.otpCooldown > 0 ? "disabled" : ""}>
            ${state.otpCooldown > 0 ? `Resend OTP in 00:${String(state.otpCooldown).padStart(2, "0")}` : "Resend OTP"}
          </button>
          <button type="button" class="btn-link" id="change-phone-btn">Change Number</button>
        </div>
      </form>
    </section>
  </main>`;

  const inputs = Array.from(appEl.querySelectorAll(".otp-box"));
  inputs.forEach((inp, idx) => {
    inp.oninput = () => {
      const v = inp.value.replace(/\D/g, "");
      if (v.length > 1) {
        v.slice(0, 6).split("").forEach((ch, j) => {
          state.otpDigits[j] = ch;
          if (inputs[j]) inputs[j].value = ch;
        });
        inputs[Math.min(5, v.length - 1)]?.focus();
        return;
      }
      state.otpDigits[idx] = v;
      inp.value = v;
      if (v && idx < 5) inputs[idx + 1]?.focus();
    };
    inp.onkeydown = (e) => {
      if (e.key === "Backspace" && !inp.value && idx > 0) inputs[idx - 1]?.focus();
    };
    inp.onpaste = (e) => {
      const pasted = (e.clipboardData?.getData("text") || "").replace(/\D/g, "").slice(0, 6);
      if (pasted.length) {
        e.preventDefault();
        pasted.split("").forEach((ch, j) => {
          state.otpDigits[j] = ch;
          if (inputs[j]) inputs[j].value = ch;
        });
        inputs[Math.min(5, pasted.length - 1)]?.focus();
      }
    };
  });

  document.getElementById("change-phone-btn").onclick = () => {
    clearInterval(cooldownTimer);
    state.gate = "login";
    state.error = "";
    state.notice = "";
    render();
  };
  document.getElementById("resend-otp-btn").onclick = async () => {
    if (state.otpCooldown > 0) return;
    state.loading = true;
    state.error = "";
    render();
    const res = await client.signInWithOtp(state.pendingPhone);
    state.loading = false;
    if (!res.ok) state.error = res.error;
    else {
      state.notice = `New OTP code sent to ${state.pendingPhone}`;
      startCooldown(60);
    }
    render();
  };
  document.getElementById("otp-form").onsubmit = async (e) => {
    e.preventDefault();
    const token = state.otpDigits.join("");
    if (token.length !== 6) {
      state.error = "Please enter the full 6-digit OTP code.";
      render();
      return;
    }
    state.loading = true;
    state.error = "";
    state.notice = "";
    render();
    const res = await client.verifyOtp(state.pendingPhone, token);
    state.loading = false;
    if (!res.ok) {
      state.error = res.error;
      render();
      return;
    }
    clearInterval(cooldownTimer);
    await loadProfileAndEnter(res.data);
  };
}

function renderRetry() {
  appEl.innerHTML = `<main class="auth-page">
    <section class="auth-card">
      <div class="brand-logo">${logoSvg(false)}</div>
      <h1>Connection issue</h1>
      <p class="auth-subtitle">${escapeHtml(state.error || "Could not verify your session right now.")}</p>
      <div class="auth-form">
        <button type="button" class="btn-primary" id="retry-btn">Retry</button>
        <button type="button" class="btn-secondary" id="retry-signout-btn">Sign out</button>
      </div>
    </section>
  </main>`;
  document.getElementById("retry-btn").onclick = bootstrap;
  document.getElementById("retry-signout-btn").onclick = handleSignOut;
}

function renderProfileSetup() {
  const p = state.profile || {};
  const initName = p.full_name || "";
  const initUser = p.username || "";
  const initAbout = p.about || "Hey Dude! I am using hey Dude.";
  const phoneLabel = state.session?.phone || "Supabase Account";
  appEl.innerHTML = `<main class="auth-page">
    <section class="auth-card">
      <h1 style="margin-top:0;">Set up your profile</h1>
      <p class="auth-subtitle" style="margin-bottom:18px;">Verified as <strong>${escapeHtml(phoneLabel)}</strong></p>
      <label class="avatar-picker" for="avatar-file-input" title="Choose profile photo">
        <div class="avatar-picker-inner" id="avatar-preview-box">
          ${safeUrl(state.avatarPreview) ? `<img src="${escapeHtml(state.avatarPreview)}" alt="Profile preview" />` : escapeHtml((initName[0] || "H").toUpperCase())}
        </div>
        <span class="avatar-picker-badge" aria-hidden="true">📷</span>
      </label>
      <input id="avatar-file-input" type="file" accept="image/*" hidden />
      <form id="profile-form" class="auth-form">
        <div>
          <label class="field-label" for="prof-name">Full Name</label>
          <input id="prof-name" class="text-input" maxlength="60" placeholder="Your full name" value="${escapeHtml(initName)}" required />
        </div>
        <div>
          <label class="field-label" for="prof-username">Unique Username</label>
          <div class="prefix-wrap">
            <span>@</span>
            <input id="prof-username" class="text-input" maxlength="30" placeholder="unique_username" value="${escapeHtml(initUser)}" required />
          </div>
        </div>
        <div>
          <label class="field-label" for="prof-about">About</label>
          <textarea id="prof-about" class="textarea" maxlength="180">${escapeHtml(initAbout)}</textarea>
        </div>
        ${state.error ? `<div class="alert alert-error">${escapeHtml(state.error)}</div>` : ""}
        <button type="submit" class="btn-primary" ${state.loading ? "disabled" : ""}>
          ${state.loading ? `<span class="spinner-sm"></span> Saving...` : "Continue to hey Dude"}
        </button>
      </form>
    </section>
  </main>`;

  document.getElementById("avatar-file-input").onchange = (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    state.avatarFile = file;
    state.avatarPreview = URL.createObjectURL(file);
    document.getElementById("avatar-preview-box").innerHTML = `<img src="${escapeHtml(state.avatarPreview)}" alt="Profile preview" />`;
  };
  document.getElementById("prof-username").oninput = (e) => {
    e.target.value = e.target.value.toLowerCase().replace(/[^a-z0-9_.]/g, "").slice(0, 30);
  };
  document.getElementById("profile-form").onsubmit = async (e) => {
    e.preventDefault();
    const fullName = document.getElementById("prof-name").value.trim();
    const username = document.getElementById("prof-username").value.trim().toLowerCase();
    const about = document.getElementById("prof-about").value.trim();
    state.loading = true;
    state.error = "";
    render();

    // Always retrieve the authoritative authenticated user UUID via GET /auth/v1/user
    const userRes = await client.getUser();
    if (!userRes.ok) {
      state.loading = false;
      state.error = userRes.error;
      if (userRes.code === 401 || userRes.code === 403) state.gate = "login";
      render();
      return;
    }
    state.session = userRes.data;

    let avatarUrl = p.avatar_url || null;
    if (state.avatarFile) {
      const up = await client.uploadFile("avatars", `${userRes.data.userId}/avatar.jpg`, state.avatarFile, true);
      if (!up.ok) {
        state.loading = false;
        state.error = up.error;
        render();
        return;
      }
      avatarUrl = up.data;
    }

    const saveRes = await client.upsertMyProfile({
      id: userRes.data.userId,
      fullName,
      username,
      about,
      avatarUrl
    });
    state.loading = false;
    if (!saveRes.ok) {
      state.error = saveRes.error;
      render();
      return;
    }
    state.profile = saveRes.data;
    state.avatarFile = null;
    state.avatarPreview = await resolveAvatar(saveRes.data.avatar_url);
    state.gate = "app";
    toast("Profile saved!", "success");
    render();
    realtime.connect(userRes.data.userId);
    refreshAppData();
  };
}

function renderSidebarContent() {
  if (state.tab === "chats") {
    const searchResultsHtml = state.searchQuery.trim()
      ? `<div class="panel-section" style="padding-bottom:6px;">
          <p class="section-title">People</p>
          ${state.userResults.length
            ? state.userResults.map((u) => `
              <button class="list-item" data-start-chat="${escapeHtml(u.id)}">
                ${renderAvatar(u.full_name || u.username, u.avatar_url)}
                <div class="item-meta">
                  <div class="item-title">${escapeHtml(u.full_name || u.username)}</div>
                  <div class="item-sub">@${escapeHtml(u.username)} • ${escapeHtml(u.about || "")}</div>
                </div>
              </button>`).join("")
            : `<div class="empty-list" style="padding:12px;">No users matching "${escapeHtml(state.searchQuery)}".</div>`}
        </div>`
      : "";

    const convsHtml = state.conversations.length
      ? state.conversations.map((m) => {
          const c = m.conversations || {};
          const title = c.title || (c.type === "group" ? "Group Chat" : "Private Chat");
          const kindLabel = c.type === "group" ? "Group" : "Private";
          const active = state.activeConvId === m.conversation_id;
          return `<button class="list-item ${active ? "active" : ""}" data-open-conv="${escapeHtml(m.conversation_id)}">
            ${renderAvatar(title, c.avatar_path)}
            <div class="item-meta">
              <div class="item-top">
                <span class="item-title">${escapeHtml(title)}</span>
                <span class="item-time">${escapeHtml(formatShortTime(c.last_message_at))}</span>
              </div>
              <div class="item-bottom">
                <span class="item-sub">${escapeHtml(c.last_message_preview || `${kindLabel} chat — tap to message`)}</span>
                ${m.unread_count > 0 ? `<span class="badge">${m.unread_count}</span>` : ""}
              </div>
            </div>
          </button>`;
        }).join("")
      : `<div class="empty-list">No conversations yet.<br/>Tap <strong>Chat</strong> for a private chat or <strong>＋</strong> to create a group.</div>`;

    return `<div class="search-strip">
      <input id="global-search" class="search-input" type="search" placeholder="Search people by name or @username..." value="${escapeHtml(state.searchQuery)}" />
    </div>
    ${searchResultsHtml}
    ${convsHtml}`;
  }

  if (state.tab === "updates") {
    return `<div class="panel-section" style="display:flex;justify-content:space-between;align-items:center;">
      <div>
        <div class="item-title">My Status</div>
        <div class="item-sub">Share a 24-hour update</div>
      </div>
      <button class="btn-secondary" id="new-status-btn">+ Add</button>
    </div>
    ${state.statuses.length
      ? state.statuses.map((s) => `<div class="status-card" style="background:${escapeHtml(s.background_hex || "#1769E8")}">
          <div style="font-size:0.78rem;opacity:0.85;margin-bottom:6px;">${escapeHtml(formatRelative(s.created_at))}</div>
          <div style="font-weight:600;line-height:1.4;">${escapeHtml(s.caption || "")}</div>
        </div>`).join("")
      : `<div class="empty-list">No active status updates right now. Post one to share with friends!</div>`}`;
  }

  if (state.tab === "calls") {
    return state.calls.length
      ? state.calls.map((c) => `<div class="list-item">
          <div class="item-meta">
            <div class="item-title">${escapeHtml(c.call_type === "video" ? "Video call" : "Voice call")} • ${escapeHtml(c.status || "ended")}</div>
            <div class="item-sub">${escapeHtml(formatRelative(c.created_at))}</div>
          </div>
          <span aria-hidden="true">${c.call_type === "video" ? "📹" : "📞"}</span>
        </div>`).join("")
      : `<div class="empty-list">No recent calls yet. Call signaling logs will appear here.</div>`;
  }

  // Settings tab
  const p = state.profile || {};
  return `<div class="panel-section" style="display:flex;align-items:center;gap:12px;">
    ${renderAvatar(p.full_name || p.username, state.avatarPreview, "avatar-lg")}
    <div class="item-meta">
      <div class="item-title" style="font-size:1.08rem;">${escapeHtml(p.full_name || "User")}</div>
      <div class="item-sub">@${escapeHtml(p.username || "")}</div>
      <div class="item-sub">${escapeHtml(p.about || "")}</div>
    </div>
    <button class="btn-secondary" id="edit-profile-btn">Edit</button>
  </div>
  <div class="panel-section">
    <p class="section-title">Theme</p>
    <div class="chip-row">
      ${THEMES.map((t) => `<button class="chip ${state.prefs.theme === t.key ? "active" : ""}" data-theme-opt="${t.key}">${t.label}</button>`).join("")}
    </div>
  </div>
  <div class="panel-section">
    <p class="section-title">Font Size</p>
    <div class="chip-row">
      ${FONTS.map((f) => `<button class="chip ${state.prefs.font === f.key ? "active" : ""}" data-font-opt="${f.key}">${f.label}</button>`).join("")}
    </div>
  </div>
  <div class="panel-section">
    <p class="section-title">Chat Wallpaper</p>
    <div class="chip-row">
      ${WALLPAPERS.map((w) => `<button class="chip ${state.prefs.wallpaper === w.key ? "active" : ""}" data-wp-opt="${w.key}">${w.label}</button>`).join("")}
    </div>
  </div>
  <div class="panel-section">
    <button class="btn-secondary" style="width:100%;margin-bottom:10px;" id="settings-cfg-btn">Supabase Connection</button>
    <button class="btn-danger" style="width:100%;" id="logout-btn">Log Out</button>
  </div>`;
}

function renderMainPane() {
  const activeMember = state.conversations.find((c) => c.conversation_id === state.activeConvId);
  if (!activeMember) {
    return `<section class="main-pane">
      <div class="empty-pane">
        <div class="brand-logo">${logoSvg(false)}</div>
        <h2>hey Dude Web</h2>
        <p style="max-width:340px;line-height:1.5;">Select a chat on the left or search for a username to start real-time messaging across Android and web.</p>
      </div>
    </section>`;
  }
  const conv = activeMember.conversations || {};
  const myId = state.session?.userId;
  return `<section class="main-pane">
    <header class="chat-header">
      <div class="chat-header-info">
        <button class="icon-btn chat-back" id="chat-back-btn" aria-label="Back">←</button>
        ${renderAvatar(conv.title || "Chat", conv.avatar_path, "avatar-sm")}
        <div style="min-width:0;">
          <div class="chat-title">${escapeHtml(conv.title || "Conversation")}</div>
          <div class="chat-status">${conv.type === "group" ? "Group chat" : "Real-time chat"}</div>
        </div>
      </div>
    </header>
    <div class="messages-scroll" id="messages-scroll">
      ${state.messages.length
        ? state.messages.map((m) => {
            const mine = m.sender_id === myId;
            return `<div class="msg-row ${mine ? "out" : "in"}">
              <div class="msg-bubble">
                ${m.deleted_for_everyone
                  ? `<div class="msg-deleted">This message was deleted</div>`
                  : `<div class="msg-body">${escapeHtml(m.body || (m.type !== "text" ? `[${m.type}] ${m.file_name || ""}` : ""))}</div>`}
                <div class="msg-footer">
                  <span>${escapeHtml(formatClock(m.created_at))}${m.edited_at ? " • edited" : ""}</span>
                  ${mine && !m.deleted_for_everyone
                    ? `<span class="msg-actions">
                        <button type="button" class="msg-mini-btn" data-edit-msg="${escapeHtml(m.id)}" data-edit-body="${escapeHtml(m.body || "")}">Edit</button>
                        <button type="button" class="msg-mini-btn" data-del-msg="${escapeHtml(m.id)}">Del</button>
                      </span>`
                    : ""}
                </div>
              </div>
            </div>`;
          }).join("")
        : `<div class="empty-list">Say hello to start this conversation!</div>`}
    </div>
    ${state.editingMsgId ? `<div class="edit-bar">
      <span>Editing message…</span>
      <button type="button" class="btn-link" id="cancel-edit-btn">Cancel</button>
    </div>` : ""}
    <form class="composer" id="composer-form">
      <button type="button" class="icon-btn" id="mic-btn" title="Record voice note" aria-label="Voice note">${state.recording ? "⏹" : "🎤"}</button>
      <textarea id="composer-input" class="composer-input" rows="1" placeholder="Type a message…">${escapeHtml(state.editingMsgId ? state.editingMsgBody : "")}</textarea>
      <button type="submit" class="send-btn" aria-label="Send">➤</button>
    </form>
  </section>`;
}

function renderApp() {
  appEl.innerHTML = `<div class="shell ${state.activeConvId ? "chat-open" : ""}">
    <aside class="sidebar">
      <header class="sidebar-header">
        <div class="brand-row">
          <div style="width:34px;height:34px;">${logoSvg(state.prefs.theme !== "light")}</div>
          <span>hey Dude</span>
        </div>
        <div style="display:flex;">
          <button class="icon-btn" id="new-chat-btn" title="New Private Chat" aria-label="New Private Chat">💬</button>
          <button class="icon-btn" id="new-group-btn" title="New Group" aria-label="New Group">＋</button>
          <button class="icon-btn" id="refresh-btn" title="Refresh" aria-label="Refresh">↻</button>
        </div>
      </header>
      <div class="sidebar-body">${renderSidebarContent()}</div>
      <nav class="nav-bar" aria-label="Primary navigation">
        ${[
          ["chats", "💬", "Chats"],
          ["updates", "⭕", "Updates"],
          ["calls", "📞", "Calls"],
          ["settings", "⚙️", "Settings"]
        ].map(([k, ic, label]) => `<button class="nav-tab ${state.tab === k ? "active" : ""}" data-tab="${k}">
          <span aria-hidden="true">${ic}</span><span>${label}</span>
        </button>`).join("")}
      </nav>
    </aside>
    ${renderMainPane()}
  </div>`;

  document.getElementById("new-chat-btn").onclick = openNewChatModal;
  document.getElementById("new-group-btn").onclick = openNewGroupModal;
  document.getElementById("refresh-btn").onclick = () => refreshAppData();
  appEl.querySelectorAll("[data-tab]").forEach((btn) => {
    btn.onclick = () => {
      state.tab = btn.dataset.tab;
      render();
    };
  });

  const searchInp = document.getElementById("global-search");
  if (searchInp) {
    let t = null;
    searchInp.oninput = (e) => {
      state.searchQuery = e.target.value;
      clearTimeout(t);
      t = setTimeout(async () => {
        if (state.searchQuery.trim()) {
          const res = await client.searchUsers(state.searchQuery, state.session.userId);
          state.userResults = res.ok && Array.isArray(res.data) ? res.data : [];
        } else {
          state.userResults = [];
        }
        render();
        const nextInp = document.getElementById("global-search");
        if (nextInp) {
          nextInp.focus();
          nextInp.setSelectionRange(nextInp.value.length, nextInp.value.length);
        }
      }, 280);
    };
  }

  appEl.querySelectorAll("[data-start-chat]").forEach((btn) => {
    btn.onclick = async () => {
      const res = await client.createDirectConversation(btn.dataset.startChat);
      if (!res.ok) return toast(res.error, "error");
      state.searchQuery = "";
      state.userResults = [];
      state.activeConvId = extractConvId(res.data);
      await refreshAppData();
    };
  });

  appEl.querySelectorAll("[data-open-conv]").forEach((btn) => {
    btn.onclick = async () => {
      state.activeConvId = btn.dataset.openConv;
      state.editingMsgId = null;
      render();
      await loadMessages(state.activeConvId);
    };
  });

  const stBtn = document.getElementById("new-status-btn");
  if (stBtn) stBtn.onclick = openStatusModal;

  const editProfBtn = document.getElementById("edit-profile-btn");
  if (editProfBtn) editProfBtn.onclick = () => { state.gate = "profile"; state.error = ""; render(); };

  const cfgBtn = document.getElementById("settings-cfg-btn");
  if (cfgBtn) cfgBtn.onclick = openConfigModal;

  const logoutBtn = document.getElementById("logout-btn");
  if (logoutBtn) logoutBtn.onclick = handleSignOut;

  appEl.querySelectorAll("[data-theme-opt]").forEach((b) => {
    b.onclick = () => { state.prefs.theme = b.dataset.themeOpt; savePrefs(state.prefs); render(); };
  });
  appEl.querySelectorAll("[data-font-opt]").forEach((b) => {
    b.onclick = () => { state.prefs.font = b.dataset.fontOpt; savePrefs(state.prefs); render(); };
  });
  appEl.querySelectorAll("[data-wp-opt]").forEach((b) => {
    b.onclick = () => { state.prefs.wallpaper = b.dataset.wpOpt; savePrefs(state.prefs); render(); };
  });

  const backBtn = document.getElementById("chat-back-btn");
  if (backBtn) backBtn.onclick = () => { state.activeConvId = null; render(); };

  const cancelEdit = document.getElementById("cancel-edit-btn");
  if (cancelEdit) cancelEdit.onclick = () => { state.editingMsgId = null; state.editingMsgBody = ""; render(); };

  appEl.querySelectorAll("[data-edit-msg]").forEach((b) => {
    b.onclick = () => {
      state.editingMsgId = b.dataset.editMsg;
      state.editingMsgBody = b.dataset.editBody;
      render();
      document.getElementById("composer-input")?.focus();
    };
  });
  appEl.querySelectorAll("[data-del-msg]").forEach((b) => {
    b.onclick = async () => {
      const res = await client.deleteMessage(b.dataset.delMsg);
      if (!res.ok) return toast(res.error, "error");
      await loadMessages(state.activeConvId);
    };
  });

  const micBtn = document.getElementById("mic-btn");
  if (micBtn) {
    micBtn.onclick = async () => {
      if (state.recording && state.mediaRecorder) {
        state.mediaRecorder.stop();
        return;
      }
      try {
        const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
        const mr = new MediaRecorder(stream);
        state.recordedChunks = [];
        mr.ondataavailable = (ev) => { if (ev.data.size > 0) state.recordedChunks.push(ev.data); };
        mr.onstop = async () => {
          stream.getTracks().forEach((t) => t.stop());
          state.recording = false;
          const blob = new Blob(state.recordedChunks, { type: "audio/webm" });
          const path = `${state.activeConvId}/${Date.now()}.webm`;
          const up = await client.uploadFile("voice-messages", path, blob, false);
          if (!up.ok) return toast(up.error, "error");
          const sent = await client.sendMessage({
            conversationId: state.activeConvId,
            senderId: state.session.userId,
            type: "voice",
            body: "Voice message",
            mediaPath: up.data,
            mimeType: "audio/webm"
          });
          if (!sent.ok) return toast(sent.error, "error");
          await loadMessages(state.activeConvId);
        };
        state.mediaRecorder = mr;
        state.recording = true;
        mr.start();
        render();
      } catch {
        toast("Microphone access denied or unavailable.", "error");
      }
    };
  }

  const form = document.getElementById("composer-form");
  if (form) {
    const inp = document.getElementById("composer-input");
    inp.onkeydown = (e) => {
      if (e.key === "Enter" && !e.shiftKey) {
        e.preventDefault();
        form.requestSubmit();
      }
    };
    form.onsubmit = async (e) => {
      e.preventDefault();
      const text = inp.value.trim();
      if (!text || !state.activeConvId) return;
      if (state.editingMsgId) {
        const res = await client.editMessage(state.editingMsgId, text);
        if (!res.ok) return toast(res.error, "error");
        state.editingMsgId = null;
        state.editingMsgBody = "";
      } else {
        const res = await client.sendMessage({
          conversationId: state.activeConvId,
          senderId: state.session.userId,
          type: "text",
          body: text
        });
        if (!res.ok) return toast(res.error, "error");
      }
      inp.value = "";
      await loadMessages(state.activeConvId);
    };
  }
}

async function handleSignOut() {
  realtime.disconnect();
  await client.signOut();
  state.session = null;
  state.profile = null;
  state.conversations = [];
  state.messages = [];
  state.activeConvId = null;
  state.gate = "login";
  state.error = "";
  toast("Signed out.");
  render();
}

function render() {
  switch (state.gate) {
    case "login": renderLogin(); break;
    case "otp": renderOtp(); break;
    case "retry": renderRetry(); break;
    case "profile": renderProfileSetup(); break;
    case "app": renderApp(); break;
    default: break;
  }
}

bootstrap();
