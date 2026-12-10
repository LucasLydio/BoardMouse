# BoardMouse

Turn an Android phone into a wireless trackpad for a Windows notebook on the same local network.

## Quick start (Windows + Android)

1. Download the **BoardMouse-Windows-x64** artifact from the latest successful GitHub Actions run.
2. Extract the ZIP and run `BoardMouse.Desktop.exe`. It is a self-contained Windows app; .NET and Python do not need to be installed.
3. If Windows Firewall asks, allow BoardMouse on **Private networks only**.
4. The desktop window displays the notebook's local IPv4 addresses and listens on TCP port **8765**.
5. Open BoardMouse on Android, tap the three-dot menu → Connection settings, and enter the notebook IP and port 8765.

The desktop app stays in the Windows notification area when minimized. Double-click its tray icon to reopen it.

## Build

- Android APK: `gradle -p android assembleDebug`
- Windows companion: `dotnet publish desktop/BoardMouse.Desktop.csproj -c Release -r win-x64 --self-contained true`

GitHub Actions builds both artifacts on pushes to `main` and manual workflow runs.

## Network and security

Both devices must be on a network that permits device-to-device communication. The Windows companion listens on all network adapters on TCP port 8765. Use only on a trusted private LAN, allow it through Windows Firewall on private networks only, and never expose port 8765 to the public internet. This prototype does not yet encrypt traffic or authenticate/pair clients.
