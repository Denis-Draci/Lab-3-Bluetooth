# Oral exam map

| Q | Where to look / what to explain |
|---|---|
| Q1 | Sensors → subscribe. The GATT write starts a request; data arrives asynchronously. |
| Q2 | Measurement → ImuPacket.decode. Little-endian time, acceleration block and gyro block. |
| Q3 | Measurement → Frame. Time and two XYZ vectors, no need for heart rate or battery. |
| Q4 | Sensors → notification, badFrame; Measurement → decode. Missing/truncated data cannot feed the filter. |
| Q5 | MainActivity → onScan; Sensors → subscribe/consume; LabViewModel → accept; Dashboard. |
| Q6 | LabViewModel → points, export. No response cache, session in memory, CSV only when saved. |
| Q7 | LabViewModel → current, points. |
| Q8 | Sensors → connect; LabViewModel → start. Old callbacks are dropped; old result keeps displaying until a new recording starts. |
| Q9 | LabViewModel → accept; MainActivity → collectAsState. |
| Q10 | MainActivity → onStop; LabViewModel → ui. Leaving stops recording; unsaved data isn't process-persistent. |
| Q11 | LabState.link; Dashboard. Explain searching, connecting and waiting for IMU data. |
| Q12 | Movesense.active; LabViewModel.accept. Main-thread callbacks, GATT identity and source checks. |
| Q13 | Sensors → timeout. Connect/first-data timeout and a later no-data timeout. |
| Q14 | Sensors → onConnectionStateChange vs notification. Transport and sensor-response errors are distinct. |
| Q15 | Sensors → onConnectionStateChange; LabViewModel → link handler. Clean up, retain samples. |
| Q16 | Sensors → connect, close. A new connection does not reuse parser state. |
| Q17 | LabState.error → Dashboard. |
| Q18 | Sensors → notification. Pick the hardest error case you actually tested. |
| Q19 | README; MainActivity, LabViewModel, Sensors and Measurement. |
| Q20 | LabViewModel → scan and connect. BLE is not tied to recomposition. |
| Q21 | Measurement → ElevationFilter. No Android APIs in the filter. |
| Q22 | MainActivity → CreateDocument. The View opens Android's file picker. |
| Q23 | SPEC → W-02/W-05. Trace each to its code and a test. |
| Q24 | Frame boundary and ViewModel source selection. Consider a third source vs a separate GPS stream. |
| Q25 | Measurement → update. Explain calibration, EWMA, gyro integration and correction. |
| Q26 | SPEC meta-instructions and one requirement. |
| Q27 | Your process log. Pick a suggestion you actually changed or rejected. |
| Q28 | MeasurementTest. Explain a test you ran on a phone or emulator. |
| Q29 | Your process log. Pick a prompt you really used. |
| Q30 | Your reflection. Opening question: what would you do differently next time? |

