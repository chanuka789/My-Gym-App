# Animation prototype

Python scripts that build a rigged character and a pec deck in Blender (`bpy`), then export an animated GLB.

Set `SPOTTER_WORK` to a private folder **outside this repository**. Reference images, the character and all output stay there.

| Order | Script | Purpose |
| --- | --- | --- |
| 1 | `setup.py` | Installs the MPFB human generator and its CC0 assets. Expects `dl/mpfb.zip`, `dl/mpfb/` and `dl/assets/` in the work folder |
| 2 | `body.py` | Creates the base body and skeleton |
| 3 | `template_view.py` | Renders the base head for face matching |
| 4 | `landmarks.py tmpl tf2` | Finds 478 face points on the base head and the reference |
| 5 | `avatar.py` | Shapes the head to the reference, then adds texture, hair, glasses and clothes |
| 6 | `pecdeck.py -- q 0,0.5,1` | Renders test frames |
| 7 | `export.py` | Exports the animated GLB |

`generate_image.py` makes reference images with the Gemini image API. `studio.py` holds the camera and lights.

Needs `bpy` 5.3.1 (Python 3.13), `scipy`, `numpy` and `pillow`. `landmarks.py` needs `mediapipe` in a separate Python 3.12 environment.

Known gap: colours, glasses position and the side-view alignment in `avatar.py` are measured by hand for one reference face.
