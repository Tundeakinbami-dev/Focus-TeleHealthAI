# #BuildHybridAI Hackathon Submission: Focus Telehealth AI

## Project Title
**Focus Telehealth AI: Privacy-First Personal Wellbeing Intelligence & Contactless Physiological Measurement Interpretation**

## Tagline / Short Pitch
Understand your wellbeing. Make sense of your body's signals. Keep control of where your information goes with Firebase AI Logic Hybrid Inference and Presage SmartSpectra contactless sensing.

---

## Elevator Pitch (150 words)
Every day, people track physiological metrics like heart rate, breathing cadence, and heart rate variability (HRV). However, they are caught between two bad options: raw numbers with no actionable context, or cloud-only AI assistants that transmit intimate health metrics and facial video to remote servers.

**Focus Telehealth AI** is a native Android application built for the #BuildHybridAI hackathon that bridges this gap. It combines **Presage SmartSpectra contactless camera rPPG sensing** with **Firebase AI Logic Hybrid Inference**. Routine, privacy-sensitive single-turn explanations execute directly on-device using Gemini Nano via Android AICore for instant, zero-cost, offline evaluation. When complex synthesis or multilingual translation (such as Yorùbá, Hausa, Igbo, French, or Spanish) is needed, it seamlessly falls back to cloud-hosted Gemini models—with full runtime transparency and an uncompromised Strict Offline On-Device Lock that gives users complete control over their personal data.

---

## Detailed Project Description

### The Problem
1. **The Interpretation Gap:** Users capture pulse or breathing rates without knowing what normal variation means, leading to false reassurance or unnecessary health anxiety.
2. **Medical Over-Claiming:** Generic AI tools often make unsupported diagnostic claims about stress, anxiety, or illness based on a single vital sign reading.
3. **The Privacy Dilemma:** Users must surrender intimate physiological data, facial video frames, and health observations to cloud providers with no verification of where their data goes.

### The Solution: Focus Telehealth AI
Focus Telehealth AI provides:
* **Contactless Camera Sensing:** Captures pulse rate, breathing rate, and HRV (RMSSD) using Android CameraX and the Presage SmartSpectra SDK. Raw video frames are processed in memory and never leave the device.
* **Firebase AI Logic Hybrid Inference:**
  * **`PREFER_ON_DEVICE`:** Evaluates supported single-turn explanations locally via Gemini Nano.
  * **`ONLY_ON_DEVICE`:** Activated via the **Strict Offline On-Device Lock**, guaranteeing zero cloud transmission.
  * **`ONLY_IN_CLOUD`:** Powers multi-day longitudinal synthesis (7-Day Wellness Summary) with explicit user consent.
* **Verified Runtime Transparency:** Discards guesses. The app queries `response.inferenceSource` directly from the Firebase SDK and updates UI badges and live audit counters in the Privacy Centre.
* **Language-Aware Routing:** Validates English on-device and routes multilingual requests (Yorùbá, Igbo, Hausa, Pidgin, French, Spanish, German) to cloud models, surfacing honest conflict alerts if the user locks cloud access.
* **Clinical Health Safety:** Non-diagnostic guardrails prevent claiming that HRV proves mental fatigue or illness; critical symptoms (chest pain, acute shortness of breath) immediately trigger emergency guidance.
* **Zero-Credential Demo Mode:** Features a prominent **Load Demo Vitals** mode loading clearly tagged synthetic readings (74 bpm, 70 ms HRV, 15 br/min, 98% SpO₂) for offline evaluation.

---

## What Runs On-Device vs. What Runs in the Cloud

| Capability / Task | Execution Location | Inference Mode | Rationale |
|---|---|---|---|
| Camera rPPG Video Processing | **On-Device Only** | *Native SDK (SmartSpectra)* | Raw video frames and facial imagery never leave the device. |
| Single-turn Vitals Explanation (English) | **On-Device** | `PREFER_ON_DEVICE` / `ONLY_ON_DEVICE` | Low-latency, zero server cost, absolute privacy via Gemini Nano. |
| Focus Sense Wellbeing Correlation (English) | **On-Device** | `PREFER_ON_DEVICE` | Evaluates focus ratings and vitals locally. |
| Multilingual Translations (Yorùbá, Igbo, Hausa, etc.) | **Cloud** | `ONLY_IN_CLOUD` | On-device AICore currently only validated for English & Korean. |
| 7-Day Wellness Summary Synthesis | **Cloud (Consent Required)** | `ONLY_IN_CLOUD` | Large multi-day context synthesis requires cloud Gemini capabilities. |
| Strict Offline On-Device Lock Active | **On-Device Only** | `ONLY_ON_DEVICE` | Prohibits cloud fallback. Unvalidated languages produce honest conflict warnings. |

---

## Technical Stack & Architecture
- **Language & Platform:** Kotlin 2.0, Native Android, MinSdk 28, TargetSdk 35
- **UI Framework:** Jetpack Compose, Material 3, Sky-Blue Calm Health-Tech Palette
- **AI Infrastructure:** Firebase AI Logic Hybrid Inference (`com.google.firebase:firebase-ai:17.10.1`, `firebase-ai-ondevice:16.0.0-beta01`)
- **Physiological Sensing:** Presage SmartSpectra SDK 3.4.0 (`com.presagetech:smartspectra`)
- **Camera Pipeline:** AndroidX CameraX (Core, Camera2, Lifecycle, View)
- **Local Persistence:** Room Database (2.6.1) with opt-in history controls
- **Cloud Backend:** Cloud Firestore & Firebase Authentication (daily non-diagnostic summaries only)
- **Security:** Firebase App Check with Debug provider (development) and Play Integrity (production)
- **Scheduling:** AndroidX WorkManager for 1:00 PM local daily wellbeing reminders

---

## Verification & Hackathon Submission Links
- **GitHub Repository:** [https://github.com/Tundeakinbami-dev/Focus-TeleHealthAI](https://github.com/Tundeakinbami-dev/Focus-TeleHealthAI)
- **License:** Apache License 2.0
- **Package Name:** `com.focustelehealth.app`
