# Spotter: build plan

Checked on 29 December 2026.

## Decisions

| Area | Choice |
| --- | --- |
| Platform | Native Android, Kotlin, Jetpack Compose, target API 37 (Android 17). One user, installed by APK. |
| Storage | Everything on the phone. Room database. No server. |
| 3D | Filament (through SceneView) playing GLB files bundled in the APK. |
| Design | Black and white liquid glass, floating bottom bar with Today, Guide, Coach and Progress. The 3D area is light grey, so dark clothes stay visible. |
| AI | DeepSeek API, model `deepseek-flash` (text, images, tool calls). The user types the key in Settings. It is stored encrypted on the phone and never in this repository. |
| Health | Health Connect. Watch, then OHealth, then Health Connect, then Spotter. Read heart rate, sleep, steps, calories and exercise. Write gym sessions back. |
| Updates | Every APK uses the same signing key and a higher version code, so it installs over the old one and keeps the data. Backup and restore by file. |

## Animation method

1. One rigged character is shared by every exercise. It is built once from private reference images.
2. Each machine is modelled in code with its real moving parts: arms, cable, weight stack, seat.
3. Each exercise is a function of movement phase (0 to 1) that poses the character and the machine together.
4. The result is exported as GLB.

Each exercise includes: setup, movement loop, breathing and tempo, working muscles, common mistakes, and front, side and angle views.

Checks before an exercise is accepted: hands on handles, feet on the floor, safe joint range, no body part through the machine, smooth loop, then approval on the phone.

Measured on the prototype (pec deck): the GLB with character, machine and movement is 2.7 MB. An earlier version of the same movement used 17 KB for the motion alone.

## Photo question flow

1. The user sends a photo in the chat.
2. DeepSeek picks a machine ID from the app's own list. If it is unsure, it returns its three best guesses.
3. The app opens its own checked guide. The AI does not write the main instructions.
4. The photo is saved with that machine.

## Build order

Each step ends with an installable APK.

1. App shell, character, guide, workout record, and five machines: pec deck, lat pulldown, chest press, leg press, treadmill.
2. All machines and exercises, in groups, matched to photos of the real gym.
3. DeepSeek coach with photo recognition.
4. Health Connect, notifications, rest timer, progress charts, weekly report.
5. Phone testing, backup and restore, final icon, and an update test that proves the data survives.

## Not proven yet

- The Android build itself.
- Which data types OHealth writes for this watch. Check this on the phone.
- Live heart rate. Health Connect data is delayed, so live values need a small Wear OS app later.
- From 2027 Google extends developer verification to all apps worldwide. A free limited distribution account covers up to 50 devices.

## Equipment and exercises

61 machines and tools, 135 exercises. This is the starting list; photos of the real gym decide the final one.

### Cardio

- **Treadmill**: Flat walk, Incline walk, Jog, Walk and run intervals
- **Elliptical**: Forward stride, Backward stride
- **Upright bike**: Steady ride, Intervals
- **Recumbent bike**: Steady ride
- **Spin bike**: Seated ride, Standing climb
- **Rowing machine**: Steady row, Row intervals
- **Stair climber**: Steady climb
- **Air bike**: Steady ride, Short sprints

### Chest

- **Pec deck**: Chest fly, One-arm fly
- **Seated chest press**: Wide-grip press, Neutral-grip press
- **Incline chest press machine**: Incline press
- **Plate-loaded chest press**: Two-arm press, One-arm press
- **Flat bench with bar**: Bench press, Close-grip bench press
- **Incline bench with bar**: Incline bench press
- **Decline bench**: Decline press
- **Cable crossover**: High-to-low fly, Straight fly, Low-to-high fly

### Back

- **Lat pulldown**: Wide-grip pulldown, Close-grip pulldown, Underhand pulldown, Straight-arm pulldown
- **Seated cable row**: Close-grip row, Wide-grip row
- **Plate-loaded row**: Two-arm row, One-arm row
- **Chest-supported T-bar row**: T-bar row
- **Assisted pull-up and dip**: Assisted pull-up, Assisted dip
- **Pull-up bar**: Dead hang, Pull-up, Chin-up
- **Pullover machine**: Pullover
- **Back extension bench**: Back extension

### Shoulders

- **Shoulder press machine**: Overhead press
- **Lateral raise machine**: Lateral raise
- **Rear delt machine**: Reverse fly
- **Plate-loaded shoulder press**: Overhead press

### Arms

- **Cable station**: Biceps curl, Rope pushdown, Bar pushdown, Overhead extension, Face pull, Lateral raise, Woodchop
- **Biceps curl machine**: Machine curl
- **Triceps extension machine**: Triceps extension
- **Seated dip machine**: Seated dip
- **Preacher bench**: Preacher curl, One-arm preacher curl

### Legs and glutes

- **Leg press, 45 degree**: Standard press, High-foot press, Narrow press, Calf press
- **Seated leg press**: Seated press
- **Hack squat**: Hack squat
- **Leg extension**: Leg extension
- **Seated leg curl**: Seated curl
- **Lying leg curl**: Lying curl
- **Hip abductor**: Hip abduction
- **Hip adductor**: Hip adduction
- **Glute kickback machine**: Glute kickback
- **Hip thrust machine**: Hip thrust
- **Standing calf raise**: Calf raise
- **Seated calf raise**: Seated calf raise

### Racks and guided bars

- **Smith machine**: Squat, Bench press, Incline press, Split squat, Calf raise
- **Squat rack**: Back squat, Front squat, Overhead press, Rack pull

### Core

- **Ab crunch machine**: Machine crunch
- **Rotary torso**: Torso rotation
- **Captain's chair**: Knee raise, Leg raise
- **Decline sit-up bench**: Decline sit-up

### Free weights

- **Dumbbells**: Bench press, Incline press, Shoulder press, Lateral raise, One-arm row, Goblet squat, Lunge, Romanian deadlift, Biceps curl, Hammer curl, Shrug
- **Barbell**: Deadlift, Romanian deadlift, Bent-over row, Biceps curl
- **EZ curl bar**: EZ curl, Lying triceps extension
- **Kettlebell**: Deadlift, Swing, Goblet squat
- **Weight plates**: Front raise, How to load a bar safely

### Floor and warm-up

- **Exercise mat**: Plank, Side plank, Dead bug, Bird dog, Crunch, Glute bridge, Push-up, Knee push-up
- **Resistance band**: Band pull-apart, Band row
- **Exercise ball**: Ball crunch, Wall squat
- **Foam roller**: Back roll, Thigh roll
- **Warm-up and stretches**: Arm circles, Hip circles, Leg swings, Chest stretch, Thigh stretch, Hamstring stretch, Calf stretch, Child's pose
