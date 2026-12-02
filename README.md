# SRG TO CSV PRO – UNIVERSAL

An installable Progressive Web App (PWA) for converting SRG mapping files into `fields_map.csv` and `methods_map.csv`.

## Offline use
1. Open the published HTTPS app once while connected to the internet.
2. Install it from the browser menu (or the **Install app** button when offered).
3. After the first successful load and service-worker cache installation, the app shell opens offline.
4. SRG parsing and CSV generation run locally in the browser. Selected files are not uploaded.
5. The first install/cache setup requires an internet connection.

## Features
- English, Arabic (RTL), and French interface
- Multiple `.srg` / `.txt` files per batch
- Local browser processing; no file upload
- Progress, row counts, error reporting, CSV downloads
- Versioned service-worker cache for offline launch

## Run locally
Serve this folder over HTTP (service workers require HTTPS or localhost), for example: `python -m http.server 8000`, then open `http://localhost:8000`.

## Conversion compatibility
- `CL:` and `PK:` entries are skipped
- `FD:` creates `srg field name, deobfuscated field name, deobfuscated class`
- `MD:` creates method mappings and preserves the original `func_` duplicate grouping behavior

## Deployment
GitHub Actions deploys the repository root to GitHub Pages on pushes to `main`. Enable **Settings → Pages → Build and deployment → GitHub Actions** if it is not already enabled.

This repository contains the browser/PWA version, not a native Android APK. Install it from the published HTTPS page using the browser's **Install app** / **Add to Home screen** option.
