<img src="docs/icon.png" width="72" alt="">

# Freecode Remote

Use the [freecode](https://www.npmjs.com/package/freecode-sh) coding CLI on your Windows PC from your Android phone: chat with your recent sessions, or drive a live PowerShell terminal.

This is an unofficial community project. It is not affiliated with or endorsed by the makers of freecode, and it does not include freecode itself.

![Windows bridge](docs/bridge.png)

<p>
  <img src="docs/app-pairing.png" width="260" alt="Pairing screen">
  <img src="docs/app-chat.png" width="260" alt="Chat screen">
  <img src="docs/app-menu.png" width="260" alt="Menu">
</p>

The phone screenshots are rendered from the app's previews with sample data.

Prebuilt files are on the [releases page](../../releases). The APK is a debug build and the EXE is unsigned, so Android and Windows will warn you.

## Security, read this first

Anyone who has the pairing token and can reach the bridge **can run any command on your PC** with your user's rights.

- The bridge only listens on `127.0.0.1` or a [Tailscale](https://tailscale.com) address. Never expose it to the public internet.
- Treat the QR code and token like a password.
- Do not run the bridge as administrator.
- Traffic is plain HTTP; Tailscale provides the encryption.

## Setup

1. On the PC (Windows 11 x64): install Node.js 22.18+, then `npm install -g freecode-sh` and `freecode login`. Chat also needs the freecode desktop app, whose engine it uses.
2. Install Tailscale on the PC and the phone and sign in to the same network.
3. Run `Freecode-Bridge.exe`, choose **Use Tailscale**, and scan the QR code with the Android app.

## Chat and terminal

- **Terminal** runs the freecode CLI in a real PowerShell session that keeps running when the phone disconnects. Closing the bridge ends it.
- **Chat, free models:** DeepSeek 4.1 Flash and Muse Ember 1.1 run on the freecode desktop engine (`%LOCALAPPDATA%\Programs\freecode`, override with `OPENCODE_ENGINE_PATH`). Replies are cut off after 90 seconds and actions that need approval are not granted.
- **Chat, your own accounts:** GPT models appear if the [Codex CLI](https://github.com/openai/codex) is installed and signed in (`CODEX_PATH` to override); Gemini and Claude models appear if the Antigravity CLI `agy` is installed and signed in (`AGY_PATH`). They run read-only (Codex read-only sandbox, `agy` plan mode), use your own quota, and time out after 3 minutes.
- The bridge keeps GPT, Gemini and Claude turns in `%USERPROFILE%\.freecode-remote\turns.json`, so they show on the phone but not in freecode on the PC. Switching to one of these models sends it the recent text of the chat for context. The free models do not see these turns.

## Build

Bridge (also needs Python 3 with Pillow and the .NET Framework 4.x compiler that ships with Windows):

```powershell
cd bridge
npm ci
npm test
python windows/build.py
```

Android app (JDK 21, Android SDK platform 37):

```powershell
cd android
.\gradlew.bat assembleDebug
```

## Settings

The bridge keeps `.env` (`HOST`, `PORT`, `BRIDGE_TOKEN`) and `projects.json` in `%LOCALAPPDATA%\Freecode Remote`. To revoke a paired phone, exit the bridge, delete the `BRIDGE_TOKEN` line and start it again.

## Trademarks

Model logos belong to their owners (DeepSeek, Meta, OpenAI, Google, Anthropic) and are used only to identify the models. This project is not affiliated with or endorsed by any of them, or by freecode.

## License

MIT. Node.js and npm dependencies bundled in the EXE keep their own licenses.
