/**
 * Kuro Email OTP Verification Relay (Cloudflare Worker + Resend + KV)
 *
 * Keeps all email provider credentials strictly on the server so verification
 * codes are delivered exclusively to the real owner's email inbox.
 *
 * Required Cloudflare Worker bindings / secrets:
 * - KV Namespace binding: OTP_KV
 * - Secret: RESEND_API_KEY   (from https://resend.com/api-keys)
 * - Secret / Var: FROM_EMAIL (verified sender, e.g. "Kuro <no-reply@tudominio.com>")
 * - Secret (recommended): OTP_PEPPER (random 32+ char string)
 *
 * Endpoints:
 * - POST /request-code { email, purpose: "signup"|"signin"|"switch", language: "es"|"en" }
 * - POST /verify-code  { email, purpose: "signup"|"signin"|"switch", code: "123456" }
 */

const OTP_TTL_SEC = 600; // 10 minutes
const RESEND_COOLDOWN_SEC = 30;
const MAX_ATTEMPTS = 5;
const MAX_BODY_BYTES = 4096;
const MAX_REQUESTS_PER_IP_10M = 20;
const MAX_VERIFY_PER_IP_10M = 40;
const MAX_REQUESTS_PER_EMAIL_1H = 10;

const ALLOWED_PURPOSES = new Set(["signup", "signin", "switch"]);
const EMAIL_REGEX = /^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$/i;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method !== "POST") {
      return jsonResponse({ ok: false, error: "Method not allowed." }, 405);
    }

    if (!env || !env.OTP_KV || !env.RESEND_API_KEY || !env.FROM_EMAIL) {
      return jsonResponse(
        { ok: false, error: "Server verification service is not fully configured." },
        500
      );
    }

    const body = await readJsonLimited(request, MAX_BODY_BYTES);
    if (!body || typeof body !== "object") {
      return jsonResponse({ ok: false, error: "Invalid JSON payload." }, 400);
    }

    if (url.pathname === "/request-code") {
      return handleRequestCode(request, env, body);
    }
    if (url.pathname === "/verify-code") {
      return handleVerifyCode(request, env, body);
    }

    return jsonResponse({ ok: false, error: "Not found." }, 404);
  },
};

async function handleRequestCode(request, env, body) {
  const email = normalizeEmail(body.email);
  const purpose = typeof body.purpose === "string" ? body.purpose.trim().toLowerCase() : "";
  const isEnglish = body.language === "en";

  if (!email) {
    return jsonResponse(
      { ok: false, error: isEnglish ? "Enter a valid email address." : "Ingresa un correo electrónico válido." },
      400
    );
  }
  if (!ALLOWED_PURPOSES.has(purpose)) {
    return jsonResponse(
      { ok: false, error: isEnglish ? "Invalid verification purpose." : "Tipo de verificación inválido." },
      400
    );
  }

  const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
  const ipKey = `rl:${await sha256Hex(`ip:${clientIp}`)}`;
  const emailHourKey = `emh:${await sha256Hex(`emh:${email}`)}`;
  const cooldownKey = `cooldown:${await sha256Hex(`cd:${email}`)}`;

  const ipAllowed = await incrementCounter(env.OTP_KV, ipKey, MAX_REQUESTS_PER_IP_10M, 600);
  if (!ipAllowed) {
    return jsonResponse(
      {
        ok: false,
        resendAfterSec: 60,
        error: isEnglish
          ? "Too many verification requests. Please wait a minute."
          : "Demasiadas solicitudes de código. Espera un minuto.",
      },
      429
    );
  }

  const emailAllowed = await incrementCounter(env.OTP_KV, emailHourKey, MAX_REQUESTS_PER_EMAIL_1H, 3600);
  if (!emailAllowed) {
    return jsonResponse(
      {
        ok: false,
        resendAfterSec: 300,
        error: isEnglish
          ? "Hourly code limit reached for this email. Try again later."
          : "Alcanzaste el límite de códigos por hora para este correo. Intenta más tarde.",
      },
      429
    );
  }

  const cooldownUntilRaw = await env.OTP_KV.get(cooldownKey);
  if (cooldownUntilRaw) {
    const cooldownUntil = Number(cooldownUntilRaw);
    const waitSec = Math.max(1, Math.ceil((cooldownUntil - Date.now()) / 1000));
    if (waitSec > 0 && Number.isFinite(cooldownUntil) && cooldownUntil > Date.now()) {
      return jsonResponse(
        {
          ok: false,
          resendAfterSec: waitSec,
          error: isEnglish
            ? `Wait ${waitSec}s before requesting another code.`
            : `Espera ${waitSec}s antes de pedir otro código.`,
        },
        429
      );
    }
  }

  const code = generateSixDigitCode();
  const salt = generateRandomHex(16);
  const hash = await hashOtpCode(code, salt, email, purpose, env.OTP_PEPPER || "");
  const nowMs = Date.now();
  const expiresAtMs = nowMs + OTP_TTL_SEC * 1000;

  const otpKey = `otp:${purpose}:${await sha256Hex(email)}`;
  const record = {
    hash,
    salt,
    attemptsRemaining: MAX_ATTEMPTS,
    expiresAtMs,
  };

  await env.OTP_KV.put(otpKey, JSON.stringify(record), { expirationTtl: OTP_TTL_SEC });
  await env.OTP_KV.put(cooldownKey, String(nowMs + RESEND_COOLDOWN_SEC * 1000), {
    expirationTtl: Math.max(60, RESEND_COOLDOWN_SEC),
  });

  const sentOk = await sendVerificationEmail(env, email, code, purpose, isEnglish);
  if (!sentOk) {
    await env.OTP_KV.delete(otpKey);
    return jsonResponse(
      {
        ok: false,
        error: isEnglish
          ? "Could not deliver the verification email right now. Try again shortly."
          : "No se pudo enviar el correo de verificación en este momento. Intenta de nuevo.",
      },
      502
    );
  }

  return jsonResponse(
    {
      ok: true,
      expiresInSec: OTP_TTL_SEC,
      resendAfterSec: RESEND_COOLDOWN_SEC,
      attemptsRemaining: MAX_ATTEMPTS,
    },
    200
  );
}

