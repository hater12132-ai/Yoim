# Yoim v0.2.1 – In-process only + Log saver

Minecraft Bedrock in-process launcher skeleton.

## Buttons

- **Launch Minecraft Inside** – attempts real in-process load
- **Save Log** – dumps relevant logcat to a file (also copies to Downloads/YoimLogs/)
- **Install Minecraft** – opens Play Store if missing

## How to get crash logs

1. Press **Launch Minecraft Inside**
2. If it crashes, reopen Yoim
3. Press **Save Log**
4. Share the file from:
   - `Android/data/com.yoim.launcher/files/logs/`
   - or `Downloads/YoimLogs/`

## Build

Push → GitHub Actions → download **Yoim-debug** artifact.
