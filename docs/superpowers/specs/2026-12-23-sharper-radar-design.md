# Sharper radar: design

Asked for: a higher radar resolution. This adds to the [first design](2026-12-22-material-radar-design.md).

## What limits it

| Picture | What it can tell apart | New one every |
|---|---|---|
| Mosaic of all US radars (MRMS) | 1 km | 2 min |
| A single NEXRAD station | 250 m, and wider with the distance: half a degree | 3 to 7 min, in clear air 10 |
| Radar forecast (HRRR) | 3 km | 15 min of forecast |

The mosaic cannot be had any finer. A single station can, but alone it is not a good picture of the weather: in seven
scenes with rain it missed up to 28 % of what the mosaic showed (right above itself, behind mountains, where the wind
stands still along its beam, and far out), and it saw birds and wind farms as well. Nothing finer than 3 km exists
for the forecast; all that can be done is to not show its squares.

## Three ways, and the one taken

1. Show the station in place of the mosaic. Simple, but with the gaps above.
2. Add only the station's fine structure to the mosaic. Leaves rings around the gaps and speckles in weak rain.
3. **Lay the station into the mosaic, wherever both see about the same.** Rain missing in the same seven scenes: at
   most 0.2 %. Echoes that are not there: at most 0.4 %. No seams.

## The rule (`Inlay`)

Both pictures are compared in cells of about a kilometer, in dBZ, averaged over the cells around. The station counts
fully while it sees at most 6 dB less or 10 dB more than the mosaic, and not at all from 14 dB less or 20 dB more; in
between, and from cell to cell, its share changes gradually. Where the mosaic has no echo nothing is shown. A spot
of up to a kilometer that is missing in the midst of the station's rain (it filters out towers and hills) is filled
from the mosaic. The mosaic is stretched along cubic B-splines (`Finer`), which have no corners and never overshoot.

## Which station, which times (`Closeup`, `Sites.close`)

- From zoom 6.5 on, where the map starts to show more than the mosaic has, for "Rain & snow" and "Reflectivity".
- The two nearest stations within 160 km, then the mosaic, then RainViewer; the first one that has something to show
  is used. The one in use stays until another is 30 km nearer.
- Each scan goes with the mosaic of about 90 s later, for only then does the mosaic contain that scan. Over 84 scans
  of 14 stations the two differ by 5.8 dB on average that way, and by 6.5 dB with the mosaic of the same moment, which
  shows storms where they were a few minutes ago. A new scan does not wait for it: it takes the newest mosaic there
  is, up to 90 s older than itself, and changes to the better one when that is out. Waiting would have made the newest
  picture a minute older.
- Where the next scan is more than 7 minutes off, the mosaic is shown by itself, so that the last picture of the loop
  is always what is going on now. A station without a scan in half an hour counts as switched off.

## Drawing (`Painter`, `TypeMap`)

A picture that is coarser than the map is drawn at a pixel a dp: first the values are read along the splines, then
they are colored. That takes the steps out of the forecast. The line between rain and snow runs along the same curves.

## Engine

Pictures that show the same more coarsely, or a few minutes earlier or later, stand in until the sharp ones are there.
Zooming in never empties the map, and a new picture no longer makes it blink, which it did for a moment in 1.0.0.

## What it costs

Thirteen pictures of widespread heavy rain on a phone, measured on December 23, 2026: 5 MB instead of 1.5 MB, and 3.3 s
instead of 2.2 s to load. "Sharper up close" (on by default, in the settings and in the layers of the map) turns it
off. The widget never asks a station.
