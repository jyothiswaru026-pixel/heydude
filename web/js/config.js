const STORAGE_KEY = "heydude_web_supabase_config_v1";

function sanitizeUrl(raw) {
  return String(raw || "").trim().replace(/\/+$/, "");
}

function isPlaceholder(val) {
  const s = String(val || "").toLowerCase();
  return !s || s.includes("your_project_ref") || s.includes("your_supabase") || s.includes("placeholder");
}

function isServiceRoleKey(key) {
  const s = String(key || "").trim();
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

export function getSupabaseConfig() {
  const runtime = (typeof window !== "undefined" && window.__HEYDUDE_CONFIG__) || {};
  let stored = {};
  try {
    stored = JSON.parse(localStorage.getItem(STORAGE_KEY) || "{}");
  } catch {
    stored = {};
  }

  const url = sanitizeUrl(runtime.supabaseUrl || stored.supabaseUrl || "");
  const anonKey = String(runtime.supabaseAnonKey || stored.supabaseAnonKey || "").trim();
  const valid =
    url.startsWith("https://") &&
    !isPlaceholder(url) &&
    anonKey.length > 0 &&
    !isPlaceholder(anonKey) &&
    !isServiceRoleKey(anonKey);

  return {
    url,
    anonKey,
    isConfigured: valid,
    source: !isPlaceholder(runtime.supabaseUrl) ? "env" : stored.supabaseUrl ? "browser" : "none"
  };
}

export function saveBrowserSupabaseConfig(url, anonKey) {
  const cleanUrl = sanitizeUrl(url);
  const cleanKey = String(anonKey || "").trim();
  if (!cleanUrl.startsWith("https://")) {
    throw new Error("Supabase URL must start with https://");
  }
  if (!cleanKey) {
    throw new Error("Please enter your Supabase publishable / anon key.");
  }
  if (isServiceRoleKey(cleanKey)) {
    throw new Error("Never use a service_role or secret key in the browser. Use your publishable / anon key.");
  }
  localStorage.setItem(STORAGE_KEY, JSON.stringify({ supabaseUrl: cleanUrl, supabaseAnonKey: cleanKey }));
}

export function clearBrowserSupabaseConfig() {
  localStorage.removeItem(STORAGE_KEY);
}

export function getRealtimeUrl() {
  const { url, anonKey } = getSupabaseConfig();
  const wsBase = url.replace(/^https:\/\//i, "wss://").replace(/^http:\/\//i, "ws://");
  return `${wsBase}/realtime/v1/websocket?apikey=${encodeURIComponent(anonKey)}&vsn=1.0.0`;
}
