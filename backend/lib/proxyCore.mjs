const DEFAULT_MODELS = [
  "gemini-3.1-flash-lite",
  "gemini-3.5-flash-lite",
  "gemini-flash-lite-latest",
  "gemini-3.8-flash",
];

const MAX_BODY_BYTES = 16 * 1024;
const MAX_PROMPT_CHARS = 6000;

/**
 * Extracts text from a Gemini Developer REST response while skipping thinking parts.
 */
export function extractGeminiText(data) {
  const candidates = data?.candidates;
  if (!Array.isArray(candidates) || candidates.length === 0) {
    const reason = data?.promptFeedback?.blockReason || "No candidates returned";
    throw new Error(`Gemini returned empty or blocked response: ${reason}`);
  }
  const parts = candidates[0]?.content?.parts || [];
  const text = parts
    .filter((p) => p && p.thought !== true && typeof p.text === "string")
    .map((p) => p.text)
    .join("")
    .trim();

  if (!text) {
    const finishReason = candidates[0]?.finishReason || "UNKNOWN";
    throw new Error(`Gemini returned empty text (finishReason=${finishReason})`);
  }
  return text;
}

/**
 * Simple fixed-window per-key rate limiter suitable for single-instance Cloud Run / Functions protection.
 */
export function createRateLimiter({ maxPerMinute = 30, now = () => Date.now() } = {}) {
  const buckets = new Map();

  return function allow(clientKey) {
    const currentMs = now();
    const key = String(clientKey || "unknown");
    const entry = buckets.get(key);

    if (!entry || currentMs - entry.windowStart >= 60_000) {
      if (buckets.size > 5000) buckets.clear();
      buckets.set(key, { count: 1, windowStart: currentMs });
      return { allowed: true, remaining: Math.max(0, maxPerMinute - 1) };
    }

    if (entry.count >= maxPerMinute) {
      return { allowed: false, remaining: 0 };
    }

    entry.count += 1;
    return { allowed: true, remaining: Math.max(0, maxPerMinute - entry.count) };
  };
}

/**
 * Creates a request handler compatible with both Node http.IncomingMessage/ServerResponse
 * and Firebase Functions v2 / Express-like req/res objects.
 */
export function createProxyHandler({
  apiKeyProvider = () => process.env.GEMINI_API_KEY || "",
  requireAppCheck = () => String(process.env.REQUIRE_APP_CHECK || "false").toLowerCase() === "true",
  verifyAppCheckToken = async () => false,
  fetchFn = globalThis.fetch,
  models = DEFAULT_MODELS,
  rateLimiter = createRateLimiter({
    maxPerMinute: Number(process.env.RATE_LIMIT_MAX_PER_MIN || 30),
  }),
} = {}) {
  return async function handleRequest(req, res) {
    const sendJson = (statusCode, obj) => {
      const payload = JSON.stringify(obj);
      res.statusCode = statusCode;
      res.setHeader("Content-Type", "application/json; charset=utf-8");
      res.setHeader("Cache-Control", "no-store");
      res.end(payload);
    };

    const method = (req.method || "GET").toUpperCase();
    const urlPath = (req.url || "/").split("?")[0];

    if (method === "GET" && (urlPath === "/health" || urlPath === "/")) {
      return sendJson(200, { ok: true, service: "focus-telehealth-ai-proxy" });
    }

    if (method !== "POST") {
      return sendJson(405, { error: "Method not allowed. Use POST." });
    }

    // Rate limiting by forwarded IP or socket address
    const forwardedFor = req.headers?.["x-forwarded-for"];
    const clientIp = Array.isArray(forwardedFor)
      ? forwardedFor[0]
      : typeof forwardedFor === "string"
        ? forwardedFor.split(",")[0].trim()
        : req.socket?.remoteAddress || "unknown";

    const rate = rateLimiter(clientIp);
    if (!rate.allowed) {
      return sendJson(429, { error: "Rate limit exceeded. Please wait a minute and retry." });
    }

    // Optional strict Firebase App Check verification
    if (requireAppCheck()) {
      const token = req.headers?.["x-firebase-appcheck"];
      const tokenStr = Array.isArray(token) ? token[0] : token;
      if (!tokenStr || typeof tokenStr !== "string") {
        return sendJson(401, { error: "Missing X-Firebase-AppCheck attestation token." });
      }
      try {
        const valid = await verifyAppCheckToken(tokenStr);
        if (!valid) {
          return sendJson(401, { error: "Invalid Firebase App Check token." });
        }
      } catch (err) {
        return sendJson(401, { error: `App Check verification failed: ${err.message}` });
      }
    }

    // Parse body (supports already-parsed req.body in Firebase Functions OR raw Node stream)
    let bodyObj = req.body;
    if (!bodyObj || typeof bodyObj !== "object") {
      try {
        const chunks = [];
        let total = 0;
        for await (const chunk of req) {
          total += chunk.length;
          if (total > MAX_BODY_BYTES) {
            return sendJson(413, { error: "Payload too large." });
          }
          chunks.push(chunk);
        }
        const raw = Buffer.concat(chunks).toString("utf8").trim();
        bodyObj = raw ? JSON.parse(raw) : {};
      } catch {
        return sendJson(400, { error: "Invalid JSON request body." });
      }
    }

    const prompt = typeof bodyObj.prompt === "string" ? bodyObj.prompt.trim() : "";
    if (!prompt) {
      return sendJson(400, { error: "Missing required 'prompt' field." });
    }
    if (prompt.length > MAX_PROMPT_CHARS) {
      return sendJson(400, { error: `Prompt exceeds maximum allowed length (${MAX_PROMPT_CHARS} chars).` });
    }

    const apiKey = String(apiKeyProvider() || "").trim();
    if (!apiKey) {
      return sendJson(500, { error: "Server configuration error: GEMINI_API_KEY is not set." });
    }

    const geminiPayload = JSON.stringify({
      contents: [{ parts: [{ text: prompt }] }],
      generationConfig: {
        temperature: 0.3,
        maxOutputTokens: 2048,
        responseMimeType: "application/json",
      },
    });

    let lastStatus = 502;
    let lastError = "Failed to contact Gemini API.";

    for (const model of models) {
      const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`;
      try {
        const upstream = await fetchFn(endpoint, {
          method: "POST",
          headers: {
            "Content-Type": "application/json; charset=utf-8",
            "x-goog-api-key": apiKey,
          },
          body: geminiPayload,
        });

        const rawResp = await upstream.text();
        let parsed = {};
        try {
          parsed = rawResp ? JSON.parse(rawResp) : {};
        } catch {
          parsed = {};
        }

        if (upstream.ok) {
          const text = extractGeminiText(parsed);
          return sendJson(200, { text, model });
        }

        lastStatus = upstream.status;
        lastError = parsed?.error?.message || `Gemini HTTP ${upstream.status}`;
        if (upstream.status === 400 || upstream.status === 401 || upstream.status === 403) {
          return sendJson(upstream.status, { error: lastError });
        }
      } catch (err) {
        lastStatus = 502;
        lastError = err?.message || "Upstream network failure";
      }
    }

    return sendJson(lastStatus >= 400 ? lastStatus : 502, { error: lastError });
  };
}
