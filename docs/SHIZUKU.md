# Shizuku investigation (PACT 1.1.0)

Device: Redmi Note 13, HyperOS 2, Android 15. **Shizuku is optional. PACT's core blocking never calls it in a way that can fail.**

Shizuku lets an app run commands with the Android **shell** identity (the same rights as `adb shell`). It does **not** give an app root, and it does not remove Android's per-app sandbox or user-consent rules.

| Idea | What Shizuku can really do | Status in 1.1.0 |
|---|---|---|
| Detect the foreground app | `dumpsys window` as shell shows the focused window, independent of accessibility events | **Implemented** as a backup check (every ~6 s, only while the screen is on and Shizuku is connected) |
| Stronger enforcement against opening blocked apps | `am force-stop <pkg>` stops the app and its audio completely | **Implemented**: used after repeated attempts (adult site 2nd strike, explicit content 3rd strike). Never used for ordinary app blocks |
| Keep PACT's accessibility service alive | Shell can `pm grant` PACT `WRITE_SECURE_SETTINGS`; PACT then re-enables its own accessibility service if it is switched off or killed (this also avoids the "Restricted setting" greyed-out switch) | **Implemented** (Settings -> Shizuku -> Self-protection). Needs a one-time grant |
| Keep PACT running on HyperOS | `cmd deviceidle whitelist`, `appops ... RUN_IN_BACKGROUND`, `am set-standby-bucket` | **Implemented** (button "Harden background running"). Xiaomi's own cleaner can still override; unverified on HyperOS 2 |
| Reliable blocking overlays | Not needed: accessibility overlays already work without extra rights | Not implemented (no benefit) |
| Improve browser restrictions | Shell could disable browser packages, which is far too invasive and breaks Brave | Not implemented, deliberately |
| Inspect video content in X / TikTok / Instagram | **No extra access.** Shell `screencap` can grab the screen without a consent dialog, but it still cannot see secure (FLAG_SECURE / DRM) windows, costs 150-300 ms per grab, and has no per-app access to video. MediaProjection's consent dialog is a user-consent step that Shizuku does not automatically approve | Accessibility `takeScreenshot` stays the main path. `screencap` is wired in as a **fallback** only when Android reports an internal screenshot error |
| System-enforced always-on VPN lockdown | Would need a privileged call, and "block connections without VPN" would also block all traffic that PACT's DNS-only tunnel doesn't carry | Not implemented |

## Why not MediaProjection?
MediaProjection needs a consent dialog for every capture session on Android 14/15, a foreground service of type `mediaProjection`, and shows a persistent screen-recording indicator. AccessibilityService.takeScreenshot already exists in PACT, needs no per-session consent, and returns the same composited frames. Both are blind to secure windows.

## Using it
1. Start Shizuku (Wireless debugging -> pairing -> Start). It must be restarted after each reboot.
2. PACT -> Settings -> Shizuku -> **Allow** (Shizuku shows its permission prompt).
3. **Grant** (self-protection) and optionally **Harden background running**.
If Android refuses the grant on HyperOS: Developer options -> turn on **USB debugging (Security settings)**, then try again.

## Not verified
All Shizuku calls use reflection into `rikka.shizuku.Shizuku` (including the non-public `newProcess`) and shell commands. They compile and degrade gracefully, but I could not run them on a device with Shizuku.
