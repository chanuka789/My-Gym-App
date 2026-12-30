# 3D content

Everything the app shows in 3D is made by code in this folder. Set `SPOTTER_WORK` to a private folder outside the repository.

## Machines and movements

```
SPOTTER_WORK=... python3 make.py             # all machines, clips and catalog.json, with checks
SPOTTER_WORK=... python3 make.py pec_deck    # one machine
```

It needs only `numpy` and `avatar_base.glb` in the work folder. This file holds the skeleton. The dressed character is made in `tools/person`.

- `kit/mesh.py`: builds machine parts (beams, pads, tubes, plates, cables, weight stacks) and writes GLB files
- `kit/rig.py`: solves a pose, so hands meet the handles and feet meet the floor or plate
- `kit/build.py`: samples each movement, adds the common mistake version, checks it, and writes compact clips
- `kit/parts.py`: shared machine parts and body positions
- `kit/ex_*.py`: all machines, exercises and written instructions
- `kit/reach.py`: last step for every movement. It makes a path longer or shorter until elbows and knees have the right angle at the start and at the end
- `kit/hands.py`: closes the fingers around a handle

The checker reports hands or feet that miss their target, joints that bend too far, and body parts that go through the floor or a machine.

Pictures are drawn with `tools/look/preview`, which uses the same engine and materials as the app.

## Character

`setup.py`, `body.py`, `template_view.py`, `landmarks.py`, `avatar.py` and `shoe.py` build the character with Blender (`bpy` 5.3.1). `avatar.py` needs private reference images that are not in this repository. `muscles.py` draws the muscle figure.
