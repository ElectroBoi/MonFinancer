# MonFinancer

![App Icon](app/src/main/res/drawable/ic_launcher_foreground.png)

MonFinancer is an open-source Android expense tracker built with Jetpack Compose. It parses SMS bank alerts, reads receipts with on-device OCR, stores data locally with Room, and visualises spending via bar and pie charts.

It is based on [MyFinanceMate](https://github.com/Dave-1/MyFinanceMate) by Dave-1 (MIT License). The app name and package ID (`com.myfinancemate`) are still the original ones.

---

## Features

- **Secure app lock** – PIN or biometric authentication on launch and after background.
- **Automatic SMS parsing** for incoming transaction notifications.
- **Beautiful reports** – interactive bar chart for the last 7 days and expense distribution pie chart.
- **Dark / Light themes** with custom gradient splash screen.
- **Receipt scanning** – fill in a transaction from a camera or gallery photo, using ML Kit's bundled text recognizer. Recognition runs on the phone.
- **Local data** – transactions are stored on the phone. ML Kit is closed-source, adds the internet permission, and can send usage metrics to Google; receipt images and text are processed on the device.
- **Reminders** – set up payment reminders with recurrence.
- **Backup & Restore** – export and import your data.

---

## Installation

### Build from Source
1. Clone the repository:
   ```bash
   git clone https://github.com/ElectroBoi/MonFinancer.git
   cd MonFinancer
   ```
2. Open the project in Android Studio (Hedgehog or newer) and let Gradle sync.
3. Run the app on an emulator or device.

---

## Building a Release APK

```bash
./gradlew assembleRelease
```
The signed APK will be located at `app/build/outputs/apk/release/app-release.apk`.

---

## License

This project is licensed under the **MIT License** – see the [LICENSE](LICENSE) file for details.

---

## Contributing

Feel free to open issues or submit pull requests. Please keep contributions under a permissive open‑source license.
