# StudentHelper Privacy Policy

**Effective Date:** December 14, 2026  
**Developer:** Babulal Mandal  
**Support Contact:** madhukarbabulal5@gmail.com

---

## 1. Zero Data Collection & 100% Offline Design
StudentHelper is a standalone, offline-first Photo, Document, and Print Utility application. We do **not** operate backend servers, user accounts, advertising SDKs, analytics trackers, or cloud storage. Your photographs, signatures, Aadhaar/PAN scans, OCR text, and PDFs remain strictly on your device.

## 2. Permissions & How They Are Used
- **Camera (`android.permission.CAMERA`):** Used exclusively when you open the in-app camera scanner or photo capture flow via CameraX. Images are captured locally into private app cache and never streamed or uploaded.
- **System Photo / Document Picker (`OpenDocument`):** Grants temporary or scoped access solely to specific images or PDFs you manually select. Selected files are safely copied into app-private storage during editing while leaving originals untouched.
- **No Internet Permission in Play Store Releases:** Release builds explicitly strip `android.permission.INTERNET` (`tools:node="remove"`).

## 3. Encrypted Vault & No Cloud Backups
Documents saved inside the StudentHelper Vault are encrypted on-device using **Android Keystore AES-256-GCM** and indexed in a local Room database. Android Auto Backup (`android:allowBackup="false"`) and device-to-device transfers (`backup_rules.xml`, `data_extraction_rules.xml`) exclude the encrypted vault, Room database, and DataStore preferences so your files are never backed up to cloud servers.

## 4. On-Device Processing & Printing
- **On-Device Image & ML Kit Processing:** Boundary detection, cropping, resampling, DPI sizing, compression, background removal, face quality checks, and offline OCR (Latin & Devanagari) run locally on your device. Google Play Services may provision unbundled ML Kit model modules during Play Store install/updates.
- **Printing:** Output sheets are handed off only to the local Android Print Framework and the printer service you choose.

## 5. User Control, Deletion & Contact
You remain in full control of all local files:
- Export or share files only when you explicitly tap Share or Save.
- Rename or permanently delete any Vault document or Print History file inside the app at any time.
- Uninstalling StudentHelper removes all app-private data on your device.

For privacy questions or feedback, contact **Babulal Mandal** at **madhukarbabulal5@gmail.com**.
