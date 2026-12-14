# StudentHelper — Offline Photo & Document Utility

StudentHelper is a standalone, 100% offline-first Android Photo, Document & Print Utility built with Kotlin, Jetpack Compose, Material 3, MVVM, Hilt, Room, DataStore, CameraX, Android Keystore, PDFBox, and the Android Print Framework.

## Retained Features

- **Photo & Document Editor**: 4-corner perspective crop, automatic boundary detection, straighten/rotate/flip, non-destructive photo adjustments & filters, on-device background editing & manual eraser/restore brush, text annotations, DPI & physical dimension editor (`mm`, `cm`, `in`, `px`; metadata-only DPI vs pixel resampling), KB/MB file-size optimizer, and JPEG/PNG/WebP/PDF export.
- **Passport Photo Print Studio**: Physical-millimetre print composition for `4×6 in` glossy, `5×7 in`, `A3`, `A4`, `A5`, `Letter`, `Legal`, and custom paper sizes; dynamic Auto Arrange, manual drag/snap/align/distribute, cutting guides, accurate Print Preview, exact-physical-size PDF export, and Android Print Framework printing.
- **Government ID Card Print Studio**: Exact ISO CR-80 (`85.6 × 54.0 mm`) Aadhaar & PAN front/back side-by-side or vertical arrangement on A4 or `4×6 in` glossy paper with cutting guides, exact-size PDF export, and 100% actual-size printing.
- **Document Scanner**: CameraX edge capture, perspective warp, filter modes, on-device OCR, and PDF/JPG export.
- **PDF Workstation**: Images-to-PDF, PDF-to-images, merge, split, extract, reorder, rotate, page numbering, and target-size PDF compression.
- **Quick Photo & Signature Compressor**: Batch resize, KB/MB optimization, and signature cleanup with offline presets.
- **Encrypted Local Document Vault, Print History & Settings**: Android Keystore AES-256-GCM local vault, local export/print history viewer, 14 language locales, Material You / dark mode theme, and default print DPI settings.

## Architecture

- Zero backend server dependency, zero remote API calls, zero cloud uploads, zero ads.
- Modules: `:app`, `:core:model`, `:core:common`, `:core:security`, `:core:datastore`, `:core:database`, `:core:ui`, `:core:data`, `:feature:onboarding`, `:feature:home`, `:feature:tools`, `:feature:profile`.

## Build & Test

```bash
./gradlew testDebugUnitTest :core:model:test :app:assembleDebug
```
