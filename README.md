# Space Anarchy for Android

A side-scrolling space shooter for Android phones and tablets: the Java port
of [Space Anarchy](https://github.com/Al88b/sidescrollingspaceshooter), with an
on-screen D-pad and fire button.

It plays the same as the PC version: the same waves, boss, scoring, music
and sound, title screen and high score table. The game screen is 1280x720
and scales to fit any phone, with black bars if the shape differs.

## Controls

| | Touch | Keyboard | Controller |
|---|---|---|---|
| Move | D-pad, bottom left (slide your thumb to change direction, diagonals work) | Arrow keys | Left stick or D-pad |
| Fire | FIRE, bottom right | Left Ctrl or Space | A / Cross, or right trigger |
| Start a game | FIRE, or tap anywhere on the title or high score screen | Left Ctrl or Space | A / Cross |
| Enter your name | Tap the on-screen keyboard, then OK | Type, then Enter | Start |

You can move and fire at the same time with two fingers. The touch controls
hide while you use a keyboard or controller and come back when you touch the
screen. If you leave the app mid-game it pauses; press FIRE to carry on.
High scores are saved on the phone.

## Installing on your phone

`SpaceAnarchy.apk` in the top folder of this repository is the game, ready
to install. It's rebuilt automatically whenever the app changes, so it always
matches the code beside it, and it's included when you download this
repository with **Code > Download ZIP**.

1. Get `SpaceAnarchy.apk` onto your phone. Either:
   - on the phone, open this repository on GitHub, tap `SpaceAnarchy.apk`,
     then the download button; or
   - on a computer, download the ZIP, unzip it, and copy `SpaceAnarchy.apk`
     to the phone (by USB cable, or email or cloud storage to yourself).
2. On the phone, open the file (from the notification, or the **Files** or
   **Downloads** app) and tap **Install**.
3. The first time, Android asks you to allow installs from the app you
   opened it with (your browser or Files). Tap **Settings**, turn on
   **Allow from this source**, then go back and tap **Install**.
4. Google Play Protect may say it doesn't recognise the app, because it
   isn't from the Play Store. Choose **More details > Install anyway**.

Space Anarchy then appears with your other apps. To update, install a newer
`SpaceAnarchy.apk` the same way: it replaces the old one and keeps your high
scores. To uninstall, press and hold its icon and choose **Uninstall**.

It needs Android 8.0 or later. If you later install the game from Google
Play, uninstall this copy first: Android won't replace an app with one
signed by a different key.

## Publishing on Google Play

Google Play needs an Android App Bundle (`.aab`) signed with your **upload
key**. The GitHub Actions build makes one; you create the key once and give
it to GitHub as secrets.

### 1. Create your upload key (once)

You need Java installed (Android Studio includes it). In a terminal:

```
keytool -genkeypair -v -keystore upload.jks -alias upload \
    -keyalg RSA -keysize 2048 -validity 10000
```

It asks for a password and your name. **Keep `upload.jks` and the password
safe and private, outside this repository.** If you lose it, Google can reset
it, but that takes time.

### 2. Give the key to GitHub

Turn the key into text:

- macOS / Linux: `base64 -i upload.jks | tr -d '\n' > upload.txt`
- Windows (PowerShell): `[Convert]::ToBase64String([IO.File]::ReadAllBytes("upload.jks")) > upload.txt`

In this repository on GitHub, go to **Settings > Secrets and variables >
Actions** and add four repository secrets:

| Name | Value |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | the contents of `upload.txt` |
| `SIGNING_KEYSTORE_PASSWORD` | the keystore password |
| `SIGNING_KEY_ALIAS` | `upload` |
| `SIGNING_KEY_PASSWORD` | the key password (the same one, unless you chose two) |

Then delete `upload.txt`.

### 3. Build a release

Push a version tag:

```
git tag v1.0.0
git push origin v1.0.0
```

The **Android build** workflow builds version 1.0.0 and attaches
`SpaceAnarchy-1.0.0.aab` (for Google Play) and `SpaceAnarchy-1.0.0.apk` (to
install directly) to a GitHub Release for that tag, and to the run's
artifacts.

With the upload key set up, `SpaceAnarchy.apk` is signed with it too. Until
then it's signed with a test key kept in the repository (`app/debug.keystore`,
with Android's usual public test passwords), so that each new APK installs
over the last; that key is only for these test installs and never reaches
Google Play. A phone that has the test-key version must uninstall it once
before installing one signed with your upload key. Each run gets a higher version code automatically, which Google
Play needs for every upload. Use a new tag (`v1.0.1`, `v1.1.0`, ...) for each
update.

### 4. Set it up in Play Console

1. Sign in to [Google Play Console](https://play.google.com/console)
   (a developer account has a one-off fee) and choose **Create app**: name
   *Space Anarchy*, type **Game**, **Free**.
2. **Testing > Closed testing**: create a release and upload the `.aab`.
   Leave **Play App Signing** on (the default): Google keeps the app's
   signing key and you keep the upload key.
   - A *personal* developer account created after 13 November 2023 must run
     a closed test with at least 12 testers, opted in for 14 days in a row,
     before it can apply to publish publicly. Organisation accounts don't
     need this.
3. **Store listing**: the files in [`store/`](store/) are ready to use:
   - `icon-512.png`: the app icon
   - `feature-graphic.png`: the 1024x500 banner
   - `listing.md`: a short and full description to paste in or edit
   - Screenshots: Play needs at least two. Take them on your phone while
     playing `SpaceAnarchy.apk`.
4. **App content** (Policy > App content):
   - **Privacy policy**: Play asks for a web address. [`PRIVACY.md`](PRIVACY.md)
     says the game collects nothing; link to it once this repository is
     public, or put the text on any web page you control.
   - **Data safety**: the app collects and shares no data.
   - **Ads**: no ads.
   - **Content rating**: answer the questionnaire. The game has cartoon
     violence (shooting) and crude humour.
   - **Target audience**: choose 18 and over (or 13 and over). Don't
     select children's age groups.
5. When testing is done, apply for production access and send the release
   for review.

#### A note on review

The enemies are real public figures, shown by name and voice. Google Play's
policies restrict content that depicts violence against real, identifiable
people or that could be read as harassment, so the game may be rejected or
need changes, even as satire. If that happens, the enemy pictures are in
`app/src/main/assets/images/*BatWings.png` and their sounds in
`app/src/main/assets/sounds/`; replacing those files, and the wave names in
`Game.java`, is enough to change the characters.

## Building it yourself

Open this folder in [Android Studio](https://developer.android.com/studio),
let it finish syncing, and press **Run** with a phone connected (or an
emulator). From a terminal, with the Android SDK installed:

```
./gradlew assembleSideload   # the installable APK, in app/build/outputs/apk/sideload/
./gradlew bundleRelease      # Play Store bundle, in app/build/outputs/bundle/release/
./gradlew assembleDebug      # debug build, installs as a separate app
```

To sign the bundle locally, create `keystore.properties` next to
`settings.gradle` (it's ignored by git, never commit it):

```
storeFile=/full/path/to/upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

The app targets Android 16 (API 36), as Google Play requires for new apps,
and runs on Android 8.0 and later. It uses only the Android framework, with
no other libraries.

## Project layout

```
SpaceAnarchy.apk          the game, ready to install (rebuilt by GitHub Actions)
app/src/main/java/com/al88b/spaceanarchy/
    MainActivity.java     full-screen activity; passes keys and controller input on
    GameView.java         the game loop (60 updates a second), scaling, touch input
    Game.java             the game itself, ported from the C++ version
    TouchControls.java    the on-screen D-pad and FIRE button
    Input.java            touch, keyboard and controller combined
    Audio.java            sound effects (SoundPool) and music (MediaPlayer)
app/src/main/assets/      the game's pictures, sounds and music
app/src/main/res/         app icon and name
app/build.gradle          app ID, version, Android versions, signing
app/debug.keystore        test signing key for SpaceAnarchy.apk (not for Google Play)
store/                    Play Store icon, banner and description
.github/workflows/        builds the app bundle and the APK
```

## Differences from the PC version

- Touch controls, and on-screen-keyboard-only name entry.
- High scores are kept between games.
- The game pauses when the app goes into the background.
- The LOSER and WINNER screens each stay up for 7 seconds (3 and 10 on
  PC), and FIRE does nothing until they've gone.
- On the menus, FIRE has to be pressed afresh to start a game, so a finger
  still on the button from the last game doesn't start another one.
- The aliens' laser sound now plays (on PC the game asked for
  `lasergun.ogg`, but the file is `laser-gun.ogg`).
