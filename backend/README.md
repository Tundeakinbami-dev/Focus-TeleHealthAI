# Focus TeleHealth AI — Secure Gemini Proxy Backend

This service keeps `GEMINI_API_KEY` strictly on the server so it is never embedded inside distributed Android release APKs.

It supports **two deployment options**:

## Option 1: Google Cloud Run (Recommended — Simple, Free Tier Friendly)

1. Install Google Cloud CLI (`gcloud`) and authenticate:
   ```bash
   gcloud auth login
   gcloud config set project YOUR_GCP_PROJECT_ID
   ```
2. Deploy directly from `backend/` (keep `GEMINI_API_KEY` in Google Secret Manager or runtime env var — never commit `.env`):
   ```bash
   cd backend
   gcloud run deploy focus-telehealth-ai-proxy \
     --source . \
     --region us-central1 \
     --allow-unauthenticated \
     --set-env-vars "REQUIRE_APP_CHECK=false,RATE_LIMIT_MAX_PER_MIN=30" \
     --set-secrets "GEMINI_API_KEY=GEMINI_API_KEY:latest"
   ```
   *(Or for quick initial setup before Secret Manager: `--set-env-vars "GEMINI_API_KEY=YOUR_KEY,REQUIRE_APP_CHECK=false"`).*
3. Copy the resulting `https://focus-telehealth-ai-proxy-xxxxx.a.run.app` URL into your root `local.properties`:
   ```properties
   AI_PROXY_URL=https://focus-telehealth-ai-proxy-xxxxx.a.run.app/analyze
   ```

## Option 2: Firebase Cloud Functions v2 (with Enforced App Check)

1. Ensure `app/google-services.json` is configured for your Firebase project and **Play Integrity** is enabled in **Firebase Console → App Check** using your release keystore's SHA-256 fingerprint.
2. Initialize/select your Firebase project and store your Gemini key as a Firebase secret:
   ```bash
   cd backend
   npm install
   firebase functions:secrets:set GEMINI_API_KEY
   firebase deploy --only functions
   ```
3. Copy the deployed HTTPS URL into `local.properties` as `AI_PROXY_URL`.

## Enforcing Firebase App Check (Recommended Before Wide Distribution)
Once `app/google-services.json` is in `app/` and your release keystore SHA-256 is registered under **Firebase Console → App Check → Apps → Play Integrity**, set:
* `REQUIRE_APP_CHECK=true`
* `FIREBASE_PROJECT_ID=your_firebase_project_id`

Requests without a valid `X-Firebase-AppCheck` token from your genuine signed APK will receive `HTTP 401 Unauthorized`.

## Running Backend Unit Tests Locally
```bash
cd backend
npm test
```
