# Oil painting gif

Repaints a picture as a looping oil painting. There are no filters or AI involved: `paint.py` places about 230,000
curved brush strokes along the lines of the picture, gives the paint thickness, and lights it from the side.
The strokes in the smoke drift along the flow, the face holds still.

![The finished painting](painting.gif)

## Run it

Needs Python, [ffmpeg](https://ffmpeg.org/download.html), and `pip install numpy pillow`.

    python paint.py picture.webp painting.gif     (all 48 frames, a few minutes)
    python paint.py picture.webp preview.png      (one frame, about 20 seconds)

## Change it

The settings are at the top of `paint.py`: `DRIFT` and `SWAY` for the movement, `LAYERS` for the brushes,
`RAMP` for the colours, `OUT` for the size. `STILL`, `FINE` and `INK` mark the face, eyes and mouth of this one
picture, so move them if you use another.
