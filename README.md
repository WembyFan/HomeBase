# Home Base

An Android app for day-to-day home admin: what's on today, money going out, food, and jobs around the house. Everything is stored on the phone.

## What it does
- **Today:** weather, bin day, what's due in the next two weeks, parcels on the way, quick links and notes, plus a short setup checklist on first use.
- **Money:** subscriptions, bills, renewals (car insurance, motor tax, NCT, TV licence…) and free trials, with monthly totals and reminders. Mark bills paid and they move on to the next date. Price rises are flagged for two months, trials get a "cancel today" reminder the day before they end, and "How to cancel" finds the cancel page.
- **Food:** a recipe box and a shopping list. Paste or share a recipe link and its ingredients, method, time and servings are saved; tick the ingredients you need to add them to the shopping list, which is sorted by supermarket aisle. Things you buy often show up as one-tap usuals, items swipe away, and the list can be shared to WhatsApp or anywhere else.
- **Home:** bins (weekly or alternating) with a reminder the evening before, plus regular jobs that reschedule when you tick them off. Skip or move a single bin collection around bank holidays, and skip a job without losing its rhythm.
- **Email:**
  - Reads new email notifications (sender, subject, preview) and suggests bills, subscriptions, renewals, trials and deliveries.
  - Optional Gmail inbox scan with a Google app password finds the ones you already have. It uses Gmail's own search (the Purchases category plus subject words), reads the order, invoice and delivery details some senders embed in their emails, works out billing cycles from the gaps between receipts, and skips one-off purchases and subscriptions that have stopped.
  - Settings › Gmail inbox scan › "What the scan checked" lists every email the scan looked at and what it decided.
- **Reminders:** a morning summary and a "bins out tonight" alert, plus a home-screen widget.

## Install
1. Copy `HomeBase.apk` to the phone and open it. Allow installs from that app if asked.
2. Open Home Base and allow notifications.
3. Settings › Weather: pick your town.
4. Settings › Email notifications › Give access. If the switch is greyed out ("Restricted setting"), go to phone Settings › Apps › Home Base › ⋮ › Allow restricted settings, then try again. Android does this for apps installed from a file.
5. Optional: Settings › Gmail inbox scan. Create an app password at https://myaccount.google.com/apppasswords (needs 2-Step Verification), enter it with your Gmail address and tap Save. Save checks the login straight away and shows "✓ Connected", and the app notifies you if Gmail later stops accepting the password. Then tap Scan now.
6. Optional: long-press your home screen › Widgets › Home Base.

## Privacy
- **Your data:** stays in the app's storage on the phone.
- **Gmail app password:** encrypted with a key in the phone's Keystore and never included in backups.
- **Network use:** the app only contacts Open-Meteo (to get the forecast for the town you chose) and Gmail (for the inbox scan).
- **Backup:** Settings › Backup saves everything except the app password to a file.

## Building
Needs JDK 17+ and the Android SDK.

```
./gradlew test assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`.

The unit tests cover:
- Dates, bins, chores and totals.
- The email classifier, embedded order and invoice details, and billing-cycle detection.
- An inbox scan against a local test IMAP server (GreenMail).

## Signing
Release builds are signed with the key in the `signing/` folder, which git ignores:
- `signing/homebase-release.jks`: the signing key (key name `homebase`).
- `signing/keystore.properties`: where the key is and its passwords (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`).

Without the folder the build still works, but the APK comes out unsigned and won't install.

Back the `signing` folder up somewhere safe, like OneDrive or a USB stick. Android only installs updates signed with the same key, so if it's lost you'd have to uninstall, which wipes the app's data unless you export a backup first. On a new PC, copy the folder into the repo and release builds are signed exactly as before. Bump `versionCode` and `versionName` in `app/build.gradle.kts` for each release.
