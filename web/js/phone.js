export const SUPPORTED_COUNTRIES = [
  { name: "India", dialCode: "+91", flag: "\uD83C\uDDEE\uD83C\uDDF3", iso: "IN", minDigits: 10, maxDigits: 10 },
  { name: "United States", dialCode: "+1", flag: "\uD83C\uDDFA\uD83C\uDDF8", flagAlt: "US", iso: "US", minDigits: 10, maxDigits: 10 },
  { name: "United Kingdom", dialCode: "+44", flag: "\uD83C\uDDEC\uD83C\uDDE7", iso: "GB", minDigits: 10, maxDigits: 10 },
  { name: "United Arab Emirates", dialCode: "+971", flag: "\uD83C\uDDE6\uD83C\uDDEA", iso: "AE", minDigits: 9, maxDigits: 9 },
  { name: "Singapore", dialCode: "+65", flag: "\uD83C\uDDF8\uD83C\uDDEC", iso: "SG", minDigits: 8, maxDigits: 8 },
  { name: "Australia", dialCode: "+61", flag: "\uD83C\uDDE6\uD83C\uDDFA", iso: "AU", minDigits: 9, maxDigits: 9 },
  { name: "Canada", dialCode: "+1", flag: "\uD83C\uDDE8\uD83C\uDDE6", iso: "CA", minDigits: 10, maxDigits: 10 },
  { name: "Germany", dialCode: "+49", flag: "\uD83C\uDDE9\uD83C\uDDEA", iso: "DE", minDigits: 10, maxDigits: 11 },
  { name: "France", dialCode: "+33", flag: "\uD83C\uDDEB\uD83C\uDDF7", iso: "FR", minDigits: 9, maxDigits: 9 },
  { name: "Brazil", dialCode: "+55", flag: "\uD83C\uDDE7\uD83C\uDDF7", iso: "BR", minDigits: 10, maxDigits: 11 }
];

export function normalizeLocalDigits(value, country) {
  const dialDigits = country.dialCode.replace(/\D/g, "");
  const trimmed = String(value || "").trim();
  let digits = trimmed.replace(/\D/g, "");

  if (trimmed.startsWith("+") && digits.startsWith(dialDigits) && digits.length > dialDigits.length) {
    digits = digits.slice(dialDigits.length);
  } else if (dialDigits === "91" && digits.startsWith("91") && digits.length === 12) {
    digits = digits.slice(2);
  }
  if (digits.startsWith("0") && digits.length === country.maxDigits + 1) {
    digits = digits.slice(1);
  }
  return digits.slice(0, 15);
}

export function buildE164(country, rawInput) {
  const dialDigits = country.dialCode.replace(/\D/g, "");
  const localDigits = normalizeLocalDigits(rawInput, country);
  return localDigits ? `+${dialDigits}${localDigits}` : "";
}

export function normalizePhoneE164(raw) {
  const digits = String(raw || "").replace(/\D/g, "");
  return digits ? `+${digits}` : "";
}

export function escapeHtml(value) {
  return String(value ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

export function safeUrl(url) {
  const s = String(url || "").trim();
  if (!s) return "";
  if (/^https?:\/\//i.test(s) || /^blob:/i.test(s) || /^data:image\//i.test(s)) return s;
  return "";
}

export function formatShortTime(iso) {
  if (!iso) return "";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  const now = new Date();
  const sameDay = d.toDateString() === now.toDateString();
  const y = new Date(now);
  y.setDate(now.getDate() - 1);
  if (sameDay) return d.toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
  if (d.toDateString() === y.toDateString()) return "Yesterday";
  return d.toLocaleDateString([], { month: "short", day: "numeric" });
}

export function formatClock(iso) {
  if (!iso) return "";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  return d.toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
}

export function formatRelative(iso) {
  if (!iso) return "";
  const diffMs = Math.max(0, Date.now() - new Date(iso).getTime());
  const mins = Math.floor(diffMs / 60000);
  if (mins < 1) return "Just now";
  if (mins < 60) return `${mins}m ago`;
  const hrs = Math.floor(mins / 60);
  if (hrs < 24) return `${hrs}h ago`;
  return `${Math.floor(hrs / 24)}d ago`;
}

export function avatarColorFor(name) {
  const palette = ["#1769E8", "#0F9D6B", "#6D28D9", "#E65100", "#0284C7", "#C026D3", "#DC2626"];
  const s = String(name || "H");
  let hash = 0;
  for (let i = 0; i < s.length; i++) hash = (hash * 31 + s.charCodeAt(i)) | 0;
  return palette[Math.abs(hash) % palette.length];
}
