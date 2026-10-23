# Patra — work log (handoff notes)

Last updated: 2026-10-23. Written so another agent or Claude account can continue.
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

- **Never `git push`, never run `gh`, no remote.** Commit locally in logical steps, messages
  ending with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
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
- Pages are reordered with arrow buttons (select, move earlier/later); drag-and-drop is for Book mode.
- The document viewer zoom is basic (pinch / double-tap).
- "Open" after saving shows a chooser (Patra itself is excluded so it doesn't re-import).
- Hindi translation covers the main screens; a few rarer strings fall back to English.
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
