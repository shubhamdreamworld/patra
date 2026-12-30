# Patra — work log (handoff notes)

Last updated: 2026-10-30 (1.0.1: Hindi parity, vault key-loss path). Written so someone else can continue.
Read this file first, then `README.md` and `docs/BOOK_MODE.md`.

## What Patra is

Patra ("पत्र", document) is a CamScanner-type document scanner for Android.
- Scanner: Google ML Kit Document Scanner (`GmsDocumentScanning`, mode FULL, gallery import on,
  100-page limit; ID card mode uses a limit of 2).
- OCR: ML Kit Text Recognition v2, Latin + Devanagari, bundled models (offline).
- PDFs: PdfBox-Android 2.0.27.0 behind a `PdfWriter` interface (swappable).
- UI: Jetpack Compose + Material 3, "Lagoon" look: neutral greys and one teal accent
  (`#00796E` light / `#3DD6C3` dark), light and dark themes, 48 dp targets, TalkBack labels.

The owner's priorities (shared with Dhaal):
- **Nothing leaves the phone.** No accounts, ads or analytics; no INTERNET permission.
- Simple, polished, one accent. The owner is not a developer: explain in plain words.

## Ground rules (owner's standing instructions)

- **Never `git push`, never run `gh`, no remote.** Commit locally in logical steps.
  (31 Dec 2026: the owner now has it on GitHub, public, and lets it be pushed from the 16 GB PC.)
