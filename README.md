# ReadHand

An Android app that shows a live camera preview and counts raised fingers on one
hand (0–5). A dash means no hand is detected; a fist is shown as 0.

## Use

Open the app, allow camera access, and hold your whole hand in view in good
lighting. The count updates automatically. Use **Flip camera** to switch between
the rear camera and the selfie camera.

CameraX provides the preview and latest-frame analysis. MediaPipe Hand Landmarker
runs entirely on the phone using the bundled model; no camera frames are uploaded
or saved, and no internet connection is needed at runtime. Finger reach relative
to bone length, direction, and distances in metric 3D landmarks determine which
fingers are extended, allowing natural curvature. A rolling median of up to five
observations within 180 ms reduces flicker without requiring identical consecutive
frames; missing hands clear the count after 250 ms.

Very bent fingers, occlusion, poor lighting, and edge-on hands can reduce accuracy.
This is a finger counter, not a sign-language interpreter.

## Build and test

Use the existing Android SDK and Gradle wrapper. Build with the Gradle task
`:app:assembleDebug`; run JVM tests with `:app:testDebugUnitTest`, and Android lint
with `:app:lintDebug`. Android 9 (API 28) or newer and a camera are required.
Real camera/inference behavior should be checked on a physical Android device.

## Model

The bundled `app/src/main/assets/hand_landmarker.task` is Google's MediaPipe Hand
Landmarker float16 model, version 1, downloaded from:

https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task

Documentation and model information:
https://developers.google.com/edge/mediapipe/solutions/vision/hand_landmarker