# The weather on watches, through Gadgetbridge

Gadgetbridge looks after watches and bands without their makers' apps. It has no weather of its own: it takes it
from other apps on the phone, by a broadcast that any app may send, and passes it on to the watch.

## What is sent

The broadcast `nodomain.freeyourgadget.gadgetbridge.ACTION_GENERIC_WEATHER`, as `GenericWeatherReceiver` of
Gadgetbridge 2026.11.1 reads it:

- `WeatherGz`: every place, as a gzipped JSON array. Understood since 0.87.
- `WeatherJson`: the first place alone, as a JSON object, for older versions. Newer ones do not look at it when the
  other is there. Sending all places this way as well could go over the size Android allows for a broadcast.

Its units and rules, some of which only show in how the watches use the data:

| Field | What goes in |
|---|---|
| Temperatures | Whole °C + 273. Most watches take away 273, a few 273.15 and round; both then show what the app shows. |
| Wind | km/h, and the direction it comes from |
| Condition | The code OpenWeatherMap would give |
| `forecasts` | The days after today. Today is in the fields of its own. |
| `hourly` | From the hour in progress on. Several watches count from the first one instead of reading the times. |
| `precipProbability` | The highest chance in what is left of the day, for that field stands for today |
| Sun | 0 and 0 in polar night; from midnight to midnight in polar day |
| Moon | On a day without a moonrise, the next one: a 0 would be shown as 1970 |
| Air | The Plume index (2023), which Gadgetbridge asks for, worked out from the amounts: not the US or the EU one |

Whole numbers have to be whole in the JSON. A `7.0` where an integer is expected is taken for missing.

## To whom

Only to apps the person switched on, each by its own switch, found by asking Android who has a receiver for the
broadcast: so the nightly and Bangle.js builds work too, and an app installed later does not learn anybody's places
just by asking for the broadcast. The setting holds package names.

## When

After an update that brought something new, in the background or while the app is open, when the places change, and on
"Send now". The first place of the list is the one most watches show, as with the notifications.

## Left out

Warnings (Gadgetbridge has no field for them; they reach the watch as notifications), and choosing another place than
the first (the list can be reordered).