- **Only the owner is credited:** no co-author lines in commits (owner, 31 Dec 2026).
- **Never commit the signing key.** `keystore/` and `keystore.properties` are git-ignored
  (checked with `git check-ignore`). Backup: `C:\Users\shubh\Documents\Patra-signing-backup\`.
  Never print the password.
- **Testing only on the owner's USB phone** (OPPO CPH2251, Android 13, 1080x2400,
  `MN8XRKXSEUOVU8Z9`), no emulator. Use
  `MSYS_NO_PATHCONV=1 "$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" -s MN8XRKXSEUOVU8Z9 ...`.
- **The phone is shared** with two other jobs. Before driving it create
  `C:\Users\shubh\AppData\Local\Temp\dhaal-phone.lock` containing `patra` only if it does not exist
  (if it exists and is < 10 min old, retry every 30 s); hold it for one run (< 5 min); delete it.
  A helper is easy to rewrite: see "Phone" below.
- **Never touch** `app.dhaal`, `app.dhaal.reader`, `app.dhaal.perf`, `app.dhaal.bg`
  (`app.dhaal.reader` also offers to open PDFs — never pick it in a chooser).
- Screenshots go to `C:\Users\shubh\Pictures\patra-v1` (not the repo).
- Licences: no AGPL (no iText, no MuPDF), no non-commercial model weights.

## Build and test

```
JAVA_HOME=/d/tools/jdk17 ./gradlew :app:assembleDebug            # arm64 debug APK
JAVA_HOME=/d/tools/jdk17 ./gradlew :app:assembleRelease          # signed per-ABI APKs
JAVA_HOME=/d/tools/jdk17 ./gradlew :app:assembleDebugAndroidTest # then install both, and:
adb shell am instrument -w app.patra.test/androidx.test.runner.AndroidJUnitRunner
```

- Debug and release are signed with different keys: uninstall `app.patra` before switching.
- `adb install` needs a Windows path (`'D:\patra\app\build\...apk'`) from Git Bash.
- Release APK sizes: arm64-v8a 10.6 MB, armeabi-v7a 9.7 MB (with Book mode) (R8 + resource shrinking, the OCR
  native library compressed in the APK, PDFBox CJK CMaps and Bouncy Castle data left out).
- Verifying PDFs on the PC: a throwaway Gradle project with desktop `org.apache.pdfbox:pdfbox`
  2.0.32 and `PDFTextStripper` (lived in the session scratchpad; easy to recreate).
- Test pictures: generated with a small Java2D program (A4 letter in English + Hindi, rotated a
  few degrees on a dark "wooden table", plus ID card front/back), pushed to
  `/sdcard/Pictures/PatraTest/` and media-scanned, then imported through the scanner's gallery.

## Data model (on disk)

```
files/docs/<id>/doc.json          name, kind, page list [{file,w,h,rot}], ocr state, size
files/docs/<id>/pages/p_*.jpg     one JPEG per page (never re-encoded on turn: rot is metadata)
files/docs/<id>/ocr/p_*.jpg.json  words + boxes per page (in the page-as-shown space)
files/docs/<id>/text.txt          all text, for search
files/docs/<id>/thumb.jpg
files/trash/<id>                  deleted with Undo pending; emptied at start-up
files/vault/key.bin               vault key wrapped by Keystore key "patra_vault_kek"
files/vault/docs/<id>/...         same layout, every file AES-256-GCM (iv + ciphertext)
files/signature.png
cache/share/                      files handed to the share sheet; cleared at start-up
```

PDFs are made only on export, streamed page by page by `ExportWorker` (WorkManager) through
`PdfWriter` (PdfBox with `MemoryUsageSetting.setupTempFileOnly()`), so long documents don't need
to fit in memory. JPEGs are embedded as they are. Passwords for PDFs are kept only in memory
(`Services.putSecret`), never in WorkManager's database.

## Done (committed)

See `git log`. Verified on the phone (debug build unless noted):
- Scan 2 pages through the ML Kit scanner (gallery import of generated pages): edges, crop and
  straightening worked; the document opened with both pages.
- OCR: English and Hindi read almost perfectly (one doubled letter in a Hindi word); Copy all
  works (Android's clipboard preview appeared).
- PDF saved to `Downloads/Patra` (280 KB for 2 pages); on the PC, `PDFTextStripper` extracted the
  full English and Hindi text in the right order: the searchable layer works.
- ID card mode: front and back on one A4 sheet at real size.
- Merge (2 documents → 3 pages), password-protected PDF (refused without the password, opened
  with it, AES-256), Compress "Smallest" (435 KB → 168 KB), Edit pages (turn and move, saved).
- On-phone tests (`CoreTest`, 4/4 pass): vault encrypts at rest (no JPEG header, no plain name or
  text on disk), moves in and out, refuses when locked, wrong key fails; PDF has English + Hindi
  searchable text, AES password, a turned page is landscape; merge/split/compress.
- Release build: first run crashed on Scan (R8 full mode removed ML Kit's component registrar
  constructors) — fixed with keep rules in `app/proguard-rules.pro`.

## Known gaps / to do

- Book mode: see the status table in `docs/BOOK_MODE.md` (not done: finger removal, auto TOC,
  PDF/A, EPUB, Gurmukhi OCR; not tested on a real book).

- **Vault unlock was not tried end to end on the phone**: the test phone has no screen lock and no
  fingerprint, so Patra correctly says "Set a screen lock first". The encryption itself is covered
  by `CoreTest`; the BiometricPrompt + Keystore path and FLAG_SECURE need a phone with a screen lock.
  The 1.0.1 code review of that path (`data/Vault.kt`, `MainActivity.unlockVault`) and the manual
  test plan are in "Vault unlock — review and manual test (1.0.1)" below.
- Pages are reordered with arrow buttons (select, move earlier/later); drag-and-drop is for Book mode.
- The document viewer zoom is basic (pinch / double-tap).
- "Open" after saving shows a chooser (Patra itself is excluded so it doesn't re-import).
- ~~Hindi translation covers the main screens; a few rarer strings fall back to English.~~ Done in
  1.0.1: every English key has Hindi, and `app/src/test/.../StringsParityTest.kt` fails
  `testDebugUnitTest` if the two files ever diverge again (missing/stray keys, plural quantities,
  `%1$s` placeholders, untranslated text). Run it with `./gradlew :app:testDebugUnitTest`.

## Vault unlock — review and manual test (1.0.1, 30/10/2026)

Code read: `data/Vault.kt`, `MainActivity.unlockVault`, `PatraApp` (locks on `ON_STOP`),
`Root.kt:124` (`FLAG_SECURE` follows `vm.secureScreen()`), `Home.kt` `VaultTab`.

What was right already: `BIOMETRIC_STRONG | DEVICE_CREDENTIAL` on Android 11+, `BIOMETRIC_WEAK |
DEVICE_CREDENTIAL` on 8–10 (the only combinations androidx.biometric 1.1.0 supports there); no
negative button when device credential is allowed (androidx requires that); Keystore key is a
*timed* key (15 s, `AUTH_BIOMETRIC_STRONG | AUTH_DEVICE_CREDENTIAL` on 11+), so no `CryptoObject`
is needed and the phone's PIN works as a fallback; `setInvalidatedByBiometricEnrollment(false)`;
`canAuthenticate` gate → "Set a screen lock first"; vault locks when the app goes to the
background; vault screens are excluded from screenshots.

What was evidently wrong and is fixed in 1.0.1:
1. Screen lock removed after set-up → Android deletes `patra_vault_kek`. `prepareKeystoreKey()`
   then silently made a **new** key, `openAfterAuth()` failed to unwrap `key.bin`
   (`AEADBadTagException`) and the user saw "try again" for ever, with no way out. Now:
   `Vault.keyLost` is checked before the prompt, `prepareKeystoreKey()` refuses to create a key
   over an existing `key.bin` (`VaultKeyLostException`), `openAfterAuth()` maps a missing key or a
   bad tag to the same exception, and the Vault tab shows "The vault key is gone" with a
   confirmed **Start the vault again** (`Vault.reset()`: deletes `files/vault/`, drops the alias).
2. `ks.getKey(ALIAS) as SecretKey` could NPE → generic "try again". Now a clear exception.
3. `ERROR_NO_DEVICE_CREDENTIAL` / `ERROR_NO_BIOMETRICS` / `ERROR_HW_NOT_PRESENT` now show
   Patra's own "Set a screen lock" hint; `UserNotAuthenticatedException` is caught separately
   (logged, "try again").

Manual test (needs a phone WITH a screen lock; ~10 min; debug build is fine):
1. Settings → Security: set a PIN. Optionally enrol a fingerprint.
2. Patra → Vault tab → **Unlock**. Expect the system sheet "Open the vault / Use your fingerprint
   or the phone's screen lock". Cancel it: no message should appear.
3. Unlock again with the fingerprint: the vault opens (empty state "The vault is empty").
   Press Home, reopen Patra: the vault must be locked again (ON_STOP lock).
4. Unlock with the **PIN** instead (tap "Use PIN" / the credential option): the vault opens.
   On Android 8–10 also try face unlock if the phone has it: if Patra answers "Couldn't open the
   vault. Please try again." that is the `UserNotAuthenticatedException` path (weak biometric not
   accepted by Keystore) — the PIN must still work.
5. Documents tab → long-press a document → **Move to vault**. Switch to the Vault tab: the
   document is listed. Try a screenshot (power + volume down): Android must refuse ("Can't take
   screenshot due to security policy"). Open the document, scan into the vault, move it out again.
6. Wait > 15 s with the vault open and open a document: it must still open (the vault key is in
   memory; the 15 s window only matters during unlock).
7. Lock the vault with the padlock icon; "Unlock" → cancel → the Vault tab stays locked.
8. **Key-loss path**: with at least one document in the vault, Settings → Security → remove the
   screen lock (set to None/Swipe). Reopen Patra → Vault → Unlock. Expect "Set a screen lock
   first" (no lock yet). Set a new PIN, reopen Patra → Vault → Unlock. Expect the toast
   "The vault key was removed by Android…" and the tab shows **The vault key is gone** with
   **Start the vault again**. Tap it → confirm. Expect "The vault was started again", then
   **Unlock** opens an empty vault with the new PIN, and moving a document in works.
9. Hindi: Settings → System → Languages → add Hindi for Patra (or set the phone to Hindi) and
   repeat 2 and 8: every sheet, toast and button must be in Hindi (no English fallbacks).
10. `adb logcat -s Patra` during 2–8 must show no stack traces other than the deliberate
    "vault open: keystore not authenticated" in step 4.
- Fonts for the hidden text: Latin from PdfBox's Liberation Sans; Indian scripts from the phone's
  own `/system/fonts/NotoSans*<Script>*.ttf` (not shipped). A phone without them gets no hidden
  text for those letters (the picture is unaffected).

## Book mode (built 2026-10-23)

Specification and status: `docs/BOOK_MODE.md`. Code: `core/book/` (pure Kotlin picture
processing, `AutoCapture`, `Books`), `work/BookWorker.kt`, `ui/book/` (capture, grid, spine,
new book). PC test of the pipeline on a photo:
`./gradlew :app:testDebugUnitTest -Ppatra.book=<photo.jpg> -Ppatra.out=<folder>` (writes the pages).
Logs on the phone: `adb logcat -s PatraAuto PatraBook`.

## Phone helper (Git Bash)

```
LOCK=/c/Users/shubh/AppData/Local/Temp/dhaal-phone.lock
A() { MSYS_NO_PATHCONV=1 "$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" -s MN8XRKXSEUOVU8Z9 "$@"; }
# lock: if [ ! -e $LOCK ]; then printf patra > $LOCK; fi   (else wait 30 s and retry)
# shot: A exec-out screencap -p > /c/Users/shubh/Pictures/patra-v1/NN-name.png
```
