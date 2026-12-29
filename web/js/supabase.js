import { getRealtimeUrl, getSupabaseConfig } from "./config.js";
import { normalizePhoneE164 } from "./phone.js";

const SESSION_KEY = "heydude_web_supabase_session_v1";

export function extractFriendlyError(body, status) {
  let parsed = null;
  try {
    parsed = body ? JSON.parse(body) : null;
  } catch {
    parsed = null;
  }
  const errorCode = String(parsed?.error_code || "").toLowerCase();
  const pgCode = String(parsed?.code || "").toUpperCase();
  const details = String(parsed?.details || "");
  const rawMsg =
    parsed?.msg ||
    parsed?.message ||
    parsed?.error_description ||
    parsed?.error ||
    "";
  const combined = `${rawMsg} ${details}`;

  if (/572006|invalid template name/i.test(rawMsg)) {
    return `${rawMsg} — Supabase sent this number to Twilio instead of matching a Test Phone Number. In Supabase Auth → Providers → Phone → Test Phone Numbers and OTPs, save digits only with no + or spaces (e.g. 91XXXXXXXXXX=123456), verify Test OTPs Valid Until is in the future, and click Save.`;
  }
  if (pgCode === "23505" || /duplicate key|unique constraint/i.test(combined)) {
    if (/username/i.test(combined)) {
      return "This username is already taken. Please choose a different username.";
    }
    return rawMsg ? `This value is already in use: ${rawMsg}` : "This record already exists.";
  }
  if (pgCode === "42501" || /row-level security|violates row-level/i.test(combined)) {
    return "Permission denied by database security policy (RLS). Ensure authenticated users can read, insert, and update their own profile row (auth.uid() = id).";
  }
  if (pgCode === "23503" || /foreign key/i.test(combined)) {
    return "Your authenticated account could not be matched in the database. Please sign in again.";
  }
  if (pgCode === "PGRST204" || pgCode === "42703") {
    return `Profile schema mismatch: ${rawMsg}`;
  }
  if (pgCode === "PGRST205" || pgCode === "42P01") {
    return `Required database table not found: ${rawMsg}`;
  }
  if (status === 429 || errorCode.includes("rate_limit") || /rate limit/i.test(rawMsg)) {
    return rawMsg ? `Rate limit: ${rawMsg}` : "Too many attempts. Please wait a moment and try again.";
  }
  if (errorCode === "otp_expired" || (/expired/i.test(rawMsg) && /invalid/i.test(rawMsg))) {
    return `Invalid or expired OTP code (${rawMsg}). Please check the 6-digit code or request a new one.`;
  }
  if (/expired/i.test(rawMsg)) return `Expired OTP: ${rawMsg}`;
  if (errorCode === "invalid_credentials" || (/invalid/i.test(rawMsg) && /token/i.test(rawMsg))) {
    return `Invalid OTP: ${rawMsg}`;
  }
  if (errorCode === "phone_provider_disabled" || errorCode === "otp_disabled") {
    return `Phone SMS authentication is disabled in Supabase: ${rawMsg}`;
  }
  if (errorCode === "sms_send_failed") return `SMS send failed: ${rawMsg}`;
  if (rawMsg) return rawMsg;
  if (status === 401) return "Session expired. Please sign in again.";
  if (status === 403) return "You do not have permission to perform this action.";
  if (status >= 500) return "Server temporarily unavailable. Please try again shortly.";
  return `Request failed (HTTP ${status}).`;
}

export class SupabaseWebClient {
  constructor(options = {}) {
    this.authOptions = {
      persistSession: options.persistSession ?? true,
      autoRefreshToken: options.autoRefreshToken ?? true,
      detectSessionInUrl: options.detectSessionInUrl ?? true
    };
    this.session = this.authOptions.persistSession ? this.loadSession() : null;
    this.refreshPromise = null;
    this.autoRefreshTimer = null;
    this.onSessionExpired = null;
    if (this.session && this.authOptions.autoRefreshToken) {
      this.scheduleAutoRefresh(this.session);
    }
  }

  loadSession() {
    if (typeof localStorage === "undefined") return null;
    try {
      const raw = localStorage.getItem(SESSION_KEY);
      if (!raw) return null;
      const s = JSON.parse(raw);
      return s?.accessToken && s?.refreshToken && s?.userId ? s : null;
    } catch {
      return null;
    }
  }

