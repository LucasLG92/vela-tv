# Your HDMI devices, inside Vela

Inputs shares Vela's sidebar, header, graphite palette and remote navigation. Choose **Device cards**, **Preview window** or **Cinema backdrop** in **Settings → Appearance → HDMI layout**. The window places the signal beside a vertical list. The cinema view places the port selector over the image. Both preview only the highlighted connection, muted, when the TV shares its HDMI signal with apps. Press **OK** to open the input even when its preview is unavailable.

- **OK:** open the input through Android.
- **Hold OK:** rename or hide the port, choose a device model, or restore automatic identification.
- **Left from the first input:** return to the sidebar.

## HDMI names and visibility

Hold OK on a port to rename or hide it for the current profile. A name such as **Living room console** stays with that port when the connected device changes or goes into standby. Choose **Automatic** in the rename dialog to use the normal label again. Connection status and preview still come from the television.

Use **Settings → Appearance → HDMI layout → Manage HDMI inputs** to select visible ports. If all ports are hidden, **Manage HDMI inputs** also appears directly in Inputs. **Show all inputs** restores hidden ports, including ones Android is not currently reporting. These choices are stored on this TV.

## Removable storage

With a USB drive or SD card mounted by Android, **Removable storage** appears in Inputs. Press OK to open it. If several drives are connected, choose one by name. Depending on the TV, Android can open the drive in a file manager, offer a file picker, or open a file manager at its start screen. Removing a drive updates the control. Vela requests no general storage permission.

## What detection means

Vela reads ports, labels and logical HDMI-CEC inputs published by `TvInputManager`. It groups a device with its physical port and listens for system changes while the screen is visible. It does not scan the network or identify devices by IP address.

A model name and icon appear only when Android reports an active connection. Without a custom name, disconnected, standby and unidentified inputs use their HDMI port number. A connected port can also show a custom label supplied by the TV. A saved manual profile never turns an inactive port into a connected console.

Explicit labels cover Nintendo Switch/OLED/2, Wii/Wii U, GameCube, N64, NES/SNES; PlayStation/PS1–PS5; Xbox/360/One/Series families; Sega; Steam Deck and gaming PCs; PC/Mac; Apple TV, Fire TV, Chromecast, Google TV, Shield, Roku, Android TV; Blu-ray/DVD, set-top boxes, AV receivers and soundbars. Other connections remain generic HDMI devices.

Detection depends on the name shared by the television. An adapter for an older console may not identify the console behind it; choose a manual profile when needed. Vela cannot reliably distinguish every model or confirm more than the state Android publishes.

## Icons, without a photo library

Original brand outlines are converted to Android vectors and shown over their brand colours. The surrounding interface stays graphite. Variants are distinguished by name; related models can share their family symbol. Generic types use connection icons.

This screen adds no product photos, image loader or permanent animation. It releases icons and HDMI listeners on exit. Input switching and manufacturer controls still use Android's native interface.

[Icon sources and notices](../app/assets/licenses/device-icons.txt) · [Privacy](PRIVACY.md)
