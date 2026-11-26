# Focus Telehealth AI
> **#BuildHybridAI Hackathon Submission**  
> *Privacy-First Wellbeing Intelligence & Contactless Physiological Measurement Interpretation*

[![Platform](https://img.shields.io/badge/Platform-Native%20Android-green.svg)](https://developer.android.com)
[![Language](https://img.shields.io/badge/Language-Kotlin%202.0-purple.svg)](https://kotlinlang.org)
[![UI Framework](https://img.shields.io/badge/UI-Jetpack%20Compose%20%7C%20Material%203-blue.svg)](https://developer.android.com/jetpack/compose)
[![AI Engine](https://img.shields.io/badge/AI-Firebase%20AI%20Logic%20Hybrid%20Inference-orange.svg)](https://firebase.google.com/docs/ai)
[![Physiological Sensing](https://img.shields.io/badge/Sensing-Presage%20SmartSpectra%20SDK%203.4.0-red.svg)](https://physiology.presagetech.com)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

---

## 1. Project Overview & Problem Statement

Modern individuals frequently track physiological metrics (pulse rate, heart rate variability, and respiration cadence) using cameras or wearables. However, users face two compounding challenges:
1. **Interpretation Anxiety & Medical Over-Claiming:** Raw physiological numbers lack actionable meaning. Mainstream apps often either provide cold, contextless figures or make unsupported diagnostic claims that induce unnecessary panic.
2. **Severe Privacy Exposure:** Most generative AI assistants transmit private physiological readings, facial telemetry, and video frames directly to remote cloud servers without user control or transparency.

**Focus Telehealth AI** solves both challenges by combining **contactless camera-based rPPG physiological sensing (Presage SmartSpectra)** with **Firebase AI Logic Hybrid Inference**. It delivers intelligent, multilingual explanations of personal wellbeing observations—processing supported queries locally on-device via Gemini Nano for zero-server-cost privacy, and seamlessly falling back to cloud-hosted Gemini models when linguistic synthesis or deep historical analysis requires it.

### Product Proposition
> *Understand your wellbeing. Make sense of your body's signals. Keep control of where your information goes.*

---

## 2. Core Architecture & Data Flow

```mermaid
flowchart TD
    subgraph Sensing_Layer["1. Physiological Sensing & Intake"]
        CAM["CameraX Preview"] --> PSS["Presage SmartSpectra SDK 3.4.0\n(breathingMetrics + cardioMetrics)"]
        DEMO["Demo Vitals Provider\n(74 bpm, 70 ms, 15 br/min)"]
        
        PSS --> VSM["VitalsSensorManager\n(Encapsulated StateFlow)"]
        DEMO --> VSM
    end

    subgraph Privacy_Boundary["2. Context & Privacy Boundary (Local Device)"]
        VSM --> LMC["Local Measurement Context\n(Pulse, HRV, Breathing)"]
        LMC --> VPB["VitalsPromptBuilder\n(Non-Diagnostic Guardrails)"]
        VPB --> LRP["LanguageRoutingPolicy\n& Strict Lock Evaluator"]
    end

    subgraph Firebase_Hybrid["3. Firebase AI Logic Hybrid Routing"]
        LRP -->|English & Hardware OK| ON_DEVICE["On-Device Model\n(Gemini Nano via AICore)"]
        LRP -->|Multilingual / Cloud Allowed| IN_CLOUD["Cloud Model\n(gemini-2.5-flash)"]
        LRP -->|Strict Lock Conflict| BLOCKED["Explicit Conflict Warning\n(No Silent Fallback)"]
    end

    subgraph Interpretation_Layer["4. Response Processing & Verification"]
        ON_DEVICE --> WRP["WellnessResponseParser\n(Validates JSON Schema)"]
        IN_CLOUD --> WRP
        WRP --> ISB["Verified InferenceSource Mapping\n(ON_DEVICE vs IN_CLOUD)"]
        ISB --> FAR["InferenceAuditRepository\n(Live Counter & Audit Log)"]
    end

    subgraph UI_Layer["5. Jetpack Compose UI (Material 3)"]
        WRP --> EAB["Explain & Act Modal Sheet"]
        FAR --> PC["Privacy Centre & Dashboard Badges"]
        LMC --> DASH["Overview, Focus Sense, Sentinel Safety"]
    end

    classDef privacy fill:#E0F2FE,stroke:#0284C7,stroke-width:2px;
    classDef cloud fill:#FFF7ED,stroke:#EA580C,stroke-width:2px;
    classDef safe fill:#DCFCE7,stroke:#166534,stroke-width:2px;
    class Privacy_Boundary,FAR,ISB safe;
    class IN_CLOUD cloud;
    class ON_DEVICE,EAB,DASH privacy;
```

> **Privacy Guarantee:** Raw camera frames, facial images, and video feeds are processed in volatile memory by the SmartSpectra SDK and are **never** uploaded or passed to Firebase AI Logic. Only minimal numerical metrics are passed to the inference pipeline.

---

## 3. Product Features & Navigation Destinations

The application features five primary navigation destinations built with Material 3:

### 3.1 Overview
* **Wellbeing Dashboard:** Real-time pulse, HRV RMSSD, and breathing rate cards with freshness timestamps.
* **7-Day Longitudinal Trends:** Graphical representation of opt-in historical readings. Never displays fabricated readings.
* **Generate 7-Day Wellness Summary:** Powered by `InferenceMode.ONLY_IN_CLOUD`. Requires explicit user consent before transmitting minimal summary data to the cloud.

### 3.2 Focus Sense
* **Daily Focus Check-In:** Focus score (1-10), sleep quality, energy level, perceived stress/tension, and optional free-text notes.
* **Contextual Focus-Reset Routines:** Evidence-based, safe recommendations (20-20-20 visual rest, relaxed paced breathing, hydration and posture reset).
* **AI Correlation Explanation:** Uses `InferenceMode.PREFER_ON_DEVICE` to explain relationships between self-reported state and vitals.
* *Constraint:* Never claims HRV or respiration independently proves cognitive load, depression, anxiety, or burnout.

### 3.3 Sentinel Safety
* **Informational Thresholds:** Configurable visual indicators for pulse (50-100 bpm) and breathing rate (10-24 br/min).
* **Voluntary Symptom Check-In:** User-initiated assessment for acute symptoms (chest pain, severe shortness of breath, dizziness, sudden weakness).
* **Immediate Emergency Guidance:** Critical red-flag symptoms immediately recommend contacting local emergency medical services without waiting for AI inference.
* *Constraint:* Not a diagnostic medical device; threshold boundaries are informational reference points, not diagnostic thresholds.

### 3.4 Signal Monitor
* **Live Camera Preview:** Real-time CameraX preview with Presage SmartSpectra contactless rPPG sensing.
* **Continuous Metrics:** Live pulse rate, HRV RMSSD, breathing rate, and confidence percentage.
* **Demo Mode:** "Load Demo Vitals" button loads synthetic vitals (74 bpm, 70 ms, 15 br/min) with a prominent, unmissable `DEMO DATA` badge. Works completely offline without camera permissions or API keys.
* **Explain & Act Action:** Every metric card includes an Explain & Act trigger opening a detailed bottom sheet with actionable lifestyle steps, clinical limitations, red-flag symptoms, and an interactive follow-up question input.

### 3.5 Privacy Centre
* **Strict Offline On-Device Lock:** Hardware-enforced switch setting `InferenceMode.ONLY_ON_DEVICE`. Never falls back to cloud; displays clear local error if the device lacks Gemini Nano.
* **AI Runtime Transparency:** Live counters showing exact on-device vs cloud executions returned by the Firebase SDK.
* **Recent Inference Audit Log:** Timestamped log of every AI request, topic, language, duration, and verified source.
* **Data Ownership Controls:** Opt-in toggle for local Room database history, one-tap history deletion, opt-in toggle for daily summary Firestore synchronization, and complete remote data deletion.

---

## 4. Multilingual Experience & Language-Aware Policy

Focus Telehealth AI supports 8 languages selectable from the top application bar:
1. **English (en)** – On-Device Validated via Firebase AI Logic
2. **Yorùbá (yo)** – Cloud-routed Gemini model
3. **Igbo (ig)** – Cloud-routed Gemini model
4. **Hausa (ha)** – Cloud-routed Gemini model
5. **Nigerian Pidgin (pcm)** – Cloud-routed Gemini model
6. **French (fr)** – Cloud-routed Gemini model
7. **Spanish (es)** – Cloud-routed Gemini model
8. **German (de)** – Cloud-routed Gemini model

### Language-Routing Decision Matrix
Current Firebase Android hybrid-inference documentation validates English (and Korean) for local on-device inference via Google AICore. Focus Telehealth AI enforces an honest routing policy implemented in `LanguageRoutingPolicy.kt`:
* **English:** Eligible for on-device inference when device hardware and Gemini Nano weights are present.
* **Non-English:** Routed to the cloud Gemini model for high-fidelity translation and cultural linguistic accuracy.
* **Strict Lock Conflict:** When the user enables the **Strict Offline On-Device Lock** and selects a non-English language, the application presents a clear conflict notification explaining that on-device models do not yet support that language. **It does not silently switch languages or secretly route requests to the cloud.**

---

## 5. Firebase AI Logic Hybrid Inference

Focus Telehealth AI implements genuine hybrid inference using official Firebase dependencies:
- Core Library: `com.google.firebase:firebase-ai:17.10.1`
- On-Device Extension: `com.google.firebase:firebase-ai-ondevice:16.0.0-beta01`

### Implementation Blueprint
```kotlin
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeBackend
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InferenceMode
import com.google.firebase.ai.type.OnDeviceConfig
import com.google.firebase.ai.type.PublicPreviewAPI

@OptIn(PublicPreviewAPI::class)
val generativeModel = Firebase.ai(backend = GenerativeBackend.googleAI())
    .generativeModel(
        modelName = "gemini-2.5-flash",
        onDeviceConfig = OnDeviceConfig(
            mode = when {
                strictLockActive -> InferenceMode.ONLY_ON_DEVICE
                requiresCloud -> InferenceMode.ONLY_IN_CLOUD
                else -> InferenceMode.PREFER_ON_DEVICE
            }
        )
    )

val response = generativeModel.generateContent(prompt)

// Inspect verified runtime execution source
val verifiedSource = when (response.inferenceSource?.toString()) {
    "ON_DEVICE" -> InferenceSourceType.ON_DEVICE
    "IN_CLOUD" -> InferenceSourceType.IN_CLOUD
    else -> InferenceSourceType.UNKNOWN
}
```

### Verified Runtime Source Tracking
Inference badges and privacy counters are driven exclusively by `response.inferenceSource`. The app never guesses or fakes inference origins. Failed requests are tracked separately and never increment successful inference counters.

---

## 6. Presage SmartSpectra Physiological Sensing

The physiological sensing layer (`VitalsSensorManager.kt`) communicates with the official Presage SmartSpectra SDK (`com.presagetech:smartspectra:3.4.0`):

```kotlin
val sdk = SmartSpectraSdk.shared
sdk.config.apiKey = BuildConfig.PRESAGE_API_KEY
sdk.config.requestedMetrics = SmartSpectraConfig.breathingMetrics + SmartSpectraConfig.cardioMetrics

// Observe cardio and breathing streams
val pulseRate = metrics.cardio?.pulseRateList?.lastOrNull()
val hrvRmssd = metrics.cardio?.hrvList?.lastOrNull()
val breathingRate = metrics.breathing?.rateList?.lastOrNull()
```

### Sensing Scope Note
Focus Telehealth AI only captures physiological metrics supported by Presage SmartSpectra SDK 3.4.0 (pulse rate, HRV RMSSD, and breathing rate). Blood oxygen saturation (SpO₂) is not supported via smartphone camera rPPG and requires separate compatible medical equipment (such as a certified fingertip pulse oximeter).

### API Key Security Note
`PRESAGE_API_KEY` is injected via `local.properties` into `BuildConfig` for local evaluation. In client-side Android applications, client-embedded API keys can be extracted. In production environments, client authentication should be mediated via secure OAuth or a trusted backend proxy.

---

## 7. Setup & Installation Instructions

### Prerequisites
- Android Studio Ladybug (2024.2.1+) or newer
- JDK 17
- Android SDK Platform 35
- Physical device running Android 9+ (API 28+) with `arm64-v8a` for camera sensing and AICore for on-device AI.

### Configuration Steps
1. **Clone the repository:**
   ```bash
   git clone https://github.com/Tundeakinbami-dev/Focus-TeleHealthAI.git
   cd Focus-TeleHealthAI
   ```

2. **Configure Presage & AI Credentials:**
   Copy `local.properties.example` to `local.properties` and add your Presage key (and for debug evaluation, optionally a Gemini API key from [Google AI Studio](https://aistudio.google.com/apikey)):
   ```properties
   PRESAGE_API_KEY=your_actual_presage_api_key_here
   GEMINI_API_KEY=your_actual_gemini_api_key_here
   # Recommended for release APKs — keeps GEMINI_API_KEY off the device:
   # AI_PROXY_URL=https://your-deployed-proxy.a.run.app/analyze
   ```
   *(Note: `release` builds automatically strip `GEMINI_API_KEY` and enforce HTTPS + R8 obfuscation. See [`backend/README.md`](backend/README.md) to deploy the included proxy server).*

3. **Configure Firebase & App Check (for full Hybrid AI + Play Integrity + Firestore sync):**
   - Create a project in the [Firebase Console](https://console.firebase.google.com).
   - Register Android app with package name `com.focustelehealth.app`.
   - Download `google-services.json` and place it in the `/app` directory (see `app/google-services.example.json` for template).
   - Enable the **Google AI / Gemini Developer API** in Firebase Extensions.
   - Configure **Firebase App Check** with the Debug provider for development or Play Integrity for release.

4. **Build Signed Release APK (for distribution):**
   Copy `keystore.properties.example` to `keystore.properties` pointing to your `.jks` release keystore (never committed to Git), then run:
   ```bash
   ./gradlew assembleRelease
   ```
   *(For local debug testing: `./gradlew assembleDebug`)*

5. **Run Unit Tests:**
   ```bash
   ./gradlew test
   ```

---

## 8. Demonstration & Evaluation Guide

### Testing Demo Vitals (No Credentials Required)
1. Launch the application on any device or emulator.
2. Navigate to **Signal Monitor** (heart icon in bottom bar).
3. Tap **Load Demo Vitals**.
4. Observe the synthetic readings:
   - Pulse: `74 bpm`
   - HRV (RMSSD): `70 ms`
   - Breathing Rate: `15 br/min`
   - Prominent `DEMO DATA` badge displayed.
5. Tap **Explain & Act** on any card to test structured AI response parsing, safety disclaimers, and interactive questions.

### Testing Strict Offline On-Device Lock
1. Navigate to **Privacy Centre** (lock icon).
2. Toggle on **Strict Offline On-Device Lock**.
3. Attempt an explanation in English on a Gemini Nano-compatible device (e.g., Pixel 8/9). The response reflects `On-Device (Gemini Nano)`.
4. Switch language to **Yorùbá** or **French** in the top bar.
5. Notice that the application immediately displays an explicit privacy conflict warning, refusing to transmit data to the cloud while honoring your strict lock.

---

## 9. 3-Minute Video Demonstration Script

| Timestamp | Scene & Action | Narration & Focus Point |
|---|---|---|
| **0:00 - 0:30** | App opens to **Overview**; highlights clean sky-blue UI and top bar. | "Welcome to Focus Telehealth AI, built for the #BuildHybridAI hackathon. Understand your wellbeing, make sense of physiological signals, and keep control of where your data goes." |
| **0:30 - 1:10** | Opens **Signal Monitor**, activates **Load Demo Vitals**. Taps **Explain & Act**. | "In Signal Monitor, contactless rPPG captures pulse, HRV, and breathing. Loading Demo Vitals shows our 74 bpm baseline with clear DEMO DATA tagging. Tapping 'Explain & Act' generates a structured, non-diagnostic wellbeing explanation with lifestyle actions and red-flag symptoms." |
| **1:10 - 1:45** | Highlights **Inference Source Badge**; opens **Privacy Centre**. | "Notice the verified inference source badge: the Firebase AI Logic SDK reports whether execution happened locally or via cloud. In the Privacy Centre, live audit counters verify every single request." |
| **1:45 - 2:20** | Enables **Strict Offline On-Device Lock**. Switches language to Yorùbá. | "Enabling Strict Offline Lock forces `ONLY_ON_DEVICE`. When we select Yorùbá—which is not yet validated for local AICore inference—the app refuses to silently leak data to the cloud, presenting an honest privacy conflict message." |
| **2:20 - 3:00** | Walks through **Focus Sense**, **Sentinel Safety**, and data deletion controls. | "With emergency symptom guardrails, contextual focus-reset routines, and one-tap local & cloud data deletion, Focus Telehealth AI demonstrates true privacy-first hybrid intelligence." |

---

## 10. License

Focus Telehealth AI is distributed under the terms of the **Apache License, Version 2.0**. See [LICENSE](LICENSE) for the full license text.
