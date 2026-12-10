# BoardMouse

Turn an Android phone into a Wi-Fi trackpad for a computer on the same local network.

## Status

Initial source scaffold. The Android client and desktop receiver communicate over a local TCP connection. Use only on a trusted private network.

## Desktop receiver

Requires Python 3.10+ and `pynput`:

```bash
python -m pip install -r receiver/requirements.txt
python receiver/boardmouse_server.py --host 0.0.0.0 --port 8765
```

Allow TCP port 8765 through your computer firewall on private networks only. The receiver prints LAN addresses; enter one in the Android app.

## Build APK

Open `android/` in Android Studio, or run `gradle -p android assembleDebug`. The APK is generated at `android/app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions builds a debug APK on pushes to `main`; download it from the workflow run's Artifacts section.

## Security note

This initial version does not encrypt traffic or authenticate clients. Do not expose the receiver port to the public internet. Use only on a trusted LAN.
