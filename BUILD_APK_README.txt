Staff Attendance, Mal Municipality — Native Android APK Build Guide
==================================================================

1. Create a free Firebase Spark project (https://console.firebase.google.com).
2. Enable Email/Password Authentication and Cloud Firestore.
3. Deploy firestore.rules from this project root to Cloud Firestore.
4. Register Android app package "com.wb.attendance" (and "com.wb.attendance.debug" for debug builds)
   and place the downloaded google-services.json inside app/google-services.json.

Option A — Cloud Build via GitHub Actions (Configured in .github/workflows/build-apk.yml):
  - Gradle Wrapper: 8.9 · JDK 17 · Branch: main
  - Add GOOGLE_SERVICES_JSON in GitHub Repo > Settings > Secrets and variables > Actions.
  - Push to GitHub and download WBAttendanceShield-apk from the Actions workflow run.

Option B — Build in Android Studio:
  - Open this unzipped folder in Android Studio.
  - Click Build > Build Bundle(s) / APK(s) > Build APK(s), or run the Gradle task :app:copyDebugApk.

Option C — Build in Command Line (with Gradle 8.9 & JDK 17):
  - Run: gradle :app:copyDebugApk
  - To generate gradlew locally: gradle wrapper --gradle-version 8.9
