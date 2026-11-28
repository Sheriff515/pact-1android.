# Test plan (PACT 1.1.0)

## A. Automated (JUnit, run with `gradle testDebugUnitTest`; also run during the cloud build)
These were executed while building this release (20 tests, all passing). They test the policy and detection logic, not the Android UI.

| Scenario | Covered by |
|---|---|
| Pornhub / XVideos / XHamster / XNXX / RedTube + mirrors blocked | `ProtectionPolicyTest.namedAdultSitesAndMirrorsAreBlockedByNetworkFilter` (real 76,811-domain list) |
| Same adult verdict for Brave and Chrome, with strict mode on or off | `adultIsBlockedInEveryBrowserRegardlessOfSettings` |
| Ordinary websites allowed (strict mode only blocks if you turn it on) | `ordinaryWebsitesAreAllowedByDefault` |
| Approvals, temporary grants, override cannot unlock adult | `nothingCanUnlockAdult_...` |
| Existing access-request grants still work for non-adult blocks | `ordinaryCustomBlocksStillUseTheAccessRequestSystem` |
| Emergency override for adult content is DENIED | `AdultProtection.requestOverride()` in the test above |
| Swimwear, gym, dance, fashion, kissing, beach nudity, anatomy, anime never flagged | `ordinarySocialMediaContentIsNeverPositive` |
| One frame never blocks; evidence must be sustained | `oneFrameNeverBlocksAndEvidenceMustBeSustained` |
| Brave detected by package family (stable / beta / nightly) | `braveIsDetectedByFamilyNotOneExactPackage` |
| NudeNet decoding equals the Python reference on the real model output | `nudeNetDecoderMatchesPythonReferenceOnRealModelOutput` |

## B. Manual, on the phone (needs the installed APK; not yet run by me)
Before starting: finish the Setup checklist (VPN on, accessibility on). Use Settings -> Detection diagnostics to watch live scores.

| # | Scenario | How | Expected |
|---|---|---|---|
| 1 | Pornhub in Brave | Open Brave, type `pornhub.com` | Black cover appears at once; Brave goes Back then Home; no request button; page never shows. Returning to Brave re-triggers |
| 2 | Pornhub in Chrome | Same in Chrome | Same |
| 3 | Ordinary site in Brave | Open `wikipedia.org`, `news.ycombinator.com` | Loads normally |
| 4 | Ordinary site in Chrome | Same | Loads normally |
| 5 | Open Brave itself during a focus schedule | Start an activity that doesn't list Brave | Brave opens (Settings -> "Always allow Brave" is on by default) |
| 6 | Ordinary TikTok / Reel / X video | Watch normal clips, dance, gym | Never covered. If one is, open Detection diagnostics and send me the numbers |
| 7 | Explicit video on X / TikTok / Instagram | You need real explicit material; I cannot supply it. Watch the diagnostics card | Expected: after ~3 samples (about 3 s) the screen is covered, X/TikTok/Instagram steps Back (then Home on repeat). Treat this as **unproven until you see it** |
| 8 | Access request for an ordinary scheduled block | Open a blocked app during a schedule -> "Request access" | Justification form, wait, 15 min access |
| 9 | Emergency override vs adult | Home -> Emergency override -> "Try to override adult protection" | Red "DENIED" message |
| 10 | Without Shizuku | Do not install or start Shizuku | Everything above still works; Settings -> Shizuku says "Not installed" |
| 11 | Adult block plumbing without any site | Settings -> "Adult block screen" / "Explicit cover screen" | Cover shows for ~6 s. Tests the overlay only |
| 12 | VPN interruption | Turn on another VPN, or Settings -> VPN -> forget PACT | Loud notification at once; browsers locked until restored |

## C. Things I could not test
Real Gradle build, real device behaviour (HyperOS 2 / Android 15), Shizuku, Google sign-in, and the positive path of explicit-content detection.
