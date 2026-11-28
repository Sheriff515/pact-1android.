# PACT — Keep me true to my word.

## What's new in 1.1.0 (this upgrade)

* **Adult sites: no way out.** The block screen for adult sites has no request form, no reason form, no timer and no override. The old "Report a mistake" form for adult sites was **removed**. It cannot be overridden even from the Emergency Override screen (there is a button that proves it: it answers DENIED).
* **Back-out, not just cover.** When an adult page is detected PACT covers the screen first (opaque), presses Back to leave the page, then Home to leave the browser. Repeated attempts close the browser completely if Shizuku is connected.
* **Brave is a first-class browser.** All Brave versions are detected automatically (stable / beta / nightly), Brave is kept usable during focus schedules (Settings -> "Always allow Brave"), and adult sites are blocked inside Brave exactly as in Chrome. **Strict "approved websites only" mode is now optional and OFF by default**, so ordinary browsing works. (It was ON by default in 1.0.0; if you liked that, turn it on in Web shield.)
* **Much stricter, precision-first explicit-video detection** for X, TikTok, Instagram and everything else: two separate AI models must agree (image classifier + an exposed-genitalia detector) and keep agreeing over several samples. Swimwear, gym, dance, fashion, kissing, ordinary skin and nudity on its own never trigger it. Details in section 6b.
* **Feed-app profile.** X, TikTok and Instagram are checked every second (other apps every 2 s) and are handled with Back -> Home -> close escalation instead of kicking you out on the first hit.
* **Optional Shizuku integration** (section 6c). PACT works fully without it.
* Live **detection diagnostics** card in Settings so false positives can be understood; a **test button** for the cover screen.
* 20 JUnit tests now ship with the project (`docs/TESTING.md`), including checks against the real blocklist.

Docs: `docs/TESTING.md` (test plan, automated + manual), `docs/SHIZUKU.md` (the investigation).

Android app (Kotlin + Jetpack Compose) that blocks adult websites permanently, blocks distracting apps on a
schedule, and makes it deliberately hard to talk yourself out of your own rules.

* Package: `com.pact.app` · Min Android 8.0 · Built for Redmi Note 13 / HyperOS 2
* The icon is your original interwoven-knot logo (navy / silver / electric-blue treatment).

> **Please read "What is and is not verified" (near the bottom) before you rely on this.**
> I could not run Gradle or an Android device in my environment, so the first cloud build is the real test.
> If anything goes red, copy the error text to me and I will fix it.

---

## 1. Build the APK in the cloud (no Android Studio, no USB debugging)

You need a free GitHub account. You never install anything on your laptop.

1. Go to **github.com → New repository**. Name it `pact`. Choose **Private**. Create it.
2. Unzip `PACT-Android-Project.zip` on your laptop. You will see a folder with `app`, `gradle`, `.github`, `README.md` …
3. Upload the **contents** of that folder to the repository:
   * Easiest: install **GitHub Desktop**, choose *Add local repository* → pick the folder → *Publish repository*.
   * Or in the browser: repository page → **Add file → Upload files**, then drag in everything from inside the folder
     (including the `.github` folder — it is hidden on some systems; on Windows turn on *View → Hidden items*).
     If GitHub complains about too many files, upload in two batches. Press **Commit changes**.
4. Open the repository's **Actions** tab. A run called **Build PACT Android APK** starts by itself
   (or press **Run workflow**). It takes about 8–15 minutes the first time.
5. When it shows a green ✓, open the run and scroll to **Artifacts** → download **pact-debug-apk**.
   Unzip it: inside is **`app-debug.apk`**.

**If the run is red ✗:** open it, click the failed step, copy the red error lines and send them to me.

Every build is signed with the same key (included in the project), so a newer APK installs **over** the old one and keeps your data.

## 2. Install on your Redmi Note 13

