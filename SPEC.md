# HI1033 B.3 — living requirements

## AI working instructions

Read this spec first. Keep hardware I/O, computation, state and UI separate. Do not mark requirements passed without a student explanation and device checks. Do not write the student's reflection, personal LLM log or verification results. Show the code and trade-offs, and log changes at session end.

**Platform:** Android, Kotlin, Compose. **Option A:** external Movesense Bluetooth plus phone sensors. **Basic extension:** live plot visible after stop.

| ID | Requirement | Where to verify |
|---|---|---|
| W-01 | Choose phone sensor, start and stop | MainActivity, LabViewModel, PhoneSensors |
| W-02 | Compute acceleration-only EWMA and accelerometer+gyro fusion for both sources | ElevationFilter, MeasurementTest, slow/fast recordings |
| W-03 | Plot both estimates live and after stopping | Dashboard, Plot |
| W-04 | Export time and both angle estimates as CSV | csv, export |
| W-05 | Connect a Movesense, select it, record and export | Movesense, LabViewModel; physical sensor required |
| W-06 | Clear permission, timeout, malformed data and reconnection behavior | Movesense, Dashboard; validate with hardware |
| W-07 | Test and explain the app | Instrumented test source, README, oral map |
| W-08 | Submit one PDF with the student's reflection and Appendices A–D | Student supplies reflection, test outcomes and process log |

## AI disclosure

ChatGPT Dot was given the lab handout and asked to create an Android app with Q-number comments for the oral exam. It drafted the project, measurements, BLE, UI, tests and documentation. Verify the app yourself and document which parts you kept or changed in your own process log.

## Session log

- 2026-12-06: Initial requirements, Android/Movesense choice, implementation and question mapping. No physical measurement results recorded in this spec.

