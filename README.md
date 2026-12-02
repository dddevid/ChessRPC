# Chess Discord RPC

Shows your live chess activity on Discord Rich Presence for Lichess, Chess.com, Chesstempo, and PyChess, both from your PC browser and the official Android apps.

## What it shows

- **In game**: time control (Bullet, Blitz, Rapid, Classical, Daily), opponent, piece color, and live material balance (`Winning (+1)`, `Losing (-3)`, `Equal (0)`).
- **Spectating**: detects when you are watching another game (Lichess TV or `/watch` on Chess.com).
- **Puzzles, Puzzle Rush, Analysis, and Study**: shows your current activity, score/rating, or board material.

Both the UI and Discord presence messages support English and Italian.

## PC (Windows)

### 1. Local bridge

Download the `ChessRPC-PC` package from **Releases** and run `ChessRPC-Setup.exe` (or `Install-ChessRPC.bat`).

The installer copies the bridge to `%LOCALAPPDATA%\ChessRPC\`, registers it to start with Windows, and launches it on `http://127.0.0.1:48291`. If Node.js is missing, it attempts to install it via `winget`. Logs are written to `%LOCALAPPDATA%\ChessRPC\chess-rpc.log`.

To uninstall, run `Uninstall-ChessRPC.bat` or `ChessRPC-Setup.exe --uninstall`.

### 2. Browser extension

**Chrome, Edge, Brave, Opera (manual install)**
1. Download and extract the repository (or the Chrome `.zip` from **Releases**).
2. Open `chrome://extensions` and enable **Developer mode**.
3. Click **Load unpacked** and select the `extension/` folder (or the extracted folder).

**Firefox (from Releases)**
1. Download `chess-discord-rpc-firefox-1.0.2.xpi` from the **Releases** page.
2. Temporary install: open `about:debugging#/runtime/this-firefox`, click **Load Temporary Add-on**, and select the downloaded `.xpi` file.
3. On Firefox Developer Edition or Nightly, you can install the `.xpi` permanently by setting `xpinstall.signatures.required = false` in `about:config`.

## Android (standalone, no PC required)

The Android app runs directly on your phone and detects the official **Chess.com** and **Lichess** apps.

1. Download `ChessRPC-Android.apk` from **Releases** and install it on your phone (or via `adb install -r ChessRPC-Android.apk`).
2. Open **ChessRPC** and follow the onboarding: connect your Discord account in one tap, then allow Notifications and Accessibility.
3. On Android 13+, if Accessibility is blocked by *Restricted setting*, use the built-in guide to unlock it from App Info.

Optional: you can add your Lichess username in Settings to pull exact opponent, rating, and time control from the public Lichess API.

## Configuration (`config.json`)

```json
{
  "clientId": "1577430814134894652",
  "port": 48291,
  "staleTimeoutMs": 20000,
  "language": "it",
  "showButtons": true
}
```

## Development and builds

```powershell
# Run formatter tests
npm test

# Start the local bridge manually
npm start

# Build Windows installer
cargo build --release --manifest-path setup\Cargo.toml

# Build Android APK
gradle -p android assembleDebug
```

## Author

Created by **devid** (v1.0.2).
