# LUMA 1.0.0: launch release (paste into Google AI Studio)

You are preparing the first public release of LUMA by NARVO STUDIO. This is an existing, working app. Do not rebuild it, replace it or remove any working feature. Everything below is checked in the REAL app, not in the demo.

General rules
- Never fake functionality. Never claim a test passed or an APK was built if you did not run it. Write "not run" and say why.
- Do not change how existing features work, except where this file says so.
- No new permissions, no new dependencies, no analytics, no accounts, no payments, no QR code.
- Reference preview: LUMA-prototype-v10.html is attached. It shows the story screen, the About screen and the update pop-up. Match its look and motion. Where the preview and the real app differ in features, the real app wins.
- Part 6 (the audit) is the most important part. Do not skip it.

---
## PART 1. Release identity, version and signing
Decisions already made by the owner:
1. **App name:** LUMA. Launcher label "LUMA".
2. **Application ID:** change `applicationId` from `com.aistudio.novaisland.kxmprq` to `com.narvo.luma`. This is the last time it changes. Do NOT rename the Kotlin package or move source files. Search the whole project for the old ID and update every use, including: the ADB command text in the call-controls screen, any FileProvider authority, notification channel or intent action strings, and any permission or companion-device text. Report every place you changed.
3. **Version:** `versionName = "1.0.0"`, `versionCode = 1`. (The new application ID makes this a new app, so code 1 is valid.) From now on versionCode only goes up, never down, and never repeats.
4. **Update check:** the GitHub update checker must treat `v1.0.0` or `1.0.0` as a valid tag, compare versions as numbers (1.10.0 is newer than 1.9.0), and never offer an update that is older or equal. The repository field stays empty until the owner fills it in. Do not hard-code a repository.
5. **Release build:** `isDebuggable = false`, remove or gate every debug log and debug-only screen behind `BuildConfig.DEBUG`. Turn on `isMinifyEnabled` and `isShrinkResources` ONLY IF you also add keep rules and then test that these still work in the release build: notification listener, in-call service, accessibility overlay service, the Wi-Fi companion link, the GitHub update check, the route window and music. If anything breaks, turn minify off and say so. Do not ship a minified build you did not test.
6. **Signing:** keep the existing release signing config as it is (the project says not to change it). In your report say which key signed the APK and whether the owner can export that key. Say plainly: every future update must be signed with the same key, or users cannot update. Never create a new key silently.
7. **Output:** one release APK named `LUMA-1.0.0.apk`, its SHA-256 in `LUMA-1.0.0.apk.sha256`, plus the notes in Part 5. Show the APK path and size.

---
## PART 2. First launch: THE ART & THE ARTIST
A personal letter from an independent creator. Premium, minimal, Apple-like. Not a corporate About Us page.

Behaviour
- Order on the very first launch: splash, then this story, then the existing setup steps.
- Shown once. Remember completion in persistent local storage (`storySeen`). Never show it again on normal launches. Never replay it after an update.
- No Skip button, no close button. The user scrolls through it. System Back during the first run must not skip it (Back sends the app to the background; the story shows again next launch until it is completed).
- A small text button "About LUMA" sits in the top-right corner (not a Skip). It opens a bottom sheet: "LUMA stands for Live, Unified, Mobile, Assistant." plus the LUMA LIVE description (Part 4) and "NARVO: Narrative, Artistry, Research, Vision, Originality. An independent creative and technology studio turning imagination into experiences."
- The only action at the end is one button: **Enter LUMA**. It stores `storySeen = true` and continues to the setup steps.
- The same story is always available again from **Settings, About, "The Art & The Artist"** (the app has no Profile screen, so About is the place). There the end button says "Done" and returns.
- Works offline. Dark and light themes: black background and white text in dark, white background and black text in light, accent blue #0a84ff.

