# MIDI Control 8 — Android USB MIDI prototype

This is a starter Android Studio project for an 8-channel nanoKONTROL-style MIDI surface.

## Included
- 8 channel strips
- 8 assignable-style knobs (default CC 16–23)
- 8 faders (default CC 0–7)
- Mute / Solo / Record buttons (default CC 40–63)
- USB MIDI device discovery and connection using Android's `android.media.midi` API
- MIDI real-time Start and Stop
- CC-based Record / Rewind / Forward transport commands

## Build
1. Install Android Studio (current stable) and Android SDK 35.
2. Open this folder in Android Studio.
3. Allow Gradle sync to finish.
4. Connect an Android phone that supports USB host/OTG.
5. Use a USB-C OTG adapter/hub to connect a class-compliant USB MIDI device.
6. Run the app.

## Important notes
- The connected USB MIDI device must expose an input port so it can receive MIDI from the phone.
- Android's MIDI service handles device access; the app opens the MIDI device and sends MIDI bytes to its input port.
- The default CC map is a starting point. DAWs and plugins often require their own MIDI learn/mapping.
- Record/Rewind/Forward are sent as CC 118/116/117 by default. These are not universal transport standards; map them in your DAW.
- This is source code, not a signed APK. Build it in Android Studio to install it on your phone.
- For a production release, add user-editable MIDI mapping, persistent device selection, reconnect handling, landscape layout, and device testing across Android versions.
