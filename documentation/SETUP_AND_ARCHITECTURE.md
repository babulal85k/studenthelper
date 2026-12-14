# ExamSaathi Setup & Architecture Guide

## Verified Local Toolchain
- AGP: `9.5.3`
- Gradle: `9.6.0`
- Kotlin: `2.4.10`
- KSP: `2.3.15`
- Hilt: `2.61`
- Room: `2.8.5`
- Android SDK: `compileSdk = 37`, `targetSdk = 37`, `minSdk = 24`

## Core Architectural Rules
1. **No Mandatory Login for Public Info & Local Tools:** Browsing public verified recruitments, notices, Photo/Signature Studio, Document Scanner, and PDF Workstation work without an account.
2. **Local-First Private Document Vault:** Encrypted locally using Android Keystore (`AES/GCM/NoPadding`). Never auto-uploaded to cloud storage or sent to analytics/ads.
3. **Human Verification Gate:** All recruitment data enters via `DRAFT -> EXTRACTED -> PENDING_REVIEW -> VERIFIED -> PUBLISHED` in PostgreSQL before appearing as officially verified.
4. **Deterministic Eligibility Engine:** Rule-based calculation with exact cutoff dates, category relaxations, and official notice citations — never AI-guessed.
5. **Ad-Free Document Tools:** No advertisements are shown during photo editing, scanning, PDF processing, or file export.
