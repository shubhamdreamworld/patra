# Changelog

All notable changes to Patra. Dates are DD/MM/YYYY.

## 1.0.1 (versionCode 2) — 30/10/2026

**This version is signed with a new key: uninstall the previous version before installing (your data is not kept).**

### Fixed
- **Hindi screens are complete.** 40 strings that silently fell back to English (compressing,
  page import, password show/hide, scanner-unavailable, signature, chapter editing, book-page
  flags, camera errors, the privacy text, the A4/US Letter page sizes, …) now have Hindi.
  A unit test (`StringsParityTest`) fails the build whenever `values/strings.xml` and
  `values-hi/strings.xml` diverge: missing or stray keys, different plural quantities,
  different `%1$s`-style placeholders, or a "translation" that is still the English text.
- **Vault unlock after Android deletes the key.** When the phone's screen lock is removed,
  Android deletes the authentication-bound Keystore key the vault depends on. Before, the next
  unlock quietly created a *new* key, could never unwrap the old vault key, and showed
  "Couldn't open the vault. Please try again." for ever. Patra now detects the lost key before
  the prompt, explains it in plain words, and offers "Start the vault again" (with a
  confirmation; this deletes the unreadable documents). The same message is shown if the
  wrapped key no longer matches the Keystore key.
- Vault unlock errors are more specific: "no screen lock / no biometrics" cases show Patra's own
  hint instead of the raw system text; a Keystore `UserNotAuthenticatedException` (weak
  face unlock on Android 9/10, or a slow phone past the 15-second window) asks to try again.

- Lint is clean (0 errors; was 11): the Downloads/ API-29 guard is spelled out for lint,
  the camera exposure lock opts in to `ExperimentalCamera2Interop` where it is used, the share
  chooser title comes from `stringResource`, and the Hindi plurals `delete_docs_title` /
  `jpg_files` include the number in their "one" form (Hindi's "one" also covers 0).

### Changed
- `versionCode` 2, `versionName` 1.0.1.

## 1.0.0 (versionCode 1) — 23/10/2026

First release: ML Kit document scanner, offline Latin + Devanagari OCR, searchable and
password-protected PDFs, merge/split/compress, signature, encrypted vault, Book mode.