async function handleVerifyCode(request, env, body) {
  const email = normalizeEmail(body.email);
  const purpose = typeof body.purpose === "string" ? body.purpose.trim().toLowerCase() : "";
  const code = typeof body.code === "string" ? body.code.trim() : "";

  if (!email || !ALLOWED_PURPOSES.has(purpose) || !/^\d{6}$/.test(code)) {
    return jsonResponse(
      { ok: false, verified: false, error: "Invalid verification data." },
      400
    );
  }

  const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
  const ipVerifyKey = `rlv:${await sha256Hex(`ip:${clientIp}`)}`;
  const ipAllowed = await incrementCounter(env.OTP_KV, ipVerifyKey, MAX_VERIFY_PER_IP_10M, 600);
  if (!ipAllowed) {
    return jsonResponse(
      {
        ok: false,
        verified: false,
        error: "Too many verification attempts. Wait a moment and try again.",
      },
      429
    );
  }

  const otpKey = `otp:${purpose}:${await sha256Hex(email)}`;
  const raw = await env.OTP_KV.get(otpKey);
  if (!raw) {
    return jsonResponse(
      {
        ok: false,
        verified: false,
        attemptsRemaining: 0,
        error: "Verification code expired or was not found. Request a new one.",
      },
      401
    );
  }

  let record;
  try {
    record = JSON.parse(raw);
  } catch {
    await env.OTP_KV.delete(otpKey);
    return jsonResponse(
      { ok: false, verified: false, attemptsRemaining: 0, error: "Invalid verification state." },
      401
    );
  }

  if (!record || typeof record.hash !== "string" || typeof record.salt !== "string" || Date.now() > Number(record.expiresAtMs)) {
    await env.OTP_KV.delete(otpKey);
    return jsonResponse(
      {
        ok: false,
        verified: false,
        attemptsRemaining: 0,
        error: "Verification code expired. Request a new one.",
      },
      401
    );
  }

  const candidateHash = await hashOtpCode(code, record.salt, email, purpose, env.OTP_PEPPER || "");
  if (timingSafeEqualHex(candidateHash, record.hash)) {
    await env.OTP_KV.delete(otpKey); // Single-use invalidation
    return jsonResponse({ ok: true, verified: true }, 200);
  }

  const remaining = Math.max(0, (Number(record.attemptsRemaining) || MAX_ATTEMPTS) - 1);
  if (remaining === 0) {
    await env.OTP_KV.delete(otpKey);
  } else {
    const nextRecord = { ...record, attemptsRemaining: remaining };
    const expirationSec = Math.max(
      Math.floor(Date.now() / 1000) + 60,
      Math.floor(Number(record.expiresAtMs) / 1000)
    );
    await env.OTP_KV.put(otpKey, JSON.stringify(nextRecord), { expiration: expirationSec });
  }

  return jsonResponse(
    {
      ok: false,
      verified: false,
      attemptsRemaining: remaining,
      error:
        remaining === 0
          ? "Too many failed attempts. Request a new code."
          : `Incorrect code. ${remaining} attempt(s) remaining.`,
    },
    401
  );
}

