# HI1033 Lab B.3 — Shoulder elevation

Android (Kotlin/Compose), Option A with a GSP-enabled Movesense. The basic extension is the live plot, which remains visible after recording. Nothing here proves that a sensor has been tested.

## Run and demo

1. Open the **labb bluetooth** directory in Android Studio and wait for Gradle sync. Run on a phone with an accelerometer and gyro.
2. Select **Phone** or **Movesense**. For the latter, wake a GSP-enabled Movesense from Makerspace, grant Nearby devices access, scan and select it. Wait for Connected.
3. Secure the device on the upper arm. Start with the arm hanging still to set zero. Raise to shoulder height and lower. Do separate slow (~10 s) and fast (~1 s) motions; export both for each sensor source. Compare both angle columns against elapsed time in Excel.
4. Run the provided instrumented tests from Android Studio or with `gradlew.bat connectedDebugAndroidTest`. Real BLE and mounting must be tested separately on hardware.

## File map

- **MainActivity.kt**: Compose screen, permission and file pickers, live and final chart.
- **LabViewModel.kt**: recording, observable UI status, source switching, bounded recording and CSV saving.
- **Sensors.kt**: Android sensors and Movesense BLE connection plus IMU6 subscription.
- **Measurement.kt**: timestamped frames, byte decoder, EWMA, complementary filter and CSV.
- **MeasurementTest.kt**: reproducible instrumented logic fixtures.
- **docs/ORAL_MAP.md**: Q1–Q30. Search for `// Q` in Kotlin.

The old result stays visible until a new recording begins. A CSV is retained only after export. This is a relative tilt estimate, not protection against trunk movement, mounting slip or large non-gravitational acceleration. Views do not run Bluetooth or filtering. No account, GPS or background recording is used.

Required course submission: your single PDF with your reflection and Appendices A–D. Fill in your own process log, actual test results and reflection. See the [course handout](https://canvas.kth.se/courses/65590/files/11211741?wrap=1), [Movesense GATT protocol](https://www.movesense.com/docs/esw/gatt_sensordata_protocol/) and [IMU API](https://www.movesense.com/docs/esw/api_reference/#measimu).

