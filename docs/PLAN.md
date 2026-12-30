# Spotter: plan and decisions

Version 2, checked on 30 December 2026.

## Decisions

| Area | Choice |
| --- | --- |
| Platform | Native Android, Kotlin, Jetpack Compose, target API 37 (Android 17). One user, installed by APK. |
| Storage | Everything on the phone. Room database. No server. |
| 3D | Filament 1.82, used directly. Own materials (`tools/look/mat`), scanned textures in ASTC, a gym room with light baked in Blender. |
| Design | Black and white liquid glass, light and dark theme, floating bottom bar with Today, Guide, Coach and Progress. |
| AI | DeepSeek API, model `deepseek-flash` (text, images, tool calls). The user types the key in Settings. It is stored encrypted on the phone and never in this repository. |
| Health | Health Connect for all days. Live heart rate by the standard Bluetooth Heart Rate service (chest strap, or a watch that shares it). |
| Updates | Every APK uses the same signing key and a higher version code, so it installs over the old one and keeps the data. Backup and restore by file. |

Filament or Bob? [Filament](https://github.com/google/filament) is a renderer that runs on the phone. [Bob](https://github.com/bndrwe/bob) is a tool for modelling on a computer and cannot draw pictures on a phone. So the app uses Filament, and Blender makes the models and the baked light.

## 3D pipeline

1. `tools/animation`: machines and movements as code. `kit/reach.py` corrects every path until elbows and knees open as far as a trainer would ask for.
2. `tools/person`: the character with skin, hair strands, shirt and shorts. `drape.py` simulates the clothes in about 340 positions and learns a small rule, so the fabric folds correctly while moving.
3. `tools/look`: scanned materials, gym room, night and day light, desktop preview with the same engine, still pictures (`thumbs.js`), and `assets.py`, which writes everything into the app.
4. `tools/muscles`: the muscle figure, made from real anatomical data (BodyParts3D).
5. `tools/sound`: real recordings of machines, steps and breathing. The moment of every sound is calculated from the movement.

Checks: hands on handles, feet on the floor, joint angles at the start and the end, no body part through a machine, no jump in speed. They run every time the movements are built.

## Coach

The coach is an agent with about 33 tools (`coach/Tools.kt`). It can show an exercise or a machine in live 3D inside the chat, make its own movement from joint angles (`three/Poser.kt`), draw charts, tables, timers and small working pages, read all app data, and change the plan, workouts and settings. Every change shows an Undo button. Thoughts and steps are shown live.

The photo of a machine goes to DeepSeek together with the list of machine IDs. If it is unsure, it also gives other guesses that the user can tap.

## Not proven

- Speed and look on the real phone. The virtual phone draws without a graphics chip.
- Which data types OHealth writes for this watch.
- Whether the watch can share live heart rate by itself. If not, the small app in `watch/` does it.
- From 2027 Google extends developer verification to all apps worldwide. A free limited distribution account covers up to 50 devices.

## Equipment and exercises

61 machines and tools, 135 exercises. 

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
