import http from "node:http";
import { createProxyHandler } from "./lib/proxyCore.mjs";

let appCheckVerifier = async () => false;

async function initOptionalAppCheck() {
  if (String(process.env.REQUIRE_APP_CHECK || "false").toLowerCase() !== "true") {
    return;
  }
  const { initializeApp, getApps } = await import("firebase-admin/app");
  const { getAppCheck } = await import("firebase-admin/app-check");
  if (getApps().length === 0) {
    initializeApp({
      projectId: process.env.FIREBASE_PROJECT_ID || undefined,
    });
  }
  appCheckVerifier = async (token) => {
    const claims = await getAppCheck().verifyToken(token);
    return Boolean(claims && claims.appId);
  };
}

await initOptionalAppCheck();

const handler = createProxyHandler({
  verifyAppCheckToken: (token) => appCheckVerifier(token),
});

const port = Number(process.env.PORT || 8080);
const server = http.createServer((req, res) => {
  handler(req, res).catch((err) => {
    res.statusCode = 500;
    res.setHeader("Content-Type", "application/json; charset=utf-8");
    res.end(JSON.stringify({ error: err?.message || "Internal proxy error" }));
  });
});

server.listen(port, () => {
  console.log(`Focus TeleHealth AI proxy listening on port ${port}`);
});

