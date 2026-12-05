# HMS desktop application

The Electron desktop app opens the deployed HMS website in a dedicated window. Sign in with your existing HMS email and password. The app requires a connection to the HMS server and uses that server's hospital records.

[Download the prebuilt desktop packages from GitHub Releases](https://github.com/gpranav0/HMS/releases/latest). Extract the archive before launching it. The paths below apply when building from source.

## Windows executable

Double-click `standalone/electron/dist/Hospital Management/Hospital Management.exe`. Keep the whole **Hospital Management** folder together when copying it. The folder includes the Electron runtime.

To build it, install Node.js 22.12 or newer and run these commands in PowerShell from the repository root.

```powershell
cd standalone/electron
npm.cmd ci
npm.cmd run package:win
```

The `hospital-management-windows-x64.zip` archive contains the complete Windows folder. To recreate the ZIP after building, run this from `standalone/electron`.

```powershell
tar.exe -a -cf dist/hospital-management-windows-x64.zip -C dist "Hospital Management"
```

## macOS and Linux archives

Find the archives in `standalone/electron/dist`.

| System | Archive | Launch after extracting |
| --- | --- | --- |
| Mac with Apple silicon | `hospital-management-mac-arm64.tar.gz` | Open **Hospital Management.app**. |
| Mac with an Intel processor | `hospital-management-mac-x64.tar.gz` | Open **Hospital Management.app**. |
| Linux on Intel or AMD | `hospital-management-linux-x64.tar.gz` | Run `./hospital-management-desktop` from the extracted folder. |
| Linux on ARM64 | `hospital-management-linux-arm64.tar.gz` | Run `./hospital-management-desktop` from the extracted folder. |

The macOS archives are ad-hoc signed for testing. Public macOS distribution requires Developer ID signing and Apple notarization. The Linux builds require the system libraries provided by a desktop environment.

To rebuild, run `npm ci` in `standalone/electron` on Linux, WSL, or macOS, then run `npm run package:linux` or `npm run package:mac`. Append `-- x64` or `-- arm64` to build one architecture. For ad-hoc signing on Linux or WSL, set `RCODESIGN` to the path of the `rcodesign` executable before packaging.

## Run from source

After installing dependencies as above, run `npm.cmd start` from `standalone/electron`.

The app connects to [the deployed HMS service](https://hms-hospital-management.onrender.com/) by default. To use the local Docker stack, start the stack and set the URL in the same PowerShell session before launching the desktop app.

```powershell
$env:HMS_WEB_URL = 'http://127.0.0.1:8080'
npm.cmd start
```

Use the host port configured for your stack. The packaged executable also reads `HMS_WEB_URL` when launched from that session.
