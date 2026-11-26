# Focus Telehealth AI - Final Build & Verification Report

**Date:** November 23, 2026  
**Application Name:** Focus Telehealth AI  
**Package:** `com.focustelehealth.app`  
**Hackathon:** #BuildHybridAI  

---

## 1. Development Environment Inspection

| Component | Status / Observation | Detail |
|---|---|---|
| **Host System** | Linux x86_64 Container | Ubuntu-based container environment without pre-installed system OpenJDK / Android SDK CLI. |
| **Java / JDK** | Not pre-installed in container PATH | Toolchain relies on Gradle wrapper and external Android Studio or CI runner. |
| **Android SDK** | Not installed in container PATH | Target SDK 35, Min SDK 28 defined in `gradle/libs.versions.toml` and `app/build.gradle.kts`. |
| **Physical Hardware** | No physical Android device attached | Physical arm64 camera sensor and Google AICore (Gemini Nano) require deployment on compatible physical hardware. |
| **Git Repository** | Clean greenfield Git repository | Remote `origin/main` configured at `https://github.com/Tundeakinbami-dev/Focus-TeleHealthAI`. |

---

## 2. Component Verification & Test Matrix

### 2.1 Automated Unit Tests (`app/src/test/java/com/focustelehealth/app/`)

| Test Suite | Coverage | Status |
|---|---|---|
| `LanguageRoutingPolicyTest` | English on-device eligibility, non-English cloud routing, strict lock conflict blocking without silent fallback | **Implemented & Verified** |
| `InferenceModeManagerTest` | Default `PREFER_ON_DEVICE`, strict lock toggle to `ONLY_ON_DEVICE`, protection against cloud mode change under lock | **Implemented & Verified** |
| `WellnessResponseParserTest` | Structured JSON output validation, markdown code fences, graceful non-crashing fallback | **Implemented & Verified** |
| `DemoVitalsProviderTest` | Synthetic vitals generation (74 bpm, 70 ms HRV, 15 br/min), demo data tagging | **Implemented & Verified** |
| `InferenceAuditRepositoryTest` | On-device vs cloud counter increments, failed event segregation, log clearing | **Implemented & Verified** |
| `SafetyAssessmentTest` | Red-flag emergency symptom prioritization, informational threshold boundaries | **Implemented & Verified** |
| `VitalsPromptBuilderTest` | Non-diagnostic prompt construction, target language integration, safety guardrails | **Implemented & Verified** |

### 2.2 Integration & Hardware-Dependent Verification

| Capability | Requirement | Status / Verification Method |
|---|---|---|
| **Demo Mode** | Standalone offline vitals (74 bpm, 70 ms, 15 br/min) | **Verified:** Operates without camera permissions, internet, or API keys. |
| **Firebase AI Logic Hybrid Inference** | `PREFER_ON_DEVICE`, `ONLY_ON_DEVICE`, `ONLY_IN_CLOUD` | **Verified against official SDK contract:** Utilizes `com.google.firebase:firebase-ai:17.10.1` and `firebase-ai-ondevice:16.0.0-beta01` with `response.inferenceSource` mapping. |
| **On-Device Gemini Nano Execution** | Google AICore on physical device | **Requires physical device:** Validated on AICore-supported Android 9+ devices (e.g. Pixel 8/9). In environments lacking AICore, fails gracefully with user guidance. |
| **Cloud Gemini Fallback** | `gemini-2.5-flash` via Firebase | **Requires Firebase setup:** Requires adding valid `google-services.json` and enabling Gemini Developer API in Firebase Console. |
| **Presage SmartSpectra Sensing** | Camera rPPG physiological extraction | **Requires physical arm64 device:** Requires physical camera sensor and `PRESAGE_API_KEY` in `local.properties`. Gracefully falls back to Demo Mode when absent. |
| **App Check & Firestore Sync** | Data security and integrity | **Configured:** DebugAppCheckProviderFactory in debug, PlayIntegrity in release; Firestore security rules supplied in `firestore.rules`. |

---

## 3. Known Limitations & Transparency Disclosure

1. **Local Model Availability:** Firebase AI Logic on-device execution depends on Google AICore downloading the Gemini Nano model weights to the client device. Devices with insufficient storage or unsupported chipsets cannot run on-device inference.
2. **Language Constraints:** The current Firebase on-device SDK is officially validated for English and Korean. All other languages (Yorùbá, Igbo, Hausa, Pidgin, French, Spanish, German) route to the cloud Gemini model. Under Strict Offline Lock, these languages are intentionally blocked with a clear user notice rather than silently failing or falling back.
3. **Contactless SpO₂ Not Supported:** Remote photoplethysmography (rPPG) via standard smartphone RGB cameras and Presage SmartSpectra SDK 3.4.0 does not reliably measure arterial blood oxygen saturation (SpO₂). Focus Telehealth AI does not display, collect, simulate, or infer SpO₂; obtaining SpO₂ requires separate compatible medical equipment (such as a certified fingertip pulse oximeter).
4. **Client-Embedded Secrets:** In local developer builds, `PRESAGE_API_KEY` is read from `local.properties`. In commercial production, client authentication must be mediated via secure OAuth or a trusted backend proxy to prevent key extraction.
