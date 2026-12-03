# Ultron

Personal voice assistant for Android, powered by Google Gemini, with wake-phrase listening and phone control.

## Get the app on your phone

1. Push this project to GitHub (branch `main`).
2. Open the repo's **Actions** tab and wait for **Build Ultron APK** to finish (about 5-10 minutes the first time).
3. On your phone, open the repo's **Releases** page and tap **Ultron.apk** under *Ultron (latest build)*.
4. Open the downloaded file. If Android asks, allow "Install unknown apps" for your browser.
5. Open **Ultron** from your app drawer, go to **Settings**, and paste your Gemini API key
   (get one free at https://aistudio.google.com/apikey).

Every push to `main` rebuilds the APK. Updates install over the old version and keep your data,
because all builds are signed with the same key.

## Build locally

Needs Android Studio (or JDK 17+ and the Android SDK):

    ./gradlew assembleDebug

The APK lands in `app/build/outputs/apk/debug/`.

## Notes

- Your API key is typed into the app and stored encrypted on the phone. It is never part of the repo.
- `debug.keystore` is committed on purpose so every build has the same signature.
  It is a throwaway debug key, not for Play Store releases.
