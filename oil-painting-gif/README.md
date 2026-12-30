# Oil painting gif

Repaints a picture as a looping oil painting. There are no filters or AI involved: `paint.py` places about 330,000
curved brush strokes along the lines of the picture, gives the paint thickness, and lights it from the side.
A turbulent airflow carries the strokes in the smoke: they rise, curl, thin out and part around the head.
The face holds still, and the ribbons, ring and moons only sway.

![The finished painting](painting.gif)

## Run it

Needs Python, [ffmpeg](https://ffmpeg.org/download.html), and `pip install numpy pillow`.

    python paint.py picture.webp painting.gif     (all 48 frames, a few minutes)
    python paint.py picture.webp preview.png      (one frame, about 30 seconds)

## Change it

The settings are at the top of `paint.py`: `RISE`, `SWIRL` and `SWAY` for the movement, `LAYERS` for the brushes,
`RAMP` for the colours, `OUT` for the size. `STILL`, `FINE`, `HEAVY` and `INK` mark the face, eyes, solid shapes and
mouth of this one picture, so move them if you use another.
