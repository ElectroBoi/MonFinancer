# MonFinancer

A personal accountant for Android that works entirely on the phone. It reads receipts and bank alerts, pairs them up, and plans ahead with ordinary statistics and small models. There is no language model and no server.

## What it does

- **Scan receipts.** Reads the shop, date, total and card from a photo, checks that the numbers add up, and lets you correct them.
- **Read bank alerts.** Turns payment notifications into transactions. It is off until you turn it on, reads only the apps you choose, and does not keep the alert text.
- **Match the two.** Each receipt is paired with one bank payment. Sure matches are linked automatically, doubtful ones wait for you, and a purchase is counted once.
- **Plan.** Safe-to-spend until payday, monthly budgets, repeating bills, a balance forecast of up to 180 days, unusual-week warnings and savings goals.

Amounts are in rupiah. Receipts and alerts are understood in Indonesian and English.

## How it works

| Part | Method | Code |
|---|---|---|
| Receipt text | ML Kit text recognition, model included in the app | `ReceiptReader` |
| Receipt fields | Label and position rules, arithmetic check | `ReceiptParser` |
| Bank alerts | Text rules | `NotificationParser` |
| Categories | Naive Bayes on words and letter triples, learns from corrections | `CategoryClassifier` |
| Matching | Amount 45%, time 25%, name 20%, card 10%; Hungarian assignment | `ReceiptMatcher` |
| Repeating payments | Median gap and its spread | `RecurringDetector` |
| Forecast | Holt-Winters with a weekly pattern, or a plain average when that predicts better; simulated range | `SpendForecaster` |
| Unusual weeks | Robust z-score (median and MAD) | `Planner` |

The calculations are in `core`, a plain Kotlin module with no Android code. The app itself is in `app`.

## Design

The interface is based on [Rally](https://github.com/android/codelab-android-compose/tree/main/NavigationCodelab), Google's open-source design for a personal finance app, adapted to Material 3 and to this app's screens. Like Rally, it is always dark. Sources and licences are in [`licenses`](licenses).

## Privacy

The app has no internet permission. ML Kit's library requests it, and the manifest removes it. Data is left out of Android backups. ML Kit is closed-source software from Google.

## Build

Needs JDK 17 or newer and the Android SDK (platform 35).

```
./gradlew :core:test :app:testDebugUnitTest   # tests
./gradlew :app:assembleDebug                  # app/build/outputs/apk/debug/app-debug.apk
```

Every push to `main` also builds a debug APK, under Actions > Build and test > Artifacts. Each of those builds is signed with a new key, so uninstall the old one first. That deletes its data; export a CSV if you need it.

Debug builds have a "load sample data" button at the bottom of Settings.
