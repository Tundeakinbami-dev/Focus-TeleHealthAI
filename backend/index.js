import { onRequest } from "firebase-functions/v2/https";
import { defineSecret } from "firebase-functions/params";
import { initializeApp, getApps } from "firebase-admin/app";
import { getAppCheck } from "firebase-admin/app-check";
import { createProxyHandler } from "./lib/proxyCore.mjs";

const geminiApiKeySecret = defineSecret("GEMINI_API_KEY");

if (getApps().length === 0) {
  initializeApp();
}

const handler = createProxyHandler({
  apiKeyProvider: () => geminiApiKeySecret.value() || process.env.GEMINI_API_KEY || "",
  requireAppCheck: () => String(process.env.REQUIRE_APP_CHECK || "true").toLowerCase() === "true",
  verifyAppCheckToken: async (token) => {
    const claims = await getAppCheck().verifyToken(token);
    return Boolean(claims && claims.appId);
  },
});

export const analyzeWellbeing = onRequest(
  {
    region: "us-central1",
    secrets: [geminiApiKeySecret],
    cors: false,
    maxInstances: 10,
  },
  async (req, res) => {
    await handler(req, res);
  }
);
