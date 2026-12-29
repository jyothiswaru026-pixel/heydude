const STORAGE_KEY = "heydude_web_supabase_config_v1";

function sanitizeUrl(raw) {
  return String(raw || "").trim().replace(/\/+$/, "");
}

function sanitizeValue(raw) {
  return String(raw || "").trim();
}

function isPlaceholder(val) {
  const s = sanitizeValue(val).toLowerCase();
  return (
    !s ||
    s.includes("your_project_ref") ||
    s.includes("your_supabase") ||
    s.includes("placeholder") ||
    s.includes("example.supabase.co")
  );
}

export function isServiceRoleKey(key) {
  const s = sanitizeValue(key);
  if (s.toLowerCase().startsWith("sb_secret_") || s.toLowerCase().startsWith("service_role")) return true;
  if (s.split(".").length === 3) {
    try {
      const payload = JSON.parse(atob(s.split(".")[1].replace(/-/g, "+").replace(/_/g, "/")));
      if (payload && payload.role === "service_role") return true;
    } catch {
      return false;
    }
  }
  return false;
}

function getKeyType(key) {
  const s = sanitizeValue(key);
  if (!s) return "missing";
  if (isServiceRoleKey(s)) return "forbidden_service_role";
  if (s.startsWith("sb_publishable_")) return "publishable";
  if (s.startsWith("eyJ")) return "anon_jwt";
  return "custom";
}

function isValidHttpsUrl(url) {
  if (isPlaceholder(url)) return false;
  try {
    const parsed = new URL(url);
    return parsed.protocol === "https:" && parsed.hostname.includes(".");
  } catch {
    return false;
  }
}

function pickFirstValidUrl(...candidates) {
  for (const c of candidates) {
    const clean = sanitizeUrl(c);
    if (isValidHttpsUrl(clean)) return clean;
  }
  return "";
}

function pickFirstValidKey(...candidates) {
  for (const c of candidates) {
    const clean = sanitizeValue(c);
    if (clean && !isPlaceholder(clean) && !isServiceRoleKey(clean)) return clean;
  }
  return "";
}

function readStoredBrowserConfig() {
  if (typeof localStorage === "undefined") return {};
  try {
    const parsed = JSON.parse(localStorage.getItem(STORAGE_KEY) || "{}");
    return parsed && typeof parsed === "object" ? parsed : {};
  } catch {
    return {};
  }
}

function readRuntimeEnv() {
  const runtime = (typeof window !== "undefined" && window.__HEYDUDE_CONFIG__) || {};
  const extra = (typeof window !== "undefined" && window.__ENV__) || {};
  const url = pickFirstValidUrl(
    runtime.supabaseUrl,
    runtime.VITE_SUPABASE_URL,
    runtime.SUPABASE_URL,
    extra.VITE_SUPABASE_URL,
    extra.SUPABASE_URL
  );
  const key = pickFirstValidKey(
    runtime.supabaseAnonKey,
    runtime.supabasePublishableKey,
    runtime.VITE_SUPABASE_ANON_KEY,
    runtime.VITE_SUPABASE_PUBLISHABLE_KEY,
    runtime.SUPABASE_ANON_KEY,
    runtime.SUPABASE_PUBLISHABLE_KEY,
    extra.VITE_SUPABASE_ANON_KEY,
    extra.VITE_SUPABASE_PUBLISHABLE_KEY,
    extra.SUPABASE_ANON_KEY,
    extra.SUPABASE_PUBLISHABLE_KEY
  );
  return { url, key };
}

export function getSupabaseConfig() {
  const env = readRuntimeEnv();
  const stored = readStoredBrowserConfig();
  const storedUrl = pickFirstValidUrl(stored.supabaseUrl);
  const storedKey = pickFirstValidKey(stored.supabaseAnonKey, stored.supabasePublishableKey);

  // Prefer build-time environment config when complete; fall back cleanly to persisted browser config
  // so empty/placeholder build values never break an already-connected browser session.
  let url = "";
  let anonKey = "";
  let source = "none";

  if (env.url && env.key) {
    url = env.url;
    anonKey = env.key;
    source = "env";
  } else if (storedUrl && storedKey) {
    url = storedUrl;
    anonKey = storedKey;
    source = "browser";
  } else {
    url = env.url || storedUrl;
    anonKey = env.key || storedKey;
    source = env.url || env.key ? "env_partial" : storedUrl || storedKey ? "browser_partial" : "none";
  }

  const isConfigured = isValidHttpsUrl(url) && Boolean(anonKey) && !isServiceRoleKey(anonKey);

  return {
    url,
    anonKey,
    isConfigured,
    source,
    auth: {
      persistSession: true,
      autoRefreshToken: true,
      detectSessionInUrl: true
    }
  };
}

export function getSupabaseConfigDiagnostics() {
  const cfg = getSupabaseConfig();
  let projectHost = "";
  try {
    projectHost = cfg.url ? new URL(cfg.url).hostname : "";
  } catch {
    projectHost = "";
  }
  return {
    configured: cfg.isConfigured,
    source: cfg.source,
    projectHost,
    hasKey: Boolean(cfg.anonKey),
    keyType: getKeyType(cfg.anonKey),
    auth: cfg.auth
  };
}

export function saveBrowserSupabaseConfig(url, anonKey) {
  const cleanUrl = sanitizeUrl(url);
  const cleanKey = sanitizeValue(anonKey);
  if (!isValidHttpsUrl(cleanUrl)) {
    throw new Error("Supabase URL must be a valid https:// project URL (for example https://your-ref.supabase.co).");
  }
  if (!cleanKey || isPlaceholder(cleanKey)) {
    throw new Error("Please enter a valid Supabase publishable or anon key.");
  }
  if (isServiceRoleKey(cleanKey)) {
    throw new Error("Never use a service_role or secret key in the browser. Use your publishable / anon key.");
  }
  localStorage.setItem(
    STORAGE_KEY,
    JSON.stringify({ supabaseUrl: cleanUrl, supabaseAnonKey: cleanKey, savedAt: new Date().toISOString() })
  );
}

export function clearBrowserSupabaseConfig() {
  localStorage.removeItem(STORAGE_KEY);
}

export function getRealtimeUrl() {
  const { url, anonKey } = getSupabaseConfig();
  const wsBase = url.replace(/^https:\/\//i, "wss://").replace(/^http:\/\//i, "ws://");
  return `${wsBase}/realtime/v1/websocket?apikey=${encodeURIComponent(anonKey)}&vsn=1.0.0`;
}
