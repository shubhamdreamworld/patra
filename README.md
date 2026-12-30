# Patra (पत्र) — a private document scanner for Android

Patra scans paper with the phone's camera and turns it into clean PDFs and JPGs: edges found,
cropped and straightened automatically, multi-page, with text recognition in English and Hindi.
Everything happens on the phone. No account, no ads, no analytics.

## What it does

- **Scan** one or many pages (Google ML Kit Document Scanner: automatic edges, crop, straighten,
  filters, shadow and stain removal). Photos from the gallery can be scanned too.
- **Library**: grid or list with thumbnails, rename, delete with Undo, sort, and search by name
  *and* by the text on the pages.
- **Save** to `Downloads/Patra` or anywhere you choose ("Save as…"), as one PDF or as JPGs.
  **Share** through Android's share sheet.
- **Text from photo (OCR)**: English and Hindi (Devanagari), offline. Copy the text, or make a
  **searchable PDF** (an invisible text layer over the pictures, so any PDF reader can search and
  copy from it).
- **Locked vault**: a folder that opens only with your fingerprint or the phone's own PIN /
  pattern / password. Files inside are encrypted (AES-256-GCM) and screenshots are blocked.
- **PDF tools**: merge, split, reorder / rotate / delete pages, compress, password-protect
  (AES-256), sign (draw once, place on any page), import PDFs and photos from the phone.
- **ID card mode**: front and back of a card on one A4 page at real size, as offices ask for.
- **Book mode**: scan whole books into one PDF. Patra's own camera takes each page when the picture
  is still and the next one after you turn the page; two-page photos are split at the spine, curved
  lines are flattened, pages are straightened, cropped and cleaned (colour, grey or black-and-white),
  the text is read, and the PDF gets one page size, chapter bookmarks, title and author.
  Black-and-white pages are stored as lossless CCITT G4 (about 10–20 KB a page).
- English and Hindi interface.

## Privacy, honestly

- Patra itself has **no internet permission** (removed from the final manifest). It asks for the
  **camera** only for Book mode (the normal scanner is Google Play services' own screen). It cannot send
  anything anywhere. Your documents stay inside the app until *you* save or share them.
- Pictures are processed **on the phone**: the scanner, the text recognition and the PDF making.
- The **scanner screen belongs to Google Play services**, not to Patra. The first time, Play
  services may download the scanner module (this needs internet and happens inside Play services).
  Google Play services may also send Google anonymous usage statistics under its own settings;
  Patra cannot see or control that. Patra only receives the finished page pictures.
- Text recognition uses models **built into Patra** (ML Kit bundled models), so it works offline.
- No backup: Android cloud backup and device-to-device transfer are switched off for Patra's data.
- When you share from the vault, a decrypted copy is put in Patra's private cache for the
  receiving app; it is deleted the next time Patra starts.
- **Vault warning**: the vault key lives in the Android Keystore and is tied to the phone's screen
  lock. If the screen lock is removed, Android deletes that key and the vault can no longer be
  opened. Move files out of the vault before removing the screen lock.

## Build

Same toolchain as Dhaal: AGP 9.4.1 (built-in Kotlin), Kotlin 2.4.20, Gradle 9.7.1,
compileSdk 37.2, minSdk 26, targetSdk 36, JDK 17.

```
JAVA_HOME=/d/tools/jdk17 ./gradlew :app:assembleDebug     # app/build/outputs/apk/debug/app-debug.apk (arm64)
JAVA_HOME=/d/tools/jdk17 ./gradlew :app:assembleRelease   # one signed APK per CPU (arm64-v8a, armeabi-v7a)
JAVA_HOME=/d/tools/jdk17 ./gradlew :app:connectedDebugAndroidTest   # on-phone tests (or install both APKs and `am instrument`)
```

The release key is `keystore/patra-release.jks` with its passwords in `keystore.properties`
(both git-ignored, kept only on the owner's PC; back them up off the PC). The key was created
anew on 30/10/2026 for 1.0.1: the earlier key was on another machine and is no longer used.
**This version is signed with a new key: uninstall the previous version before installing (your data is not kept).**

## Libraries and licences

| Library | Version | Licence |
|---|---|---|
| Google ML Kit Document Scanner (`play-services-mlkit-document-scanner`) | 16.0.0 | ML Kit Terms of Service (free, closed source) |
| Google ML Kit Text Recognition v2, Latin + Devanagari (bundled) | 16.0.1 | ML Kit Terms of Service (free, closed source) |
| PdfBox-Android (`com.tom-roush:pdfbox-android`) | 2.0.27.0 | Apache-2.0 |
| Bouncy Castle (pulled in by PdfBox-Android; its data files are left out of the APK) | 1.72 | MIT-style |
| Jetpack Compose BOM / Material 3 | 2026.09.00 / 1.4.0 | Apache-2.0 |
| AndroidX CameraX (Book mode camera) | 1.6.2 | Apache-2.0 |
| AndroidX core-ktx, activity-compose, lifecycle, fragment, work, biometric, exifinterface | 1.19.0, 1.12.4, 2.11.0, 1.8.9, 2.11.2, 1.1.0, 1.4.2 | Apache-2.0 |
| kotlinx-coroutines (android, play-services) | 1.10.2 | Apache-2.0 |
| Liberation Sans (inside PdfBox-Android, used for hidden text) | — | SIL OFL 1.1 |
| Noto Sans Devanagari etc. (read from the phone at run time, not shipped) | — | SIL OFL 1.1 |

No AGPL code (no iText, no MuPDF).

## Layout

```
app/src/main/java/app/patra/
  data/   Model (Doc, PageRef, OcrPage), DocStore (folder per document), Vault (encryption), Prefs
  core/   Images (decode, import, ID card sheet, signature stamp, compress), Ocr (ML Kit),
          Pdf (PdfWriter interface + PdfBox implementation), Docs (operations), Output (save/share)
  work/   OcrWorker, ExportWorker (WorkManager)
  ui/     Compose screens (Home, Document, Pages, Text, Signature, Settings) + AppViewModel
docs/BOOK_MODE.md   the next big feature (book scanning), specification
```

## Licence

Meera Ventures' own code is under the MIT License (see LICENSE). Libraries it uses keep their own licences.
