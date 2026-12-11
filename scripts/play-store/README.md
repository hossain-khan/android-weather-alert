# Play Store & README Asset Generator

Reproducible pipeline to generate Google Play Store marketing screenshots (`1080×1920` phone, `1920×1200` 10-inch tablet), Feature Graphic (`1024×500`), and GitHub README Hero Banners (`1800×600` dark & light).

## Prerequisites
- Python 3.9+
- Pillow (`pip3 install pillow`)
- Google Chrome or Chromium (`CHROME_BIN` env override supported)

## Usage
```bash
python3 scripts/play-store/generate_listing_assets.py \
  --config scripts/play-store/config.v2.19.json
```

## Outputs
- `resources/google-play/generated/v2.19/phone/01..06_*.png` (upload in exact order)
- `resources/google-play/generated/v2.19/tablet/01..05_*.png` (upload to both 7-inch and 10-inch tablet slots)
- `resources/google-play/generated/v2.19/feature-graphic.png` (`1024×500`)
- `resources/google-play/generated/v2.19/preview-grid.png` (local QA only — do not upload)
- `resources/banner-art/readme-banner-dark.png` & `readme-banner-light.png` (`1800×600`)
