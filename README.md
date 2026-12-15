# ExamPro (`EP`)

Minimalist black-and-white study hub and native Android wrapper built for **WB Clerkship** and **IT Pack** preparation, pairing a cached web hub (`https://exampromax.vercel.app/`) with a lightweight native Kotlin `WebView` client and automated APK releases via GitHub Actions.

---

## Features

* **Two-Tone Launch Sequence (`EXAMPRO -> EP`):** Monochrome splash transition dropping `X A M R O` while centering and highlighting `E` and `P` on a pure black background.
* **Cache-First WebView (`LOAD_CACHE_ELSE_NETWORK`):** Fast study navigation with progress tracking, resource loading overlays, and external link routing.
* **In-App PDF Viewer:** Intercepts `.pdf` links and opens them inside the app via Google's embedded viewer (`docs.google.com/gview`).
* **Consistent Top Navigation & `⚙` Settings Sheet:**
  * Sub-page bar (`42dp`) with `‹  Back` and `⚙`, plus a top-right `⚙` trigger on the home screen.
  * **Translate to Bengali:** Injects Google Translate (`en` -> `bn`) on HTML study pages and clears translation cookies when toggled off.
  * **Desktop Mode:** Switches `WebView` user-agent and viewport settings for wider table/page inspection.
  * **Keep Screen On:** Toggles `FLAG_KEEP_SCREEN_ON` during long study sessions.
  * **Text Size (`A-` / `A+`):** Adjusts `textZoom` between `80%` and `150%`.
  * **Find in Page:** Inline search bar (`▲`, `▼`, `✕`) for scanning notes and pages.
  * **Clear Cache & Sync:** Displays current cache size, clears cached web data, and reloads fresh content.
  * **Check for Updates:** Fetches `version.json` from `main`, compares `versionCode`, and prompts to download a newer release APK when available.

---

## Repository Structure

```text
ExamPro/
├── .github/workflows/
│   └── android-ci.yml          # Automated Gradle build & GitHub Release workflow
├── app/
│   ├── build.gradle.kts        # App ID (com.exampro.app), SDK & versionCode config
│   └── src/main/java/com/exampro/app/
│       └── MainActivity.kt     # Native WebView wrapper, UI & Settings sheet
├── version.json                # Remote version metadata for in-app update checks
├── .gitignore
└── README.md
