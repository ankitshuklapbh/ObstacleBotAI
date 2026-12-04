# OBSTACLE BOT AI — Android source project

## What is included
- Native Android app source (Kotlin + Jetpack Compose)
- ESP32 HTTP API integration using the existing endpoints:
  `/distance`, `/cmd`, `/mode`, `/speed`, `/buzzer`, `/vision`
- Android speech recognition for Forward/Backward/Left/Right/Stop/Auto/Manual
- Android text-to-speech announcements
- Optional CameraX + ML Kit object detection preview
- Dark futuristic dashboard

## Before running
1. Install Android Studio (current stable) with Android SDK 35 and JDK 17.
2. Open this folder as an existing Gradle project.
3. Let Gradle sync and download dependencies (internet required).
4. Build > Build Bundle(s) / APK(s) > Build APK(s).

The APK output is normally:
`app/build/outputs/apk/debug/app-debug.apk`

## Phone setup
1. Power the ESP32 and connect the phone manually to Wi-Fi `Obstacle_Bot`.
2. Password: `12345678`.
3. If Android says "No internet", choose to stay connected.
4. Open the app. The ESP32 address is set to `http://192.168.4.1`.
5. Grant Camera and Microphone permissions when requested.

## ESP32 firmware requirements
The ESP32 firmware must expose these routes:
- GET `/distance` -> `distance,buzzerState`
- GET `/cmd?c=F|B|L|R|S|SERVO_LEFT|SERVO_CENTER|SERVO_RIGHT`
- GET `/mode?m=auto|manual`
- GET `/speed?val=100..255`
- GET `/buzzer?on=0|1`
- GET `/vision?detected=0|1&class=object`

The firmware shared earlier in this project already has these route names. Use its matching firmware version and verify the route handlers before connecting motors.

## Safety and limitations
- Test with wheels lifted off the floor first. Keep an adult/supervisor present for hardware testing.
- The app does not automatically join Wi-Fi; Android requires the user to connect to the ESP32 access point in system Wi-Fi settings.
- Android speech recognition may use Google's speech service and may need internet depending on device configuration.
- ML Kit's default detector classifies objects into broad categories; it is not the same as COCO-SSD's detailed labels.
- Camera AI is supplementary only. Ultrasonic distance sensing and a physical emergency stop should remain the primary safety measures.
- The earlier ESP32 sketch's `/vision` route treats a camera detection as an obstacle. Tune its detection logic and test in a clear, supervised area before enabling autonomous movement.
- This source project is provided for Android Studio. A compiled APK is not included because an Android SDK/build environment is not available in this workspace.

## Build APK with GitHub Actions
1. Push the complete project to the repository's `main` branch.
2. Open the repository's **Actions** tab.
3. Select **Build ObstacleBotAI APK** and choose **Run workflow**, or wait for the push-triggered build.
4. Open the completed workflow run and download the `ObstacleBotAI-debug-apk` artifact.
5. Extract the downloaded artifact ZIP to get `app-debug.apk`.

The workflow uses Java 17 and Gradle 8.9 to build the debug APK.