1. Copy `app-debug.apk` to the phone (USB cable, Google Drive, Telegram "Saved messages", etc.).
2. Open it from the Files app. When asked, allow **Install unknown apps** for that app (Files / Chrome).
3. If **Play Protect** says "blocked / unsafe app": tap **More details → Install anyway**. (It is a private app that isn't from the Play Store.)
4. Open **PACT**.

> **Updating PACT later:** the settings guard covers Android's installer screen too. Start an
> *Emergency override* first (Home → Emergency), wait for it, activate it, then install the new APK.

## 3. First-run setup (about 5 minutes)

PACT walks you through a checklist. Each step turns green when done. Use the same checklist later from
**Settings → Setup checklist**.

1. **Website protection** → *Turn on* → **OK** on Android's "Connection request" (VPN) prompt.
   This is a *local* VPN: nothing is sent to PACT or any server; it only checks website **names** on your phone.
   Also open **VPN settings → PACT ⚙ → Always-on VPN** so Android restarts it for you.
2. **Accessibility service** (app blocking, browser rules, explicit-image detection).
   On Android 13+ a sideloaded app shows a greyed-out switch: *Restricted setting*. Fix:
   **Open PACT app info → ⋮ (top right) → Allow restricted settings** → then Settings → Accessibility → Installed apps → **PACT** → On.
3. **Notifications** → Allow (this is how PACT warns you instantly if protection stops).
4. **HyperOS battery:** Settings → Apps → Manage apps → PACT → *Battery saver* → **No restrictions**, turn on **Autostart**,
   and in Recent apps long-press PACT → tap the **lock** icon. Without this, Xiaomi may stop PACT in the background.
5. If **Private DNS** (Settings → Connection & sharing) is set to a custom provider, change it to **Off** or **Automatic**.

You can **Continue without an account** — nothing in protection needs one.

## 4. How the permanent adult-site protection works

* A DNS-only VPN: the phone sends every *DNS lookup* ("what is the address of example.com?") to PACT first.
  If the name is on the adult blocklist, on your custom list, or looks adult, the answer is "no such site".
  Everything else is passed on and **normal traffic does not go through the VPN** (so no slowdown, no data use to speak of).
* Covers Chrome and **every other browser and app**, on **Wi-Fi and mobile data**, **offline** (the list is stored on the phone).
* The list ships inside the app (≈76,800 domains) and refreshes automatically about every 12 hours when you're online
  (sources: StevenBlack/hosts and Sinfonietta/hostfiles, both public). The cached copy is used offline. A bad/truncated download is rejected.
* **SafeSearch** is forced for Google, Bing, YouTube (strict) and DuckDuckGo by answering with their own "safe" servers.
* **No off switch exists** for any of this: not in settings, not in a schedule, not in the emergency override, not signed out.
* **If the VPN stops** (Android kills it, another VPN replaces it, permission removed): PACT posts a loud alert
  immediately, shows a warning, and **locks all browsers** until you restore it. A 15-minute background check backs this up.
* **Unapproved sites:** in the optional *Strict: approved websites only* mode (OFF by default) browsers only open educational/approved sites
  (search engines, Wikipedia, Khan Academy, Coursera, edX, W3Schools, Stack Overflow, GitHub, and any `.edu`, `.gov`,
  `.ac.xx`, `.go.ke`, `.sc.ke` site, plus sites you approve). Anything else is blocked; you can request 15 minutes of access
  by writing a justification and waiting a cooling-off period.

## 5. Optional: cloud accounts and backup (Google sign-in, password-reset email)

Skipped by default. Without it, "Create account" makes an **offline account on the phone only**, there is no
password-reset email, and cloud backup is hidden. Protection is identical either way.

To enable it (about 15 minutes, free tier):

1. console.firebase.google.com → **Add project**.
2. **Build → Authentication → Get started** → enable **Email/Password** and **Google**.
3. **Build → Firestore Database → Create database** (production mode). In **Rules** paste, then Publish:
   ```
   rules_version = '2';
   service cloud.firestore {
     match /databases/{db}/documents {
       match /pactBackups/{uid} {
         allow read, write: if request.auth != null && request.auth.uid == uid;
       }
     }
   }
   ```
4. **Project settings → General**: copy **Project ID** and **Web API Key**.
5. **Project settings → Your apps → Add app → Android**: package name `com.pact.app`, SHA-1 =
   `25:10:54:D3:6A:61:71:78:ED:75:CA:C0:6C:86:57:E5:C8:C2:74:D3` (the key included in this project).
6. **Authentication → Sign-in method → Google** → open it and copy the **Web client ID** (ends in `.apps.googleusercontent.com`).
7. In GitHub: repository **Settings → Secrets and variables → Actions → New repository secret**. Create three secrets:
   `FIREBASE_API_KEY`, `FIREBASE_PROJECT_ID`, `GOOGLE_WEB_CLIENT_ID`.
8. **Actions → Run workflow** to rebuild. Install the new APK.

## 6. Feature status (honest list)

Legend: ✅ implemented · ◐ implemented with real limits · ⚙ needs configuration · ⚠ not verified on a device yet

| # | Feature | Status |
|---|---|---|
| 1 | Google + email/password registration and login | ⚙ Email works offline (device-only account); cloud email + Google need section 5 |
| 2 | Forgot password, sign-out | ⚙ Reset e-mail needs section 5. Sign-out ✅ |
| 3 | Dashboard, schedules, statistics, settings | ✅ |
| 4 | Daily and weekly focus schedules (incl. overnight) | ✅ |
| 5 | Automatic app blocking on schedule | ◐ Accessibility service; Xiaomi battery rules must be set (Setup step 4) |
| 6 | Allowed-app list per activity | ✅ (calls, keyboard, home screen are always allowed) |
| 7 | Permanent adult-site protection, independent of schedules | ✅ ◐ names only, see limits |
| 8 | VPN-based website/domain filtering | ✅ ⚠ |
| 9 | Auto-updating adult blocklists (cached offline) | ✅ |
| 10 | Custom blocklists | ✅ |
| 11 | Educational browsing + SafeSearch | ◐ DNS-level SafeSearch ✅; optional strict approved-sites mode works in browsers whose address bar PACT can read |
| 12 | Strict handling of unapproved / suspicious sites | ◐ heuristics by name + approved-only mode |
| 13 | Access requests with justification | ✅ (15-minute grants after a cooling-off wait; adult sites can't be unlocked) |
| 14 | On-device explicit-content detection | ◐ two-model consensus + sustained evidence; Android 11+; can't see protected screens; positive path untested by me |
| 15 | Protective overlays | ✅ |
| 16 | Daily reports and statistics | ✅ |
| 17 | Emergency override (default 60 min wait) | ✅ never affects adult-site protection |
| 18 | Local storage, offline core protection | ✅ |
| 19 | Optional cloud backup/sync | ⚙ manual + daily backup; restore only *adds* items; no live multi-device sync |

## 6b. Explicit-video detection (X, TikTok, Instagram, everything)

**What it does.** Android lets PACT take a screenshot of whatever is on screen (accessibility screenshot API, no screen-recording
prompt). Every 1 s in X/TikTok/Instagram (2 s elsewhere) PACT runs a cheap image classifier. Only if that looks suspicious does a second
model run (NudeNet, which looks for *exposed genitalia/anus* on two zoomed crops of the screen). A frame counts as explicit only when
both agree. The screen is covered only when 3 of the last 4 samples (balanced) agree over at least ~2 seconds.
**It never acts on:** the "sexy" class, swimwear, gym, dance, fashion, ordinary kissing, ordinary skin, exposed breasts/buttocks alone,
or a single frame. The sensitivity setting only changes how many samples are needed (relaxed 4 of 5, balanced 3 of 4, strict 2 of 3).
**Reaction.** Opaque cover first, then Back (leaves the reel/post but stays in the app); a second hit within 90 s goes Home; a third also
force-closes the app if Shizuku is connected.

**What I tested:** the decision logic (precision cases, sustain window) and the model plumbing, plus both models on an ordinary portrait
photograph (classifier: neutral 97 %, detector: nothing explicit). **What I could not test:** accuracy on real explicit video. I did not
and will not obtain explicit material, so the positive path is unproven until you see it work on your phone.

**Honest limits.** There is no off-the-shelf phone model that recognises "a sex act between people". PACT uses explicit-nudity evidence
as a *proxy*, which is conservative but not the same thing: it will miss clips that are dark, tiny, brief or partly covered, and it can
still be wrong occasionally either way. It cannot see screens an app protects from screenshots (they come out black), and the sound
keeps playing unless the app is left (PACT leaves it). Brave private/Tor windows are secure windows, so the screen scanner can't see
them; there only the DNS filter and the address-bar check protect you. Model sizes: classifier ~17 MB (MIT), detector ~12 MB (**AGPL-3.0**).

**Licence note.** The NudeNet model is AGPL-3.0. That is fine for a private build that you keep for yourself; if you ever share or
publish PACT you must comply with AGPL (e.g. publish the source) or replace that model.

**Permissions needed (nothing new for detection):** the Accessibility service you already enable, plus notifications. Android 11+ is
required for the screenshot API. No screen-recording permission, no storage permission, nothing is uploaded or saved.

## 6c. Shizuku (optional)

Everything is in `docs/SHIZUKU.md`. In short: **implemented, optional, and unverified on a real device.** With Shizuku running you can
let PACT (1) keep its own accessibility service on, (2) force-close an app after repeated attempts, (3) double-check which app is in front,
(4) exempt itself from background limits, (5) use `screencap` as a fallback screenshot. Shizuku does **not** let PACT see inside
other apps' videos or bypass protected screens, so it does not by itself make video detection better. After each reboot Shizuku
needs restarting. In Settings -> Shizuku press Allow, then Grant.

## 7. Limitations you should know

* **Names, not pages.** HTTPS is encrypted. PACT can't read page contents. A brand-new adult site that is on no list and has no
  telling name can get through until lists catch up. The image detector and approved-sites mode are extra nets, not guarantees.
* **Bypasses that remain:** apps that connect to a raw IP address; apps with their own private DNS; a custom Android *Private DNS*
  provider; another VPN turned on (PACT warns you and locks browsers, but can't stop it). PACT blocks browser DNS-over-HTTPS and
  the best-known public resolvers to reduce this.
* **Explicit-content detection** is described honestly in section 6b: sustained two-model agreement, can't see protected screens, can miss and can occasionally mis-flag. Not a promise.
* **Approved-sites mode** can only judge browsers whose address bar it can read (Chrome, Firefox, Edge, Brave, Opera,
  Samsung, DuckDuckGo, Vivaldi). In that mode other browsers are locked out. Chrome updates may rename the address-bar field; PACT has a
  fallback but it isn't guaranteed. In-app browsers/webviews aren't covered by this rule (the DNS filter still applies).
* **This is a commitment tool, not a security lock.** Someone with the phone in hand can remove PACT's permissions or uninstall it
  during an override. PACT makes that slow, visible, and loud.
* Xiaomi/HyperOS can kill background apps; follow Setup step 4. Android may show a persistent "VPN" key icon — that's PACT.
* Some Android versions throttle screenshots; detection pauses then.
* Foreground-service rules on Android 14/15 mean a *background* restart of the VPN can be refused; the always-on VPN setting and the
  boot receiver cover most cases, and PACT alerts you when it can't.

## 8. What is and is not verified (please read)

**Done here (1.1.0 upgrade):**
* The whole project was inspected first; the audit found the adult report form, the browser/Brave gaps and the single-frame detector, all now fixed.
* All non-UI Kotlin was compiled again with the real Kotlin compiler against the real Android 14 `android.jar` (libraries stubbed): clean.
* **20 JUnit tests were executed and pass** (docs/TESTING.md), including real-blocklist checks for Pornhub/XVideos/XHamster/XNXX/RedTube and mirrors, "adult can never be unlocked", Brave detection, and the false-positive cases.
* The NudeNet decoder was cross-checked against the Python reference on the real model output.

**Done earlier (1.0.0):**
* All non-UI Kotlin (VPN service, accessibility service, data layer, workers, auth, classifier, 30 files) was compiled with the real
  Kotlin 2.0.21 compiler against the real Android 14 `android.jar` (third-party libraries stubbed). This caught and fixed a real error.
* The pure logic was unit-tested for real: domain matching against the real 76,811-domain list, heuristics (no false positives on
  essex.ac.uk, wikipedia.org…), SafeSearch mapping, DNS packet building/parsing (cross-checked with an independent DNS library),
  IPv4/UDP/TCP checksums (independently verified), schedule logic including overnight windows.
* The bundled classifier model was loaded and run.
* XML resources and the GitHub workflow were validated for syntax.

**NOT done (I could not):**
* **A real Gradle/APK build** (my environment cannot reach Google's Maven servers) - so no debug APK came out of this upgrade; your GitHub build produces it. The Compose screens were only syntax-checked. New dependencies in 1.1.0: ONNX Runtime, Shizuku api/provider.
  Expect that the first GitHub build may fail on one or two small mistakes. Send me the log and I will fix them.
* **Any test on a physical phone**, including your Redmi Note 13 / HyperOS 2. The VPN, accessibility, overlay and screenshot code
  paths are written to documented Android APIs but are unproven on real hardware. Xiaomi-specific behaviour is the biggest unknown.
* Firebase/Google sign-in end-to-end.
* Shizuku calls, and accuracy of explicit-content detection on real explicit video.
* The APK is now arm64-only (smaller; fine for the Redmi Note 13, won't run on x86 emulators) and larger (~70 MB) because of the two AI models.

## 9. Project layout

```
app/src/main/java/com/pact/app/
  MainActivity.kt, PactApp.kt
  data/           Room database, preferences (+ override state machine)
  core/           policy engine, blocklist manager, schedule engine, status, reports
  dns/            DNS + IPv4 packet code, SafeSearch, DoH-bypass lists
  vpn/            PactVpnService (the DNS-filtering VPN)
  accessibility/  PactAccessibilityService, overlay, address-bar reader
  vision/         image classifier (TFLite) + NudeNet detector (ONNX) + the precision-first judge
  work/           WorkManager jobs (list update, watchdog, daily report), boot receiver, notifications
  auth/           accounts (Firebase REST), Google sign-in, cloud backup
  ui/             Compose screens and the block / request screen
app/src/main/assets/  adult_domains_seed.txt, nsfw_mobilenet_v2.tflite (MIT, GantMan), nudenet_320n.onnx (AGPL-3.0, notAI-tech)
app/src/test/         JUnit tests (20)
docs/                 TESTING.md, SHIZUKU.md, preview/
.github/workflows/android.yml   cloud build
```

## 10. Privacy

Everything runs on the phone. Screenshots are analysed in memory and discarded. Browsing history is never stored: only counts and the
names of *blocked* items for your own reports. The only network traffic is the blocklist download, DNS lookups to the DNS provider you
choose (default Cloudflare Family 1.1.1.3), and the optional Firebase account/backup.

Licences: models — MIT (GantMan/nsfw_model) and AGPL-3.0 (notAI-tech/NudeNet); blocklist — MIT (StevenBlack/hosts) and public-domain-style lists.
