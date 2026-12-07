# Memolume

**A beautiful, writing-first client for Memos.**

Memolume is an independent, open-source Android client for self-hosted [Memos](https://github.com/usememos/memos), built with Kotlin and Jetpack Compose.

Connect to a self-hosted Memos server over HTTPS with a personal access token. The app remembers the connection on this device and shows your notes in a timeline with pull-to-refresh and pagination. Write memos with local drafts, private or public visibility, files, inline images, audio, drawings, related memos, and locations. Existing memos can be edited or deleted from the timeline. Tested API baseline: Memos 26.11.2.

## Build

Open the project in Android Studio with Android SDK 36 installed. With JDK 17 or newer and the SDK configured, build a debug APK from the repository root:

```sh
./gradlew assembleDebug
```

Run the `app` module on an Android 8.0 (API 26) or newer device or emulator.

## License

[MIT](LICENSE)
