**Vela for Samsung TV · 0.6.1-beta.1** adds update notifications and an optional Windows installer for GitHub releases. For Android TV and Google TV, use [Vela 3.0.13](https://github.com/LucasLG92/vela-tv/releases/tag/v3.0.13).

[![Vela settings showing online Samsung releases](https://raw.githubusercontent.com/LucasLG92/vela-tv/tizen-v0.6.1-beta.1/gallery/samsung-061-updates.webp)](https://github.com/LucasLG92/vela-tv/blob/tizen-v0.6.1-beta.1/tizen/README.md#github-updates)

### What's new

- Open Settings → System → Updates in Full or Lite for a daily check, a manual check and recent release notes.
- Get a quiet notification when a newer Samsung beta is available. The TV waits for playback to finish before checking automatically.
- Use the optional Windows helper to check GitHub at sign-in and every four hours, verify the Samsung widget and sign it on your PC.
- Offline TVs can retry on the next cycle. Check the last result or disable automatic installation from the Windows menu.

### First setup

Download **Vela-Samsung-0.6.1-beta.1.zip** and follow the [Windows and TV setup guide](https://github.com/LucasLG92/vela-tv/blob/tizen-v0.6.1-beta.1/tizen/README.md#github-updates). Use **Actualizar-Samsung.cmd** after setting up the Samsung certificate and TV tools. Previous versions require this one-time setup. The unsigned WGT needs local signing.

Automatic installation requires a signed-in Windows session, a TV in Developer Mode and both devices on the same network. Installation may interrupt Vela. TV notifications and Windows installation are separate settings. The helper never downloads or executes PC scripts from future releases.

**Beta** targeting Q80B and Tizen 6.5. The public download and browser interface have been tested. Signing and installation were simulated and still need validation on a physical Samsung TV.

**Español** · [Configurar las actualizaciones](https://github.com/LucasLG92/vela-tv/blob/tizen-v0.6.1-beta.1/tizen/LEEME.md#actualizaciones-desde-github). Descarga el ZIP, prepara el certificado de la TV y abre **Actualizar-Samsung.cmd** en Windows.