  setSession(session) {
    this.session = session;
    clearTimeout(this.autoRefreshTimer);
    this.autoRefreshTimer = null;
    if (this.authOptions.persistSession && typeof localStorage !== "undefined") {
      try {
        if (session) localStorage.setItem(SESSION_KEY, JSON.stringify(session));
        else localStorage.removeItem(SESSION_KEY);
      } catch {
        console.warn("[hey Dude] Could not persist Supabase session in localStorage.");
      }
    }
    if (session && this.authOptions.autoRefreshToken) {
      this.scheduleAutoRefresh(session);
    }
  }

  scheduleAutoRefresh(session) {
    clearTimeout(this.autoRefreshTimer);
    if (!session || typeof setTimeout === "undefined") return;
    const nowSec = Math.floor(Date.now() / 1000);
    const delaySec = Math.max(15, Number(session.expiresAtEpochSec || 0) - nowSec - 60);
    this.autoRefreshTimer = setTimeout(() => {
      if (this.session?.refreshToken) {
        this.refreshSession(this.session.refreshToken);
      }
    }, Math.min(delaySec * 1000, 2147483000));
  }

  detectSessionInUrl() {
    if (!this.authOptions.detectSessionInUrl || typeof window === "undefined") return false;
    const rawHash = String(window.location.hash || "").replace(/^#/, "");
    if (!rawHash || !rawHash.includes("access_token=")) return false;
    const params = new URLSearchParams(rawHash);
    const accessToken = params.get("access_token");
    const refreshToken = params.get("refresh_token");
    if (!accessToken || !refreshToken) return false;
    const expiresIn = Number(params.get("expires_in") || 3600);
    const expiresAt = Math.floor(Date.now() / 1000) + expiresIn;
    let userId = "";
    let phone = "";
    try {
      const jwtPayload = JSON.parse(atob(accessToken.split(".")[1].replace(/-/g, "+").replace(/_/g, "/")));
      userId = String(jwtPayload?.sub || "");
      phone = normalizePhoneE164(jwtPayload?.phone || "");
    } catch {
      return false;
    }
    if (!userId) return false;
    this.setSession({ accessToken, refreshToken, expiresAtEpochSec: expiresAt, userId, phone });
    // Remove tokens from browser URL bar immediately for security
    try {
      window.history.replaceState(null, "", window.location.pathname + window.location.search);
    } catch {
      // Ignore history restriction
    }
    console.info("[hey Dude] Detected and persisted Supabase session from URL.");
    return true;
  }

  isSessionExpired(session = this.session, skewSec = 45) {
    if (!session) return true;
    const now = Math.floor(Date.now() / 1000);
    return now + skewSec >= Number(session.expiresAtEpochSec || 0);
  }

  parseSession(json) {
    const access = json?.access_token;
    const refresh = json?.refresh_token;
    const userId = json?.user?.id;
    if (!access || !refresh || !userId) return null;
    const expiresIn = Number(json.expires_in || 3600);
    const expiresAt = Number(json.expires_at || Math.floor(Date.now() / 1000) + expiresIn);
    return {
      accessToken: access,
      refreshToken: refresh,
      expiresAtEpochSec: expiresAt,
      userId,
      phone: normalizePhoneE164(json.user?.phone || "")
    };
  }

  async ensureValidSession() {
    if (!this.session) return null;
    if (!this.isSessionExpired(this.session)) return this.session;
    return this.refreshSession(this.session.refreshToken);
  }

  async refreshSession(refreshToken) {
    if (this.refreshPromise) return this.refreshPromise;
    const cfg = getSupabaseConfig();
    if (!cfg.isConfigured) return null;

    this.refreshPromise = (async () => {
      try {
        const resp = await fetch(`${cfg.url}/auth/v1/token?grant_type=refresh_token`, {
          method: "POST",
          headers: { apikey: cfg.anonKey, "Content-Type": "application/json" },
          body: JSON.stringify({ refresh_token: refreshToken })
        });
        if (!resp.ok) {
          console.warn(`[hey Dude] Session refresh rejected (HTTP ${resp.status}).`);
          if ([400, 401, 403].includes(resp.status)) {
            this.setSession(null);
            this.onSessionExpired?.();
          }
          return null;
        }
        const parsed = this.parseSession(await resp.json());
        if (parsed) this.setSession(parsed);
        return parsed;
      } catch {
        console.warn("[hey Dude] Network error during session refresh; keeping cached session.");
        return null;
      } finally {
        this.refreshPromise = null;
      }
    })();
    return this.refreshPromise;
  }

  async request(method, path, { body, rawBody, headers = {}, requireAuth = true, retryAuth = true } = {}) {
    const cfg = getSupabaseConfig();
    if (!cfg.isConfigured) {
      return { ok: false, error: "Supabase is not configured. Add your Project URL and Publishable Key.", code: 0 };
    }
    const active = requireAuth ? await this.ensureValidSession() : this.session;
    if (requireAuth && !active) {
      return { ok: false, error: "Please sign in with your phone number.", code: 401 };
    }

    const reqHeaders = { apikey: cfg.anonKey, ...headers };
    if (active?.accessToken) reqHeaders.Authorization = `Bearer ${active.accessToken}`;
    let payload = rawBody;
    if (body !== undefined) {
      reqHeaders["Content-Type"] = reqHeaders["Content-Type"] || "application/json";
      payload = JSON.stringify(body);
    }

    try {
      const resp = await fetch(`${cfg.url}${path}`, { method, headers: reqHeaders, body: payload });
      const text = await resp.text();
      if (resp.status === 401 && requireAuth && retryAuth && active) {
        const refreshed = await this.refreshSession(active.refreshToken);
        if (refreshed) {
          return this.request(method, path, { body, rawBody, headers, requireAuth, retryAuth: false });
        }
      }
      if (!resp.ok) {
        return { ok: false, error: extractFriendlyError(text, resp.status), code: resp.status };
      }
      let data = null;
      if (text) {
        try {
          data = JSON.parse(text);
        } catch {
          data = text;
        }
      }
      return { ok: true, data, code: resp.status };
    } catch {
      return { ok: false, error: "Network unavailable. Check your internet connection and try again.", code: 0 };
    }
  }

  // Auth API (equivalent to supabase.auth.*)
  async signInWithOtp(e164Phone) {
    if (!e164Phone.startsWith("+") || e164Phone.length < 8) {
      return { ok: false, error: "Please enter a valid phone number with country code." };
    }
    return this.request("POST", "/auth/v1/otp", {
      body: { phone: e164Phone, channel: "sms", create_user: true },
      requireAuth: false
    });
  }

  async verifyOtp(e164Phone, token) {
    const clean = String(token || "").replace(/\D/g, "");
    if (clean.length !== 6) {
      return { ok: false, error: "Enter the 6-digit verification code from your SMS." };
    }
    const res = await this.request("POST", "/auth/v1/verify", {
      body: { phone: e164Phone, token: clean, type: "sms" },
      requireAuth: false
    });
    if (!res.ok) return res;
    const session = this.parseSession(res.data);
    if (!session) {
      return { ok: false, error: "Verification succeeded without a valid session. Check Supabase Auth configuration." };
    }
    this.setSession(session);
    return { ok: true, data: session };
  }

  async getUser() {
    const session = await this.ensureValidSession();
    if (!session) return { ok: false, error: "No active session", code: 401 };
    const res = await this.request("GET", "/auth/v1/user", { requireAuth: true });
    if (!res.ok) {
      if (res.code === 401 || res.code === 403) this.setSession(null);
      return res;
    }
    const freshId = String(res.data?.id || "").trim();
    if (!freshId) {
      return { ok: false, error: "Authenticated user ID could not be retrieved from Supabase." };
    }
    const updated = {
      ...this.session,
      userId: freshId,
      phone: normalizePhoneE164(res.data?.phone || "") || this.session.phone
    };
    this.setSession(updated);
    return { ok: true, data: updated };
  }

  async signOut() {
    await this.request("POST", "/auth/v1/logout", { body: {}, requireAuth: true });
    this.setSession(null);
    return { ok: true };
  }

  // Profiles (exact schema: id, username, full_name, avatar_url, about, created_at)
  async getMyProfile(userId) {
    const q = encodeURIComponent(userId);
    const res = await this.request(
      "GET",
      `/rest/v1/profiles?id=eq.${q}&select=id,username,full_name,avatar_url,about,created_at&limit=1`
    );
    if (!res.ok) return res;
    const row = Array.isArray(res.data) ? res.data[0] || null : null;
    return { ok: true, data: row };
  }

  async upsertMyProfile({ id, fullName, username, about, avatarUrl }) {
    const cleanId = String(id || "").trim();
    const cleanName = String(fullName || "").trim();
    const normalizedUser = String(username || "").trim().toLowerCase().replace(/[^a-z0-9_.]/g, "");
    if (!cleanId) return { ok: false, error: "Could not determine authenticated user ID. Please sign in again.", code: 401 };
    if (cleanName.length < 2) return { ok: false, error: "Please enter your full name (at least 2 characters)." };
    if (normalizedUser.length < 3) return { ok: false, error: "Username must be at least 3 characters (letters, numbers, _ or .)." };

    const body = {
      id: cleanId,
      full_name: cleanName,
      username: normalizedUser,
      about: String(about || "").trim() || "Hey Dude! I am using hey Dude."
    };
    if (avatarUrl) body.avatar_url = avatarUrl;

    const res = await this.request("POST", "/rest/v1/profiles?on_conflict=id", {
      body,
      headers: { Prefer: "resolution=merge-duplicates,return=representation" }
    });
    if (!res.ok) return res;
    const row = Array.isArray(res.data) ? res.data[0] : null;
    if (!row) {
      return {
        ok: false,
        error: "Profile could not be read back after saving. Check Supabase RLS policies for public.profiles (SELECT/INSERT/UPDATE where auth.uid() = id)."
      };
    }
    return { ok: true, data: row };
  }

  // Storage
  async uploadFile(bucket, path, file, upsert = true) {
    const res = await this.request("POST", `/storage/v1/object/${bucket}/${path}`, {
      rawBody: file,
      headers: { "Content-Type": file.type || "application/octet-stream", "x-upsert": String(upsert) }
    });
    if (!res.ok) return res;
    return { ok: true, data: path };
  }

  async createSignedUrl(bucket, path, expiresIn = 3600) {
    if (!path) return { ok: true, data: "" };
    if (/^https?:\/\//i.test(path)) return { ok: true, data: path };
    const cfg = getSupabaseConfig();
    const res = await this.request("POST", `/storage/v1/object/sign/${bucket}/${path}`, { body: { expiresIn } });
    if (!res.ok) return { ok: true, data: "" };
    const signed = res.data?.signedURL || "";
    return { ok: true, data: signed.startsWith("http") ? signed : `${cfg.url}/storage/v1${signed}` };
  }

  // Messaging (gracefully returns empty list if optional chat tables aren't created yet)
  async searchUsers(query, myUserId) {
    const q = String(query || "").trim();
    if (!q) return { ok: true, data: [] };
    const enc = encodeURIComponent(q);
    const me = encodeURIComponent(myUserId);
    const res = await this.request(
      "GET",
      `/rest/v1/profiles?or=(full_name.ilike.*${enc}*,username.ilike.*${enc}*)&id=neq.${me}&select=id,username,full_name,avatar_url,about&limit=25`
    );
    return res;
  }

  async getConversations(myUserId) {
    const me = encodeURIComponent(myUserId);
    const res = await this.request(
      "GET",
      `/rest/v1/conversation_members?user_id=eq.${me}&select=conversation_id,role,unread_count,is_pinned,is_archived,conversations(id,type,title,description,avatar_path,last_message_preview,last_message_at)&order=is_pinned.desc`
    );
    if (!res.ok) return res;
    return { ok: true, data: Array.isArray(res.data) ? res.data : [] };
  }

  async getMessages(conversationId) {
    const cid = encodeURIComponent(conversationId);
    const res = await this.request(
      "GET",
      `/rest/v1/messages?conversation_id=eq.${cid}&order=created_at.asc&limit=100`
    );
    if (!res.ok) return res;
    return { ok: true, data: Array.isArray(res.data) ? res.data : [] };
  }

  async sendMessage({ conversationId, senderId, type = "text", body, mediaPath, fileName, mimeType, durationMs }) {
    const payload = {
      conversation_id: conversationId,
      sender_id: senderId,
      type,
      body: body ?? null,
      media_path: mediaPath ?? null,
      file_name: fileName ?? null,
      mime_type: mimeType ?? null,
      duration_ms: durationMs ?? null
    };
    return this.request("POST", "/rest/v1/messages", {
      body: payload,
      headers: { Prefer: "return=representation" }
    });
  }

  async editMessage(messageId, body) {
    const mid = encodeURIComponent(messageId);
    return this.request("PATCH", `/rest/v1/messages?id=eq.${mid}`, {
      body: { body, edited_at: new Date().toISOString() }
    });
  }

  async deleteMessage(messageId) {
    const mid = encodeURIComponent(messageId);
    return this.request("PATCH", `/rest/v1/messages?id=eq.${mid}`, {
      body: { body: null, deleted_for_everyone: true }
    });
  }

  async createDirectConversation(peerUserId) {
    return this.request("POST", "/rest/v1/rpc/create_or_get_direct_conversation", {
      body: { p_peer_user_id: peerUserId }
    });
  }

  async createGroup(title, memberIds) {
    return this.request("POST", "/rest/v1/rpc/create_group_conversation", {
      body: { p_title: title, p_description: "", p_member_ids: memberIds }
    });
  }

  async getStatuses() {
    const now = encodeURIComponent(new Date().toISOString());
    return this.request(
      "GET",
      `/rest/v1/statuses?expires_at=gt.${now}&order=created_at.desc&limit=50`
    );
  }

  async postStatus({ userId, caption, backgroundHex = "#1769E8", type = "text", mediaPath = null }) {
    const expires = new Date(Date.now() + 24 * 3600 * 1000).toISOString();
    return this.request("POST", "/rest/v1/statuses", {
      body: { user_id: userId, type, caption, background_hex: backgroundHex, media_path: mediaPath, expires_at: expires },
      headers: { Prefer: "return=representation" }
    });
  }

  async getCalls() {
    return this.request("GET", "/rest/v1/calls?order=created_at.desc&limit=40");
  }

  async startCall({ callerId, peerUserId, callType = "voice" }) {
    return this.request("POST", "/rest/v1/calls", {
      body: { caller_id: callerId, receiver_id: peerUserId, call_type: callType, status: "ringing" },
      headers: { Prefer: "return=representation" }
    });
  }
}

export class SupabaseRealtimeWeb {
  constructor(client, onEvent) {
    this.client = client;
    this.onEvent = onEvent;
    this.ws = null;
    this.heartbeat = null;
    this.reconnectTimer = null;
    this.ref = 1;
    this.activeUserId = null;
  }

  connect(userId) {
    if (!getSupabaseConfig().isConfigured || !this.client.session) return;
    if (this.activeUserId === userId && this.ws) return;
    this.disconnect();
    this.activeUserId = userId;
    this.open();
  }

  open() {
    const token = this.client.session?.accessToken;
    if (!token || !this.activeUserId) return;
    try {
      this.ws = new WebSocket(getRealtimeUrl());
    } catch {
      return;
    }
    this.ws.onopen = () => {
      const tables = ["messages", "conversations", "conversation_members", "statuses", "calls"];
      this.ws.send(JSON.stringify({
        topic: "realtime:heydude_web",
        event: "phx_join",
        payload: {
          config: {
            broadcast: { self: false },
            presence: { key: this.activeUserId },
            postgres_changes: tables.map((table) => ({ event: "*", schema: "public", table }))
          },
          access_token: token
        },
        ref: String(this.ref++)
      }));
      this.heartbeat = setInterval(() => {
        if (this.ws?.readyState === WebSocket.OPEN) {
          this.ws.send(JSON.stringify({ topic: "phoenix", event: "heartbeat", payload: {}, ref: String(this.ref++) }));
        }
      }, 25000);
    };
    this.ws.onmessage = (evt) => {
      try {
        const msg = JSON.parse(evt.data);
        if (msg.event === "postgres_changes" && msg.payload?.data) {
          this.onEvent(msg.payload.data);
        }
      } catch {
        // Ignore malformed frames
      }
    };
    this.ws.onclose = () => {
      clearInterval(this.heartbeat);
      if (this.activeUserId) {
        this.reconnectTimer = setTimeout(() => this.open(), 4000);
      }
    };
  }

  disconnect() {
    this.activeUserId = null;
    clearInterval(this.heartbeat);
    clearTimeout(this.reconnectTimer);
    if (this.ws) {
      this.ws.onclose = null;
      this.ws.close();
      this.ws = null;
    }
  }
}

let singletonClient = null;

/**
 * Returns the single shared SupabaseWebClient instance for the app lifecycle.
 * Configured with persistSession, autoRefreshToken, and detectSessionInUrl enabled.
 */
export function getSupabaseClient() {
  if (!singletonClient) {
    singletonClient = new SupabaseWebClient({
      persistSession: true,
      autoRefreshToken: true,
      detectSessionInUrl: true
    });
  }
  return singletonClient;
}

export function resetSupabaseClient() {
  if (singletonClient) {
    clearTimeout(singletonClient.autoRefreshTimer);
    singletonClient.autoRefreshTimer = null;
  }
  singletonClient = null;
  return getSupabaseClient();
}

