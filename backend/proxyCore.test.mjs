import test from "node:test";
import assert from "node:assert/strict";
import { createProxyHandler, createRateLimiter, extractGeminiText } from "./lib/proxyCore.mjs";

function createMockRes() {
  return {
    statusCode: 0,
    headers: {},
    body: "",
    setHeader(k, v) {
      this.headers[k.toLowerCase()] = v;
    },
    end(payload) {
      this.body = payload;
    },
    json() {
      return JSON.parse(this.body);
    },
  };
}

test("GET /health returns 200 ok", async () => {
  const handler = createProxyHandler({ apiKeyProvider: () => "k" });
  const res = createMockRes();
  await handler({ method: "GET", url: "/health", headers: {} }, res);
  assert.equal(res.statusCode, 200);
  assert.equal(res.json().ok, true);
});

test("rejects missing prompt or non-POST method", async () => {
  const handler = createProxyHandler({ apiKeyProvider: () => "k" });
  const resPut = createMockRes();
  await handler({ method: "PUT", url: "/analyze", headers: {} }, resPut);
  assert.equal(resPut.statusCode, 405);

  const resEmpty = createMockRes();
  await handler({ method: "POST", url: "/analyze", headers: {}, body: {} }, resEmpty);
  assert.equal(resEmpty.statusCode, 400);
});

test("enforces Firebase App Check token when REQUIRE_APP_CHECK is true", async () => {
  const handler = createProxyHandler({
    apiKeyProvider: () => "k",
    requireAppCheck: () => true,
    verifyAppCheckToken: async (t) => t === "valid-token",
  });

  const missingRes = createMockRes();
  await handler(
    { method: "POST", url: "/analyze", headers: {}, body: { prompt: "Explain 72 bpm" } },
    missingRes
  );
  assert.equal(missingRes.statusCode, 401);

  const badRes = createMockRes();
  await handler(
    {
      method: "POST",
      url: "/analyze",
      headers: { "x-firebase-appcheck": "invalid" },
      body: { prompt: "Explain 72 bpm" },
    },
    badRes
  );
  assert.equal(badRes.statusCode, 401);
});

test("cascades past 503 model to working model and returns JSON", async () => {
  const calls = [];
  const handler = createProxyHandler({
    apiKeyProvider: () => "secret-key",
    requireAppCheck: () => false,
    models: ["gemini-3.8-flash", "gemini-3.1-flash-lite"],
    fetchFn: async (url) => {
      calls.push(url);
      if (url.includes("gemini-3.8-flash")) {
        return {
          ok: false,
          status: 503,
          text: async () => JSON.stringify({ error: { message: "High demand" } }),
        };
      }
      return {
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify({
            candidates: [
              {
                content: {
                  parts: [
                    { thought: true, text: "thinking" },
                    { text: '{"statusBadge":"Normal","plainMeaning":"Balanced."}' },
                  ],
                },
                finishReason: "STOP",
              },
            ],
          }),
      };
    },
  });

  const res = createMockRes();
  await handler(
    { method: "POST", url: "/analyze", headers: {}, body: { prompt: "Explain 72 bpm" } },
    res
  );
  assert.equal(res.statusCode, 200);
  assert.equal(calls.length, 2);
  assert.equal(res.json().model, "gemini-3.1-flash-lite");
  assert.equal(res.json().text, '{"statusBadge":"Normal","plainMeaning":"Balanced."}');
});

test("rate limiter blocks requests after limit", () => {
  let time = 1000;
  const limiter = createRateLimiter({ maxPerMinute: 2, now: () => time });
  assert.equal(limiter("1.2.3.4").allowed, true);
  assert.equal(limiter("1.2.3.4").allowed, true);
  assert.equal(limiter("1.2.3.4").allowed, false);
  time += 61_000;
  assert.equal(limiter("1.2.3.4").allowed, true);
});

test("extractGeminiText ignores thinking parts", () => {
  const out = extractGeminiText({
    candidates: [
      {
        content: {
          parts: [
            { thought: true, text: "secret thoughts" },
            { text: '{"ok":true}' },
          ],
        },
      },
    ],
  });
  assert.equal(out, '{"ok":true}');
});

