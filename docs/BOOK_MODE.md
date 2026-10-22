# Book mode — specification (owner, via coordinator, 2026-10-23)

Goal: scan whole books into one PDF book ("make books pdf by scanning pages").
Build after v1 is committed; commit in steps; same rules (no push, phone lock, never touch app.dhaal*).

## Licences and copyright

- Ship **no AGPL** (no iText, no MuPDF) and no "academic only" / non-commercial model weights.
  Check each model's **weights** licence separately from its code licence.
- List every open-source licence in an in-app **Licences** screen.
- Copyright note in the app: scanning books you own for personal use is the user's
  responsibility. Only normal export/share — no upload targets, catalogues or piracy-site integrations.

## MUST

- Spread detection + split with a draggable spine line.
- Curve flattening (dewarp).
- Auto-capture on page turn + steadiness, with a big counter, beep + vibration.
- Review grid: re-shoot, insert, delete, drag to reorder, rotate.
- Auto-crop + deskew.
- Colour / grey / B&W per page or whole book.
- OCR → searchable PDF.
- Per-page files on disk; PDF assembled at the end.
- Compression so a 300-page book stays ~20–45 MB.

## SHOULD

- Normalised margins and one page size.
- Set cover.
- "Chapter starts here" (name) → PDF bookmarks.
- Title/author metadata.
- Despeckle.
- Right-to-left order.
- Red flags on suspicious pages (blurred, skewed, size differs).
- Finger guard warning.

## NICE (if time)

- Finger removal in margins, auto TOC from headings, PDF/A-2b, EPUB from OCR text.

## Tech

- **Camera:** CameraX Preview + ImageCapture (12 MP, not 50) + ImageAnalysis ~640 px.
  - Steady = frame difference over 300–500 ms below threshold + gyroscope.
  - Page change = large difference over the spine area, then settle, then perceptual hash differs
    from the last page.
  - Tap-to-focus, torch, exposure lock after the first page.
- ML Kit GmsDocumentScanning stays for single documents only (it can't drive this loop).
- **OpenCV 4.x Android** (Apache-2.0, Maven Central `org.opencv:opencv`): page outline
  (edges+contours), spine (darkest/emptiest vertical band near centre), deskew (projection profile
  ±5°), content box, lighting flatten (divide by large-blur background), Sauvola B/W (integral
  images in core OpenCV), despeckle (median + drop small components).
- **Dewarp:** UVDoc (MIT code — VERIFY the weights licence; PaddleOCR 3.x ships it as the
  Apache-2.0 "text image unwarping" module with ONNX) via ONNX Runtime Mobile (MIT) or LiteRT,
  ~30 MB, downloaded on demand with the size shown (one-time; offline afterwards). Apply its coarse
  grid to the full-res photo with OpenCV remap; keep the original and offer "undo flattening".
  If the weights licence is not clearly permissive, fall back to a native port of page-dewarp's idea
  (MIT, text-line cubic sheet) or ship without dewarp and say so.
- **Finger guard:** MediaPipe Hand Landmarker (Apache-2.0 — verify the model card), only as a
  capture warning.
- **OCR:** ML Kit v2 Latin + Devanagari; Punjabi (Gurmukhi) via Tesseract4Android (Apache-2.0) with
  tessdata_fast `pan` (Apache-2.0) downloaded on demand. Store per-page words+boxes as JSON; show a
  confidence score for Gurmukhi.
- **PDF:** PdfBox-Android (Apache-2.0): JPEGFactory (embed JPEG as-is), CCITTFactory G4 for B/W
  pages (check the encode path on Android), invisible text layer (render mode NEITHER) per word box
  with a Noto subset font (no shaping needed for invisible text; correct Unicode), outline from
  chapter markers, XMP metadata, `MemoryUsageSetting.setupTempFileOnly()`.
  Do NOT use JBIG2 symbol matching (Xerox digit-swap bug); lossless only, or skip JBIG2.

## Pipeline

capture writes `book/<id>/raw/p0001.jpg` + thumbnail + Room row → WorkManager job per page, one
at a time: split → dewarp → crop/deskew → enhance → OCR, writing `page.jpg` or `page.g4` +
`ocr.json`, each step re-runnable, at most 2 full bitmaps in memory (inSampleSize, recycle) → a
separate assemble job streams pages into PdfBox.

Targets: grey/colour 200–300 dpi JPEG q60–75 (~80–150 KB/page), B/W G4 ~30–60 KB/page.
Process in bursts to avoid heat throttling.

## UX

book setup (title, language, layout single/spread, colour mode) → auto-capture screen (big
counter, steady hint, finger warning, manual shutter too) → review grid with red badges → export
PDF (optional PDF/A), JPG zip or EPUB via the Android share sheet.

## Testing

Test on the phone with generated printed test pages (including a two-page spread image with a
simulated curve) pushed to the gallery. The live camera loop cannot be tested against a real book
from here: verify the capture screen runs, the steadiness/page-change detector logs sensible values,
and the manual shutter works; say clearly what could not be tested without a real book.
