# Public TV Home project

This repository is the independent public Android TV / Google TV edition. Its application ID is `org.tvhome.launcher`. The owner's personal launcher is a different project, package, signing key and release stream. Keep both implementations independent.

Use this repository's `launcher` directory for builds. Release signing comes only from `TVHOME_KEYSTORE`, `TVHOME_KEYSTORE_PASSWORD`, `TVHOME_KEY_ALIAS` and optional `TVHOME_KEY_PASSWORD`. Never add private keys, passwords, device backups or local machine paths to the repository or source archives.

Use an isolated Android TV emulator for routine installation and integration tests. Do not install this public edition onto the owner's physical televisions as a routine build step. Physical-device work requires a user request for that device. Never operate on Xiaomi when working on the owner's personal-TV project.

For beta03, leave installation on the owner's TV to the owner so they can test Settings → Check for updates. Do not install that version through ADB or another direct method unless the owner explicitly changes this instruction. The earlier beta02 installation authorization does not carry over to beta03.

The beta04 dust-transition trial was local only: do not publish or push to GitHub. The owner explicitly requested installing this trial on their Xiaomi TV Box Gen 3 after checks, for hands-on testing. Keep the old launcher, app data and HOME choice intact.

Beta08/code8 is now installed on the Xiaomi. Any changed APK intended to update it through the launcher must have both a higher canonical versionName and a higher versionCode; the updater rejects an equal semantic version even if only the code increased. Publishing a local trial later requires the owner's publication request.

The public APK contains a small CC0 static wallpaper set. GitHub images are downloaded only from user-configured public repositories and only on selection. Keep downloads bounded and preserve independent Home/screensaver selections. Do not bundle or rehost Apple/macOS or Harry/Hogwarts assets from the personal edition.

The mini-player uses the selected Android media source rather than a fixed music app. Changing a source must invalidate controllers, covers and asynchronous work belonging to the old source. Never start playback merely because Home resumes.

Before exporting a release, run the unit tests and Android lint, verify the APK signature, exclude signing data and build caches from the source archive, and record which Android TV image or device was actually tested. HOME selection depends on firmware; report actual resolution rather than assuming a stored HOME role makes the launcher active.

The beta05 performance-menu work was local only: do not publish or push to GitHub. Beta05 has been checked on the isolated emulator and installed over beta04 on the authorized Xiaomi at the owner's request. Package version, APK hash and unchanged HOME were verified; economy mode was not enabled by the agent. Keep downloaded wallpapers and preferences intact when clearing caches. Performance tools must manage only TV Home resources, with no app killing, forced GC, global settings changes or unsupported speedup claims.

The beta06 cache/preservation fixes are local only: do not publish or push to GitHub. Beta06 was installed on the authorized Xiaomi and has since been updated to beta07. Economy on/off, own-cache clear, wallpaper/settings integrity and cold restart passed on the physical device; its original economy state was restored. Temporary QA instrumentation and its private backup were removed. Preserve the owner’s files/settings and distinguish own temporary-cache cleanup from the separate intentionally destructive downloaded-wallpaper cleanup.

Current beta07 setup/menu work is local only: do not publish or push to GitHub. The preparation screen now follows the settings style; wallpaper selection, rotation and dust controls are centralized under Settings → Wallpapers. Preserve existing preference keys and independent Home/screensaver selections. At the owner's explicit request beta07 is installed over beta06 on Xiaomi: preparation/navigation, centralized wallpaper routes and preference/file retention passed, including a cold restart. HOME, the old launcher, media/audio grants and system timers/animations were retained. Temporary instrumentation and its private state were removed; ADB was disconnected. Future physical work still requires the owner's device-specific request.

The owner has now explicitly authorized publishing beta07 to the public xDemensx/TV-Home GitHub repository, including APK, source, changelog and new screenshots. This supersedes the earlier local-only restriction for the combined beta07 release; beta04–beta06 remain historical local stages rather than separate public releases. Do not publish signing material or physical-device captures containing personal data. Future releases and physical-device work still follow the owner's requested scope.

Beta07 was published as a public prerelease at v0.1.0-beta07. Its immutable source snapshot is commit 7918242d90031b5173df60425150758065e784bc; the APK is the same signed artifact tested on Xiaomi. All five public downloads and their SHA256 were verified. Keep published artifacts stable; changed application code requires a higher canonical versionName and versionCode. Publication verification is recorded afterward as documentation only.

Local beta08 fixes the HDMI empty/error screen and restyles Updates. Under the owner's earlier explicit authorization to test this Xiaomi, beta08 was installed over beta07 and checked there: Android reports zero TV inputs; the explanation, refresh/focus, real GitHub check, preference/wallpaper retention and cold start passed. HOME, old launcher, grants and system settings were preserved; private QA artifacts were removed and ADB disconnected. Do not publish or push beta08 without the owner's publication request. Published beta07 artifacts remain unchanged.

The owner has explicitly authorized publishing beta08 with the updated-section screenshots and completed changelog. This supersedes the local-only restriction for beta08. Publish the already device-tested signed APK, keep older releases stable, and exclude private signing/device data.

Beta08 is published as a public prerelease at v0.1.0-beta08. The frozen source snapshot is commit 82c974e236769a8a7e11788a6e38e9a68c258117; the APK is unchanged from the signed Xiaomi-tested artifact. All five anonymous downloads and their SHA256 were verified. Public names/descriptions use TV Home without a manufacturer-specific identity; existing Android component/preference identifiers retain upgrade compatibility. Keep published artifacts stable and use a higher versionName/versionCode for application changes.
