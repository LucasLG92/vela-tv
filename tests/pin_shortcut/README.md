# Test a publisher's Android TV folder shortcut

Run from the repository root on Linux or macOS with Python 3, JDK 17+ on PATH, ANDROID_HOME, Android SDK platform 36, Build Tools and Platform Tools. The provider APK is built in a temporary directory with its own throwaway key. The launcher can be the installed release or OTA APK.

```sh
python3 tests/pin_shortcut/run.py --build-only
python3 tests/pin_shortcut/run.py --serial emulator-5624
python3 tests/pin_shortcut/run.py --serial emulator-5626
```

To use your own emulator, pass its exact AVD name and its ADB server port. Add `--lite-standalone` when testing the separately packaged Lite APK.

```sh
python3 tests/pin_shortcut/run.py --serial emulator-5554 --avd MyAndroidTV --adb-port 5037
```

The two OTA targets are VelaReviewFinal30 (5624, Full) and VelaReviewFinal26 (5626, Lite). VelaReview (5630) is also supported. Each run verifies the emulator's AVD name on ADB server port 5041 before interacting with it. Complete onboarding, select the edition and leave a free Vela profile slot. The emulator needs a selected default Android Home and accessible local profile settings.

The test temporarily selects Vela as Android Home and creates a named Vela profile. It fills all four widget slots, verifies the explanation and rejection, frees one slot, checks both confirmation buttons, replaces a folder, changes its published label and switches between profiles. The offline provider independently reports Android's pinned state and success callback. Opening its regular TV entry shows the explorer root. Opening either folder must deliver the exact SMB URI and extra. The name uses the reserved .invalid domain.

Cleanup removes the temporary profile and publisher and restores the original profile and default Home. If the host is interrupted, the test profile starts with PinQA and the helper package name is tv.vela.fixture.pin. The --build-only command compiles and verifies the helper without connecting to a device.
