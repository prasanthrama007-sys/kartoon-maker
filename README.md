# Kartoon Maker

A 2D cartoon animation studio for Android, written in Kotlin with Jetpack Compose.
Pose rigged characters with your finger, keyframe their movement, add voices with
automatic lip-sync, move the camera, and export an MP4.

All characters, props, backgrounds and the icon are original artwork drawn in code.

## Features
- **Cut-out image puppets** – every body part, eye set and mouth shape is a bitmap image pinned to an
  11-bone skeleton and rotated at the joints. Drag orange handles (hands/feet, inverse kinematics),
  blue handles (elbows, knees, chest, head) or the green hip handle.
- **Frame-by-frame timeline** – a row for the camera, every character/prop and every audio clip, with one
  cell per frame. Tap a cell to go to that frame, pose it, and the app tweens between posed frames
  (ease / linear / hold). Step one frame at a time, drag posed frames to retime, insert/delete frames,
  copy/paste frames, pose presets and an auto-walk cycle.
- **Faces** – 7 eye and 8 mouth shapes, automatic blinking.
- **Scenes** – 8 built-in backgrounds, plain colour, green screen or your own photo; 14 props
  including speech bubbles and sign boards; layers, flip, scale, rotate.
- **Camera** – pan and pinch-zoom, keyframed.
- **Audio** – import any audio file or record from the mic; waveforms on the timeline;
  drag clips to position them; per-clip volume.
- **Lip-sync** – one tap turns a voice clip into mouth keys for a character.
- **Export** – 720p or 1080p H.264/AAC MP4 saved to `Movies/KartoonMaker`, with play and share.
- Projects auto-save with thumbnails; undo/redo.

## Getting the APK
**Direct download:** https://github.com/prasanthrama007-sys/kartoon-maker/releases/latest/download/KartoonMaker.apk

Every push to `main` builds the app with GitHub Actions and publishes it under **Releases**.
Open the link on your phone and install `KartoonMaker.apk` (you may need to allow "Install unknown apps").

The release APK is signed with the debug key so it installs directly. Before publishing on the
Play Store, create your own keystore and update `signingConfig` in `app/build.gradle.kts`.

## Building locally
Open the folder in Android Studio (Ladybug or newer) and run, or:

```
./gradlew assembleDebug
```

Requires JDK 17. Min Android 7.0 (API 24).
