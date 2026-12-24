# Gliding radar: design

Asked for: movement as smooth as in MyRadar, 30 pictures a second at all times, by working out what lies between the
pictures there are. This adds to the [first design](2026-12-22-material-radar-design.md) and to the [sharper
radar](2026-12-23-sharper-radar-design.md).

## What there is

The radar has a picture every 2 to 10 minutes, the forecast every 15 or more, clouds every 5. With one every 5 minutes a
storm at 40 mph jumps by 10 dp at zoom 7, and by 40 at zoom 9. Nine of them a second, as the loop played until now, look
like a slide show, and more a second only make it hectic.

## Three ways, and the one taken

Measured on ten real scenes, by leaving out pictures and comparing what was put in their place with them (root mean
square in dB where one of both has an echo, from 5 dBZ on):

| Scene | Hold the last one | Fade one into the other | **Glide** |
|---|---|---|---|
| Tornado outbreak, Alabama, a picture every 10 min | 12.7 | 9.0 | **6.7** |
| Derecho, Iowa, 10 min | 6.9 | 4.5 | **4.0** |
| Sea-breeze storms, Florida, 10 min | 11.4 | 7.5 | **7.5** |
| Winter storm, seen from afar, 10 min | 6.3 | 4.3 | **3.1** |
| Rain and snow, 10 min | 5.2 | 4.3 | **3.0** |
| Radar forecast, 30 min | 12.9 | 10.1 | **5.9** |
| Radar forecast, 1 h | 14.1 | 11.0 | **8.3** |
| Clouds from the satellite, 10 min | 9.3 | 6.7 | **2.8** |

1. Fading alone makes two pale storms out of one that moves.
2. Frame generation as graphics cards have it (FSR 3, DLSS) works on finished pictures, in colors. Here the strength of
   the echo is known for every pixel, and colors would mix wrongly: halfway from green to red is not brown but yellow.
3. **The same principle, on the strength of the echo**: find out how everything has moved, move both pictures to where
   things are at the moment in between, fade one into the other there, and color the result.

Storms that pop up within minutes, as in Florida, are not moved by anything, and nothing is gained there but the fade.

## How it moved (`Motion`)

Both pictures are laid over each other at a 64th of their size first, and then finer and finer until it is a quarter.
Each time every block of four by four is moved to where both match best (Lucas and Kanade's method), together with its
neighbors (Horn and Schunck's); in the end a block is 16 pixels wide. The two are compared halfway between them, so it
is the same both ways. A difference of more than 12 dB counts little, as it is rather something new than something that
moved. The motion so far is where the search starts, and what a block without any echo keeps to.

## What lies in between (`Glide`)

Every pixel is fetched from both pictures along the motion, and the two values are mixed by how near each picture is.
Rain, snow, sleet and freezing rain are never mixed: the kind comes from the nearer picture. Wind speeds of a station
are not mixed either, as their sign says which way they go. Lightning does not move, it strikes.

## From the radar into the forecast

The storms of a forecast are not where the real ones are: over 10 to 15 minutes the search would drag one to the other.
So the measured storms go on with the motion they had, that of the last 4 minutes or more, and fade into those of the
forecast, which come along with the same motion. At the end of the loop the last picture fades into the first one.

## Time (`Playhead`, `Beat`, `RadarEngine`)

- The loop goes through time evenly, 5 minutes of radar or one step of the forecast in a third, a sixth or a twelfth of
  a second. The way from the newest picture into the forecast counts as radar, so the storms keep their speed there. It
  rests for 1.2 s at the end and nowhere else: a rest of 0.6 s at the newest picture, which it had at first, stopped
  every storm in the middle of its way.
- It beats 30 times a second, always together with a frame of the display: with every second one at 60 Hz, every fourth
  at 120. By a clock of its own, one picture in forty was seen for one frame or three instead of two on a display with
  59.94 Hz, and the eye notices that. The loop's time is that of the frames as well.
- A device that does not get ready for a beat takes the next one: the movement keeps its speed and gets coarser. The
  next picture is only handed to the map when it has drawn the last one.
- A finger on the timeline moves through all moments in between. When it lets go, or the loop is stopped, it goes on to
  a real picture and stays there. What the tap panel reads always comes from a real picture.
- All pictures of a layer are painted for the same section of the map. MapLibre takes a picture and its place one after
  the other, and showed a new picture in the old place for one frame.
- "Smooth motion", in the settings and among the layers, turns it off. "Reduce motion" does not: it is for what moves
  only for its looks, and how a storm moves is what the loop is there to show.

## What it costs

For a map of 0.8 to 1.6 million pixels, on one core of a server: 11 to 20 ms once per pair of pictures for the motion, 4
to 16 ms once per picture to read its values, 7 to 14 ms for each picture in between. A phone shares the last among its
cores. Nothing is loaded more than before, except beside the forecast on an unfolded phone, where the map is as large as
on its own page.