async function sendVerificationEmail(env, toEmail, code, purpose, isEnglish) {
  const isSignup = purpose === "signup";
  const subject = isEnglish
    ? isSignup
      ? "Your Kuro account verification code"
      : "Your Kuro sign-in code"
    : isSignup
      ? "Tu código para crear tu cuenta en Kuro"
      : "Tu código para iniciar sesión en Kuro";

  const intro = isEnglish
    ? isSignup
      ? "Use this 6-digit code to verify your email address and finish creating your Kuro account:"
      : "Use this 6-digit code to verify your email address and sign in to Kuro:"
    : isSignup
      ? "Usa este código de 6 dígitos para verificar tu correo y terminar de crear tu cuenta en Kuro:"
      : "Usa este código de 6 dígitos para verificar tu correo e iniciar sesión en Kuro:";

  const footer = isEnglish
    ? "This code expires in 10 minutes and can only be used once. If you did not request it, you can safely ignore this email."
    : "Este código expira en 10 minutos y solo sirve una vez. Si no lo solicitaste, puedes ignorar este correo.";

  const textBody = `${intro}\n\n${code}\n\n${footer}`;
  const htmlBody = `<!doctype html>
<html lang="${isEnglish ? "en" : "es"}">
  <body style="font-family:Arial,sans-serif;background:#f4f4f5;padding:24px;color:#18181b;">
    <div style="max-width:460px;margin:0 auto;background:#ffffff;border-radius:14px;padding:24px;border:1px solid #e4e4e7;">
      <h2 style="margin:0 0 12px;font-size:18px;color:#18181b;">Kuro</h2>
      <p style="margin:0 0 18px;font-size:14px;line-height:1.5;color:#3f3f46;">${intro}</p>
      <div style="font-family:monospace;font-size:28px;font-weight:700;letter-spacing:6px;text-align:center;background:#f4f4f5;border-radius:10px;padding:14px 12px;color:#18181b;">
        ${code}
      </div>
      <p style="margin:18px 0 0;font-size:12px;line-height:1.5;color:#71717a;">${footer}</p>
    </div>
  </body>
</html>`;

  try {
    const resp = await fetch("https://api.resend.com/emails", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${env.RESEND_API_KEY}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        from: env.FROM_EMAIL,
        to: [toEmail],
        subject,
        text: textBody,
        html: htmlBody,
      }),
    });
    return resp.ok;
  } catch {
    return false;
  }
}

async function readJsonLimited(request, maxBytes) {
  const lenHeader = request.headers.get("Content-Length");
  if (lenHeader && Number(lenHeader) > maxBytes) {
    return null;
  }
  try {
    const raw = await request.text();
    if (raw.length > maxBytes) return null;
    return JSON.parse(raw);
  } catch {
    return null;
  }
}

function normalizeEmail(raw) {
  if (typeof raw !== "string") return "";
  const cleaned = raw.trim().toLowerCase();
  if (!cleaned || cleaned.length > 254 || !EMAIL_REGEX.test(cleaned)) return "";
  return cleaned;
}

function generateSixDigitCode() {
  const buf = new Uint32Array(1);
  const limit = 4_294_000_000; // Largest multiple of 1,000,000 below 2^32 (unbiased)
  while (true) {
    crypto.getRandomValues(buf);
    if (buf[0] < limit) {
      return String(buf[0] % 1_000_000).padStart(6, "0");
    }
  }
}

function generateRandomHex(byteLength) {
  const bytes = new Uint8Array(byteLength);
  crypto.getRandomValues(bytes);
  return bytesToHex(bytes);
}

async function hashOtpCode(code, salt, email, purpose, pepper) {
  return sha256Hex(`${pepper}|${salt}|${purpose}|${email}|${code}`);
}

async function sha256Hex(value) {
  const data = new TextEncoder().encode(value);
  const digest = await crypto.subtle.digest("SHA-256", data);
  return bytesToHex(new Uint8Array(digest));
}

function bytesToHex(bytes) {
  let out = "";
  for (let i = 0; i < bytes.length; i++) {
    out += bytes[i].toString(16).padStart(2, "0");
  }
  return out;
}

function timingSafeEqualHex(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function incrementCounter(kv, key, maxCount, ttlSec) {
  const raw = await kv.get(key);
  const current = raw ? Number(raw) : 0;
  if (Number.isFinite(current) && current >= maxCount) {
    return false;
  }
  const next = Number.isFinite(current) ? current + 1 : 1;
  await kv.put(key, String(next), { expirationTtl: Math.max(60, ttlSec) });
  return true;
}

function jsonResponse(payload, status) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
    },
  });
}