Design
- Hero: small spaced caps "NARVO STUDIO PRESENTS", title "The Art & The Artist" (about 46sp bold, tight), one line "A short letter from the person who made LUMA.", a gentle scroll cue.
- Each section: number in accent blue (01 to 07), title in bold uppercase (about 30sp), a small animated vector visual in a rounded 22dp card (150dp tall), then the text at 17sp with 1.5 line height. Spacing 56dp between sections, 26dp side padding.
- Sections fade in and rise 18dp when about 18 percent visible (700 ms ease out). Reduce motion: no movement, content simply visible.
- Top and bottom edges fade into the background so text never collides with the status bar or the button.
- The tab bar is hidden on this screen.
- The visuals are drawn in Compose (Canvas or vector), with no image files and no new libraries:
  1. Idea: a small white dot that stretches into a blue capsule and back (loop 4.2 s).
  2. Artist: a film clapperboard whose clapper snaps shut (loop 3.6 s).
  3. Not built alone: four round nodes (N, AI, GPT, C) with dashed lines flowing into one blue capsule in the middle.
  4. The part you don't see: a small log that prints "Build failed", "Build failed", "Unexpected error", "Build failed", "Start again" in red, then "Build successful" in green.
  5. Technology should be accessible: a large "₹0" with "No subscriptions", "No premium walls", "No mandatory payments" under it.
  6. Support: a softly beating heart with "Optional. Always." under it. No QR code, no payment details, no payment button.
  7. Thank you: the LUMA logo with a slow glow.
- Final signature, centred: "NARVO STUDIO" in spaced caps, "Created by Narsing Giri.", "Dream. Create. Share." in accent blue.

Story text (use exactly this, do not rewrite, do not shorten)

### Section 01. EVERYTHING STARTS WITH AN IDEA.
Sometimes, you don’t need to be a professional to create something.

You just need an idea and the curiosity to find out whether you can bring it to life.

LUMA started with a simple thought: *What if Android could have a more interactive, beautiful and useful notification experience?*

And that’s where the journey began.

### Section 02. MEET THE PERSON BEHIND IT.
I’m Narsing Giri.

I’m a filmmaker, a director and someone who loves creating things.

I’m not a professional software developer. I don’t know everything about coding.

I simply have ideas, curiosity and the desire to turn those ideas into something real.

Building applications is my hobby. Creating stories and cinema is another part of who I am.

### Section 03. NOT BUILT ALONE.
LUMA is a combination of imagination, technology, experimentation and collaboration.

I brought the original idea, creative direction and vision.

Google AI Studio helped bring the application to life.

ChatGPT helped me think through problems, understand concepts and refine the experience.

Claude helped me throughout the journey of building LUMA.

Different contributions, working towards one creation.

Credits card (four rows, label above name):
- Original idea and creative direction: Narsing Giri
- Development environment: Google AI Studio
- Creative and technical assistance: ChatGPT
- Development assistance: Claude

### Section 04. THE PART YOU DON’T SEE.
Behind this little application are countless attempts, broken builds, unexpected errors and things that didn’t work the way I imagined.

I spent hours trying to fix things, sometimes starting again from almost nothing.

It didn’t cost me a fortune in money.

It cost me time, patience and sometimes the one thing every creator struggles to keep: hope.

But eventually, here you are, looking at something that once existed only in my imagination.

### Section 05. TECHNOLOGY SHOULD BE ACCESSIBLE.
I originally created LUMA for myself.

I wanted an experience that made my Android phone feel more alive.

But then I thought: *What if someone else wanted the same thing but didn’t know how to build it?*

So I decided to share it.

**LUMA is free to use.**

No subscriptions. No premium walls. No mandatory payments.

My intention is to keep it free in the future too.

Technology should be something people can enjoy, not something everyone has to pay to experience.

### Section 06. IF YOU FEEL LIKE SUPPORTING.
If you enjoy LUMA and ever feel like supporting the person behind it, you’ll have that option in the future.

Even ₹1 would mean something.

But please remember:

**You don’t owe me anything.**

Support will always be optional.

