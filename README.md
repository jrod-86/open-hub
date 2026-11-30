# Open Hub — Animated Stickers & Android Personalization Store

Lightweight (~5 MB) standalone Android companion store for **Open Hub** animated sticker packs, live wallpapers, and themes — backed live by the exact same `jrod-86/open-keyboard` (`stickers` branch) `catalog.json` used by **Open Keyboard**.

## Features
- **Live Shared Catalog:** Reads `https://raw.githubusercontent.com/jrod-86/open-keyboard/stickers/catalog.json` — every new pack published once updates both **Open Keyboard** and **Open Hub** immediately.
- **1-Tap Native WhatsApp Export:** Splits packs cleanly into even **25-sticker parts** (`4 × 25` for 100-packs, `2 × 25` for 50-packs) with unique per-part tray icons via `WhatsAppStickerProvider`.
- **1-Tap Native Telegram Links:** Opens every pack directly in Telegram (`@Ohub_stickers_bot`).
- **Generous Free Tier + Open Hub Pro:** First 500 stickers (Packs 1–5) + 50% of every new drop Free forever; optional **Open Hub Pro** subscription (`open_hub_pro`: **\$14.99/yr with 28-day free trial** or **\$2.99/mo**) via Google Play Billing.
- **Wallpapers Tab:** Ready for Live Animated & 4K Wallpapers as soon as `"wallpapers"` entries are added to `catalog.json`.
