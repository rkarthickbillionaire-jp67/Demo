# Folio for Android
Native Kotlin, Android 9+. No WebView or network permission. Copies are private to the app. Export your files before uninstalling. The app scans one connected folder for new URIs at startup, up to 1000 per scan, and flattens subfolders.
 
Run bash build.sh with JDK 17, GRADLE_HOME pointing to Gradle 8.11.1 and ANDROID_HOME with platform 35 and build tools 35.0.0. Uses the Kotlin compiler bundled with Gradle. The GitHub Actions workflow uploads build/Folio.apk. Fresh builds generate independent testing certificates. Keep a private stable signing key for production updates.

Office preview reads text and cached values from modern XML formats. Legacy Office formats, WOFF fonts, unsupported codecs and complex graphics may require Open with. Text preview is limited to one million characters. Media support depends on Android. PDF is rendered one page at a time.
