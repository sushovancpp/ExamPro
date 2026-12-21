# ExamPro (`EP`)

A minimalist black-and-white study hub for government and bank exam preparation, plus a lightweight native Android app that wraps it.

* **Web hub:** a single-page, installable site hosted on Vercel at <https://exampro.vercel.app/>.
* **Android app:** a Kotlin `WebView` client (`com.exampro.app`) with native navigation, a settings sheet, in-app PDF viewing, and in-app update checks.
* **Automated releases:** every push to `main` builds a signed APK with GitHub Actions, and every `v*` tag publishes it as a GitHub Release.

Current app version: **3.0.1** (`versionCode` 12)

---

## Table of Contents

1. [Features](#features)
2. [How it fits together](#how-it-fits-together)
3. [Repository structure](#repository-structure)
4. [The web hub](#the-web-hub)
5. [Adding or editing exams and resources](#adding-or-editing-exams-and-resources)
6. [Study pages and the black "To Test" theme](#study-pages-and-the-black-to-test-theme)
7. [Offline support (service worker)](#offline-support-service-worker)
8. [The Android app](#the-android-app)
9. [Building and running locally](#building-and-running-locally)
10. [Release process](#release-process)
11. [Deployment](#deployment)
12. [Conventions and gotchas](#conventions-and-gotchas)
13. [Troubleshooting](#troubleshooting)

---

## Features

### Web hub
* **Exam chooser:** pick one or more exams from a checklist. The choice is remembered on the device (`localStorage` key `exampro_selected_exams_v1`).
* **Swipeable workspace:** each selected exam is a full-screen page in a horizontal swipe pager with scroll-snap and fade/scale transitions.
* **To Read / To Test tabs:** every exam splits its resources into a pill-style tab bar. The tab bar is built from the data, so an exam can have two tabs, four tabs, or just one (a single tab hides the bar).
* **Resource cards:** numbered link cards with an arrow animation and a pointer-following glow. PDFs get a `PDF` tag and external links get an `EXT` tag.
* **Live clock** in every page header.
* **Optional routine view:** timetable slots, groups and breaks, with a live `NOW` badge on the current slot (refreshed every 30 seconds).
* **Installable and offline-capable:** web manifest plus a service worker that caches the hub and the HTML study pages.

### Study pages
* Notes, quizzes and mock tests are plain self-contained HTML files under `exams/`.
* All **To Test** pages share one black theme (`exams/test-theme.css`): pure black background, white text, grey borders, **green = correct**, **red = wrong**.

### Android app
* **Launch animation:** `EXAMPRO` collapses into `EP` on a pure black background.
* **Cache-first WebView** (`LOAD_CACHE_ELSE_NETWORK`) with progress tracking and external-link routing.
* **In-app PDF viewer:** `.pdf` links open through Google's embedded viewer (`docs.google.com/gview`).
* **Native top bar:** `‹ Back` and `⚙` on sub-pages, and a `⚙` button on the home screen.
* **Per-page settings sheet** (see [below](#per-page-settings)): Translate to Bengali, Desktop Mode, Keep Screen On, Text Size (80%–250%).
* **Find in Page**, **Clear Cache & Sync**, and **Check for Updates**.

---

## How it fits together

```text
                 push to main / tag v*
   GitHub repo ───────────────────────────► GitHub Actions ──► signed ExamPro.apk
       │                                                          (GitHub Release on tags)
       │ auto-deploy
       ▼
    Vercel  ──►  https://exampromax.vercel.app/   (index.html, exams.json, exams/*)
       ▲
       │ loads
   Android app (WebView)  ──►  checks raw.githubusercontent.com/.../version.json for updates
```

* The **web content** (hub, notes, quizzes, mocks) is deployed by Vercel on every push. Updating the content **does not require a new APK**.
* A new **APK** is only needed when the Kotlin code changes (`MainActivity.kt`, `build.gradle.kts`, and so on).

---

## Repository structure

```text
ExamPro/
├── .github/workflows/
│   └── android-ci.yml           # Build signed APK on push; publish a Release on v* tags
├── app/
│   ├── build.gradle.kts         # applicationId, SDK levels, versionCode/versionName, signing
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/exampro/app/
│       │   └── MainActivity.kt  # WebView wrapper, native UI, settings sheet, update checker
│       └── res/                 # icons, themes, file provider paths
├── exams/
│   ├── test-theme.css           # Shared black theme for every "To Test" page
│   ├── wb-clerkship/            # Notes, daily mocks, quizzes, subject tests
│   └── ibps-so-it/              # IT book, mocks, quizzes, essay PDFs
├── index.html                   # The whole hub: HTML + CSS + JS in one file
├── exams.json                   # Data that drives the hub (exams, tabs, resources)
├── sw.js                        # Service worker (offline cache)
├── manifest.json                # Web app manifest
├── version.json                 # Remote version info used by the in-app update check
├── build.gradle.kts, settings.gradle.kts, gradle.properties, gradlew, gradlew.bat
├── .gitignore
└── README.md
```

---

## The web hub

`index.html` is a single file with inline CSS and JavaScript. On load it:

1. Fetches `exams.json`.
2. Shows the exam chooser (or restores the saved selection).
3. Builds one page per selected exam, with a tab bar generated from that exam's `sections`.

The hub does not need a build step or any dependencies. Open it through any static server (for example `python -m http.server`), because `exams.json` is loaded with `fetch` and will not load from `file://`.

---

## Adding or editing exams and resources

Everything shown in the hub comes from **`exams.json`**.

### Schema

```jsonc
{
  "exams": [
    {
      "id": "wb-clerkship",              // unique, used in the DOM and URLs
      "title": "WB Clerkship",           // big heading
      "subtitle": "Study Hub & Resources",
      "sections": [                      // each section becomes one tab
        {
          "key": "read",                 // internal name
          "label": "To Read",            // tab text
          "resources": [
            { "title": "Current Affairs", "url": "exams/wb-clerkship/Current%20Affairs.html", "type": "html" }
          ]
        },
        {
          "key": "test",
          "label": "To Test",
          "resources": [
            { "title": "Quiz", "url": "exams/wb-clerkship/Quiz.html", "type": "html" }
          ]
        }
      ]
    }
  ]
}
```

### Resource types

| `type`     | Behaviour                                                              |
|------------|------------------------------------------------------------------------|
| `html`     | Opens in the same view. Cached for offline use by the service worker.  |
| `pdf`      | Shows a `PDF` tag. In the Android app it opens in Google's PDF viewer. PDFs are not cached by the service worker. |
| `external` | Shows an `EXT` tag and opens in a new tab or the external browser.     |

### Which tab does a resource belong in?

* **To Read:** notes, books, revision material, essays, and anything that is for studying.
* **To Test:** mocks, quizzes, daily mocks, and subject-wise tests.

### Optional: a routine tab

A section can hold a timetable instead of resources. Add a section with a `routine` array:

```jsonc
{
  "key": "routine",
  "label": "Routine",
  "routine": [
    { "group": "Morning", "color": "#2997ff", "slots": [
        { "start": "06:00", "end": "07:30", "label": "6:00–7:30", "title": "GK / GS", "badge": "Book" }
    ]},
    { "start": "13:00", "end": "14:00", "label": "1:00–2:00", "title": "Lunch", "isBreak": true }
  ]
}
```

Times use 24-hour `HH:MM`. The slot that matches the current time gets a live `NOW` badge.

### Backwards compatibility

The older format (a flat `resources` array and an optional `routine` array directly on the exam) still works. If an exam has no `sections`, the hub builds a "Routine" tab (if there is routine data) and a "Resources" tab from the old fields.

### Checklist for a new resource

1. Put the HTML file under `exams/<exam-id>/`.
2. Add an entry to the right section in `exams.json`. URL-encode spaces and special characters (`GK%20%26%20GS.html`).
3. If it is a **To Test** page, add `<link rel="stylesheet" href="../test-theme.css">` before `</head>` so it matches the black theme.
4. Commit and push. Vercel redeploys. Increase `CACHE_VERSION` in `sw.js` so existing devices re-download pages (see below).

---

## Study pages and the black "To Test" theme

All To Test pages use `exams/test-theme.css`:

* Defines the shared palette as CSS variables (`--bg`, `--card`, `--text`, `--line`, `--green`, `--red`, and so on) so pages that already use those names turn black automatically.
* Contains generated overrides for the older light "paper" pages (`CLERKSHIP_*`) so they read as black without editing every rule inside each file.
* Switches back to white for printing (the overrides are wrapped in `@media screen`).

To change the look of every test page at once, edit the variables at the top of `test-theme.css` and increase `CACHE_VERSION` in `sw.js`.

Notes:

* **Daily Mock** (`dmock.html`) and **Subject Wise Test** (`SubjectWiseTest.html`) are menu pages. The real tests are the `CLERKSHIP_*` files and `block_1` to `block_6`, which they link to.
* To Read pages keep their own styling.

---

## Offline support (service worker)

`sw.js` makes the study material available without internet and without buffering.

**On install** (first visit, online) it downloads:

* the hub (`index.html`, `exams.json`, `manifest.json`) and `exams/test-theme.css`;
* every `html` resource listed in `exams.json`;
* the pages those menus link to one level deep (the daily mocks and block tests);
* the Tailwind script that two menu pages load from a CDN.

**At runtime** it uses *stale-while-revalidate*: the cached copy is shown instantly and refreshed in the background, so new content appears on the next open. Google Fonts are cached after a page is first opened online.

**Not cached:** PDFs, external links, and any page that was never opened or listed.

**Force a full refresh:** change the version at the top of `sw.js`:

```js
const CACHE_VERSION = 'v2';   // bump to 'v3', 'v4', ... after renaming or removing files
```

Offline use needs one online visit first. The Android app uses its own WebView cache as well.

---

## The Android app

* **Package:** `com.exampro.app`
* **Language / UI:** Kotlin, UI built in code (no XML layouts for the main screen)
* **SDK:** `minSdk 26`, `targetSdk 36`, `compileSdk 37`
* **Home URL:** `https://exampromax.vercel.app/`
* **Main file:** `app/src/main/java/com/exampro/app/MainActivity.kt`

### Per-page settings

Display settings apply to the **page you set them on**, not to the whole app. Each page remembers its own values, and they are applied again whenever you open that page.

| Setting               | Effect                                                         |
|-----------------------|----------------------------------------------------------------|
| Text Size (`A-`/`A+`) | Changes `textZoom` from 80% to 250% in steps of 10%.           |
| Desktop Mode          | Switches to a desktop user agent and viewport, then reloads.   |
| Translate to Bengali  | Injects Google Translate (`en` to `bn`) on that page.          |
| Keep Screen On        | Keeps the display awake while that page is open.               |

* A page is identified by its address without the query string or `#fragment`. Each PDF counts as its own page.
* Values are saved in a separate preferences file (`exampro_page_prefs`).
* The settings sheet says "Display settings apply to this page only".
* When you move between a desktop-mode page and a normal page, the app sets the right mode before the page loads (including with Back).
* To save settings per folder instead of per page, change `pageKeyOf()` in `MainActivity.kt`.

### Other settings-sheet actions

* **Find in Page:** inline search bar with previous, next and close.
* **Clear Cache & Sync:** shows the cache size, clears web data, and reloads.
* **Check for Updates:** see below.

### Time-pill cleanup

After each page loads, the app removes the background from any element whose text is only a time (such as `10:04 PM`). This is why the clock looks plain in the app.

### In-app updates

1. The app fetches `version.json` from the `main` branch on GitHub.
2. It compares the remote `versionCode` with the installed one.
3. If the remote number is higher, it offers to download `apkUrl` (the latest GitHub Release).

`version.json`:

```json
{
  "versionCode": 12,
  "versionName": "3.0.1",
  "apkUrl": "https://github.com/sushovancpp/ExamPro/releases/latest/download/ExamPro.apk",
  "changelog": "v3.0.1: Display settings apply per page, text size up to 250%."
}
```

---

## Building and running locally

**Requirements:** JDK 17 and Android Studio (or the Android SDK command-line tools).

```bash
# Debug build (unsigned release configuration is skipped without a keystore)
./gradlew assembleDebug

# Signed release build (needs the keystore environment variables below)
export KEYSTORE_FILE=/path/to/exampro-release.jks
export KEYSTORE_PASSWORD=...
export KEY_ALIAS=...
export KEY_PASSWORD=...
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/`. On Windows use `gradlew.bat`.

To preview the web hub locally:

```bash
python -m http.server 8000
# open http://localhost:8000/
```

---

## Release process

### Repository secrets (GitHub → Settings → Secrets and variables → Actions)

| Secret              | Content                                   |
|---------------------|-------------------------------------------|
| `KEYSTORE_BASE64`   | The release keystore (`.jks`), base64-encoded |
| `KEYSTORE_PASSWORD` | Keystore password                         |
| `KEY_ALIAS`         | Key alias                                 |
| `KEY_PASSWORD`      | Key password                              |

### What triggers what

| Action                        | Result                                                             |
|-------------------------------|--------------------------------------------------------------------|
| Push to `main`                | Builds a signed APK and uploads it as a workflow artifact (`ExamPro-apk`). **No release.** |
| Push a tag starting with `v`  | Builds the APK and creates (or updates) a GitHub Release with `ExamPro.apk`. |
| Manual run (`workflow_dispatch`) | Builds the APK artifact.                                       |

### Releasing a new app version

1. In `app/build.gradle.kts`, raise `versionCode` by **at least 1** and set `versionName`.
2. In `version.json`, set the **same** `versionCode` and `versionName`, and write a changelog line.
3. Commit only the files you changed, then tag and push:

```bash
git add app/src/main/java/com/exampro/app/MainActivity.kt app/build.gradle.kts version.json
git commit -m "Release v3.0.1"
git pull --rebase origin main
git tag v3.0.1
git push
git push origin v3.0.1
```

> Do not force-push. If `git push` is rejected, run `git pull --rebase origin main` and push again.

You do **not** need a release for changes that only touch the web content (`index.html`, `exams.json`, `exams/`, `sw.js`). A normal push is enough, because the app loads the live site.

---

## Deployment

The web hub is a static site on **Vercel**, connected to this repository. Each push to `main` redeploys it. The site is plain static files, so it needs no build step (there is no `vercel.json`, so the repository root is served as is).

After a deployment that changes study pages, raise `CACHE_VERSION` in `sw.js` so installed copies refresh.

---

## Conventions and gotchas

* **File names are case-sensitive on Vercel.** Many exam files use an uppercase `.HTML` extension (for example `CLERKSHIP_20_DEC.HTML`, `IBPS_SO_IT.HTML`). The URL in `exams.json` and in menu links must match the real file name exactly.
* **Spaces and symbols** in file names must be URL-encoded in `exams.json` (`%20`, `%26`).
* **`versionCode` must always increase.** The update check only compares `versionCode`, and an equal number is treated as up to date.
* **Keep `version.json` and `build.gradle.kts` in sync.**
* **Keep files out of Git** that should not be committed: `local.properties`, `.gradle/`, `.idea/`, build outputs, and keystores. Consider adding `ExamPro.apk` to `.gitignore` too, since releases are published on GitHub.
* **The Android app only stays inside the app for** `exampromax.vercel.app`, Google's PDF viewer, and Google Translate. Other domains open in the external browser.
* Pages not listed in `exams.json` (for example `ROUTINE1.html`, `IBPS_SO_IT_old.html`) are not cached ahead of time. They are cached after the first online visit.

---

## Troubleshooting

| Problem | Likely cause and fix |
|---------|----------------------|
| The hub is blank | `exams.json` failed to load. Serve the site over HTTP (not `file://`) and check the JSON for syntax errors. |
| A page or PDF link returns 404 | The URL does not match the file name exactly, including upper or lower case. |
| Old content keeps showing | Raise `CACHE_VERSION` in `sw.js`. In the app, use **Clear Cache & Sync**. |
| Offline pages do not open | Open them once while online first. Check DevTools → Application → Service Workers that `sw.js` is active. |
| Update prompt never appears | Remote `versionCode` is not higher than the installed one, or `version.json` is not pushed to `main`. |
| The CI build fails on the keystore step | One of the four signing secrets is missing or wrong. |
| `git push` is rejected | Run `git pull --rebase origin main`, then push again. Commit or stash local changes first. |
| A test page is not black | It is missing `<link rel="stylesheet" href="../test-theme.css">`, or the file is cached. Bump `CACHE_VERSION`. |
