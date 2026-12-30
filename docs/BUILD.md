# Build and update Spotter

## Tools

JDK 21 and Android SDK with `platforms;android-37.2` and `build-tools;37.0.0`. Put the SDK path in `local.properties` as `sdk.dir=...`.

```
./gradlew :app:testDebugUnitTest     # content, logic and screen tests; pictures go to build/shots
./gradlew :app:assembleRelease       # signed APK when the signing folder is present
./gradlew :watch:assembleRelease     # small heart rate app for a Wear OS watch
./gradlew :app:assembleRelease -Pemulator   # x86_64 build for a virtual phone, see below
```

## Signing key

Every update must be signed with the same key, or Android refuses to install it over the old version and the data would be lost.

The key is **not** in this repository. Put these two files in `signing/`:

- `spotter.jks`
- `keystore.properties`

The owner has them in `spotter-signing-key.zip`.

## Release a new version

1. Raise `versionCode` by 1 and change `versionName` in `app/build.gradle.kts`.
2. When the database changes, raise the version in `data/Db.kt` and add a migration. Never use destructive migration.
3. Run the tests, build the release APK, and install it over the old one.

## 3D content

All content is in the repository. To build it again you need Blender as a Python module (`bpy`), Node with Playwright, the Filament tools (`matc`, `cmgen`) and `astcenc`. `$W` is a work folder.

```
export SPOTTER_WORK=$W
python tools/animation/make.py                 # machines, movements, sounds list, catalog -> $W/kitout
python tools/person/body.py                    # head and skin (needs private photos, not in this repository)
python tools/person/drape.py learn             # rule for the folds of the clothes
python tools/person/dress.py                   # character file
python tools/look/gym.py bake                  # room and light
python tools/look/assets.py $W $W/npm          # writes app/src/main/assets
node   tools/look/thumbs.js $W/th 0 1          # still pictures
python tools/look/pack_thumbs.py $W/th app/src/main/assets/thumbs
python tools/muscles/figure.py $W              # needs isa.zip and elements.txt from BodyParts3D in $W/anat
python tools/muscles/pack.py $W app/src/main/assets/muscles
python tools/sound/make.py                     # needs the recordings listed in the script
```

`tools/look/preview` draws pictures on the computer with the same engine, materials and light as the app.

### Check materials for phones

The graphics chip of a phone calculates with 16-bit numbers. A value that is a little too big becomes "infinite", and one such pixel can make the whole picture flash. A computer uses 32 bits and hides this. So test every change in `tools/look/mat` with a driver that calculates like a phone (Mesa llvmpipe, on Linux):

```
cd tools/look/preview
node flash.js 1 20 chest_press_wide:chest_press,treadmill_walk:treadmill dark who   # must say "0 broken"
GPU=phone node shot.js jobs.json out                                                # normal pictures with phone precision
```

Rules for the materials: limit every value that comes from the corners of a shape (`clamp(getColor(), 0.0, 1.0)`), use `highp` for texture positions, never divide by something that can be nearly zero, and keep the last check at the end of each material.

The app does not use the glow effect of the engine and changes the resolution itself (`three/Stage.kt`). `three/Guard.kt` looks at the real picture on the phone and switches to simple drawing when it is pink or flashes. Settings > 3D pictures shows the graphics method, the chip and the level.

## Page changes

`ui/Pages.kt` moves the pages. The navigation library has its own effect for the back gesture, which is different from the one for the back button, so both are set in `MainActivity.kt`. `FilmTest` records every kind of page change picture by picture in `build/shots/film_*.png`.

## Virtual phone

A virtual phone cannot read ASTC pictures. `python tools/look/emulator_textures.py app/src/main/assets/stage/tex build/emulator-assets/stage/tex` writes simple copies that are only used with `-Pemulator`. That build also talks to `http://127.0.0.1:8787` instead of DeepSeek, so the coach can be tested with a pretend server (`adb reverse tcp:8787 tcp:8787`).

## Watch app

`watch/` is a small app for Wear OS watches. It reads the heart sensor and shares the value with the standard Bluetooth Heart Rate service. Install it with `adb install` over Wi-Fi debugging.