No features will be locked. No subscriptions will be introduced just for support. The application will remain free.

### Section 07. THANK YOU FOR BEING HERE.
If you’ve read this until the end, thank you.

Thank you for giving something I created a place on your phone.

I’m still learning, still experimenting and still creating.

LUMA is just one small part of that journey.

You’re not just using an application. You’re experiencing something that once existed only as an idea.

Take care.

And enjoy LUMA.

Note to the builder: the owner wrote "Cloud" in the credits. This is "Claude". It is written as Claude above. Do not change the facts: Narsing Giri is the original creator and thinker, and the credits must not overstate anyone's part.

---
## PART 3. What's New pop-up after an update
Behaviour
- Store the last seen `versionCode`. On first install, do not show it (the story is shown instead). After an update, when the main screen is ready, show the pop-up ONCE for that version, then store the version. Never show it during setup or over a system permission screen. If the update happens while the user is in setup, show it afterwards.
- Header: "What's new" and "Version X.Y.Z".
- Four fixed groups in this order: **New**, **Improved**, **Fixed**, **Removed**. A group with no items shows "None" (greyed). Every release shows all four groups.
- Every item in New, Improved and Fixed is tappable: the pop-up closes, the app opens the exact screen where the item lives, scrolls to the right section, and pulses a blue highlight ring around it for 2 seconds. Example: "New torch animation" opens Customise, scrolls to the Torch section and highlights it. Removed items are not tappable (there is nothing to open).
- Button at the bottom: "Got it".
- Settings, What's new keeps the history of every version in the same format with the same tap-through.
- Data-driven: create one file `ReleaseNotes.kt` with a list per version. Each item has: type (NEW, IMPROVED, FIXED, REMOVED), title, one-line detail, destination route, and an anchor key for the section to scroll to and highlight. Every settings section that can be a destination gets an anchor key. Adding a release must need only a new entry in that file.
- Version 1.0.0 entry: type NEW, "First public release", with the main features as items, each pointing to its screen.
- Debug builds only: a row in About "Preview the update pop-up" that shows a sample. It must not exist in the release build.
- The same entries are used to write the GitHub release notes (Part 5).

---
## PART 4. Branding: LUMA, NARVO STUDIO, LUMA LIVE
- App: **LUMA**. Studio: **NARVO STUDIO**. Main feature: **LUMA LIVE**. The floating interface component: **Live Capsule**.
- Do not use the words "Dynamic Island" or "island" in anything the user can see. Replace them with "LUMA LIVE" (the feature) or "Live Capsule" (the component). Search everywhere users can read: strings.xml, Compose text, notification channel names and the foreground-service notification, permission and accessibility explanations, the accessibility service label and description, toasts, the Problem report text, store text. Examples: "Island is on" becomes "LUMA LIVE is on", "Clear island" becomes "Clear Live Capsule", "Island in landscape" becomes "Live Capsule in landscape".
- Do not rename Kotlin classes, files, internal IDs or Android API names.
- Description text: "LUMA LIVE brings notifications, music, calls, charging information and supported live activities together in one interactive capsule on your Android device."
- About screen: logo, "LUMA", "Version 1.0.0", the description, "NARVO STUDIO", the NARVO acronym (Narrative, Artistry, Research, Vision, Originality), "Dream. Create. Share.", rows: The Art & The Artist, What's new, Privacy, Open-source licences (Inter font, MapLibre, OpenFreeMap and OpenStreetMap credits that already exist).
- Add one line in About: "LUMA is an independent creation by NARVO STUDIO. Not affiliated with any phone maker."

