# Hisaab — offline expense tracker (Android)

Reads bank SMS and banking-app notifications, parses transactions on-device,
and stores them in an SQLCipher-encrypted database. The app has **no INTERNET
permission**, so nothing can leave the phone.

## Get the APK
**Option A, GitHub Actions (no setup):** push this folder to a GitHub repo.
The "Build APK" workflow runs automatically. Open the run under the
**Actions** tab and download `hisaab-debug-apk`.

**Option B, Android Studio:** open the folder, let Gradle sync, then Run, or
use Build > Build APK(s).

## Testing on a phone
1. Install the APK. On Android 13+, sideloaded apps get "restricted settings".
   If notification access or SMS is greyed out, go to App info > ⋮ menu >
   **Allow restricted settings**, then try again.
2. Grant notification access and SMS from the setup cards.
3. Tap **Scan SMS inbox** to import the last 90 days.
4. Each new sender or app shows up as a **New source** card. Tap Track once
   per bank, and future transactions from it are confirmed automatically.
5. Use **Add / test** to paste any bank message and check how it parses.

## Structure
- `parse/Parser.kt`: regex parser for amount, debit/credit, merchant, last 4 digits and category
- `ingest/`: SMS receiver, notification listener, dedupe (SMS + push within 3 min = one txn)
- `data/`: Room + SQLCipher, with the DB key wrapped by Android Keystore
- `ui/`: Jetpack Compose screens
