# 3D content

Everything the app shows in 3D is made by code in this folder. Set `SPOTTER_WORK` to a private folder outside the repository.

## Machines and movements

```
SPOTTER_WORK=... python3 make.py             # all machines, clips and catalog.json, with checks
SPOTTER_WORK=... python3 make.py pec_deck    # one machine
```

It needs only `numpy` and `avatar_base.glb` in the work folder. The same file is in the app as `assets/avatar.glb`.

- `kit/mesh.py`: builds machine parts (beams, pads, tubes, plates, cables, weight stacks) and writes GLB files
- `kit/rig.py`: solves a pose, so hands meet the handles and feet meet the floor or plate
- `kit/build.py`: samples each movement, adds the common mistake version, checks it, and writes compact clips
- `kit/parts.py`: shared machine parts and body positions
- `kit/ex_*.py`: all machines, exercises and written instructions

The checker reports hands or feet that miss their target, joints that bend too far, and body parts that go through the floor or a machine.

`preview/sheet.js` draws contact sheets and thumbnails from the same files the app uses. It needs `three@0.147.0` in `$SPOTTER_WORK/npm`.

## Character

`setup.py`, `body.py`, `template_view.py`, `landmarks.py`, `avatar.py` and `shoe.py` build the character with Blender (`bpy` 5.3.1). `avatar.py` needs private reference images that are not in this repository. `muscles.py` draws the muscle figure.