---
## PART 5. Documents to produce
Create in the repository root: `README.md` (what LUMA is, the features, the permissions and why each is needed, how to install, how to update, build instructions, the free and no-ads promise, credits), `CHANGELOG.md` (1.0.0 entry in the same four groups), `PRIVACY.md` (the same text as the in-app Privacy screen), `RELEASE_NOTES_1.0.0.md` (the GitHub release text, generated from ReleaseNotes.kt), and `docs/HOW_TO_RELEASE.md` (the steps to ship the next version: edit ReleaseNotes.kt, raise versionCode, build, sign, tag, publish). Do not invent a licence: put a `LICENSE` file only if the owner has chosen one, otherwise write "licence to be chosen" in the report.
In-app Privacy screen (About, Privacy): say exactly what is true after you check the code: notification content is read on the device only to draw the Live Capsule, nothing is sent anywhere, no account, no analytics, no ads. The optional real map asks for location only when chosen. If the code does anything else, say so. Do not write a promise the code does not keep.

---
## PART 6. Launch-readiness audit of the REAL app (do all of it)
Go through the whole project, screen by screen, in a release build. Do not trust the demo. For every line write PASS / FIXED / FAIL / NOT RUN with one sentence of how you checked it.

A. **Every screen and control.** Open every screen from the first launch to the last. Every switch, slider, chip, row and button does what its label says. Nothing is a dead end. Every screen can be reached and left. Back always works. No text is cut, overlapping or placeholder.
B. **Demo equals reality.** Every demo shows only what the real feature can do. List any demo that shows more.
C. **Animations (real device or emulator, release build).** Every animation follows the 13 principles file (LUMA_MOTION_13_RULES.md) if it was applied. No dropped frames on open, close, scroll or tab switches. No flicker, no jump, no frame where something is in the wrong place. The island/Live Capsule never moves by itself. Reduce motion works.
D. **Alignment and symmetry.** Left and right padding equal on every screen (20dp), same card gaps, same corner radii per component type, titles at the same position on every screen, icons and text centred on one baseline, switches and chevrons on one vertical line, bottom bar centred, nothing under the system bars or the camera cut-out. Check widths 360dp, 411dp and 600dp, font scale 1.3 and display size large.
E. **Themes and orientation.** Dark and light, every screen. Portrait and landscape. Check that a rotation never loses state.
F. **Android versions.** minSdk 24 up to the target. Check the permission flows on Android 12, 13, 14 and the newest you can run. Say which you could not run.
G. **Permissions.** Each one is explained before the system screen opens. No unnecessary permission is declared (list every permission in the final manifest and justify each). Denying any permission never crashes the app and shows a clear next step.
H. **Reliability.** Survives process death, rotation, low memory, force-stop and reboot (the service comes back if the user allowed it). The pop-up hider restores everything on exit (existing behaviour). No crash on a notification with missing or odd fields. Run a monkey test of at least 5 minutes and report crashes.
I. **Battery and memory.** No wake locks without need, no polling loops, no leaked overlay windows or bitmaps after turning LUMA off. The foreground service type and notification are correct.
J. **Security and privacy.** No secrets or keys in the code. Cleartext traffic off. Only components that must be exported are exported. Backup rules reviewed. Nothing sensitive in logs.
K. **Accessibility.** TalkBack labels on every icon button, touch targets 48dp or larger, contrast at least 4.5:1, nothing relies on colour alone.
L. **Text.** All user text is in strings.xml, no typos, consistent names (LUMA, LUMA LIVE, Live Capsule, NARVO STUDIO), no "island" and no "Nova" visible anywhere.
M. **Store basics.** Launcher icon (round, adaptive, monochrome if supported), name, version, no leftover debug or test screens, app size reported.
N. **Missing launch items.** If you find anything a public app needs that is missing and small, add it. Do not add features. Examples: an empty state, an error message, a missing back button, a missing label. List every one under "Added by me".

## Final report (required format)
1. Build: success or fail, APK path, size, applicationId, versionName, versionCode, signing key used.
2. A table for A to N: item, how checked, result.
3. "Added by me": every addition, one line each. If none, write "None".
4. "Changed behaviour": anything that works differently from before. If none, "None".
5. "Could not check": everything you could not run, and why.
6. Confirmation that no feature, option or animation was removed. If you removed anything, say what and why.
