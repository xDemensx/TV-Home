# Public TV Home project

This repository is the independent public Android TV / Google TV edition. Its application ID is `org.tvhome.launcher`. The owner's personal TCL launcher is a different project, package, signing key and release stream. Keep both implementations independent.

Use this repository's `launcher` directory for builds. Release signing comes only from `TVHOME_KEYSTORE`, `TVHOME_KEYSTORE_PASSWORD`, `TVHOME_KEY_ALIAS` and optional `TVHOME_KEY_PASSWORD`. Never add private keys, passwords, device backups or local machine paths to the repository or source archives.

Use an isolated Android TV emulator for routine installation and integration tests. Do not install this public edition onto the owner's physical televisions as a routine build step. Physical-device work requires a user request for that device. Never operate on Xiaomi when working on the owner's TCL.

For beta03, leave installation on the owner's TV to the owner so they can test Settings → Check for updates. Do not install that version through ADB or another direct method unless the owner explicitly changes this instruction. The earlier beta02 installation authorization does not carry over to beta03.

The public APK contains a small CC0 static wallpaper set. GitHub images are downloaded only from user-configured public repositories and only on selection. Keep downloads bounded and preserve independent Home/screensaver selections. Do not bundle or rehost Apple/macOS or Harry/Hogwarts assets from the personal edition.

The mini-player uses the selected Android media source rather than a fixed music app. Changing a source must invalidate controllers, covers and asynchronous work belonging to the old source. Never start playback merely because Home resumes.

Before exporting a release, run the unit tests and Android lint, verify the APK signature, exclude signing data and build caches from the source archive, and record which Android TV image or device was actually tested. HOME selection depends on firmware; report actual resolution rather than assuming a stored HOME role makes the launcher active.
