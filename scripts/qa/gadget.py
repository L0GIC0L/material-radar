#!/usr/bin/env python3
"""Checks what Gadgetbridge made of the weather it was sent.

  gadget.py CACHE PLACE...   CACHE is its cache/weatherCache.bin; the PLACEs have to be in it, in this order

Prints a line for each place, and what is wrong with it. Exits 1 if anything is.
"""
import json
import sys
import time


def wrong(w, now):
    days, hours = w["forecasts"], w["hourly"]
    temps = [w["currentTemp"], w["feelsLikeTemp"], w["todayMinTemp"], w["todayMaxTemp"]] + [d[k] for d in days for k in ("minTemp", "maxTemp")] + [h["temp"] for h in hours]
    codes = [w["currentConditionCode"]] + [x["conditionCode"] for x in days + hours]
    checks = {
        "temperatures between -60 and 60 degrees": all(-60 <= t - 273 <= 60 for t in temps),
        "lows below highs": all(a <= b for a, b in [(w["todayMinTemp"], w["todayMaxTemp"])] + [(d["minTemp"], d["maxTemp"]) for d in days]),
        "conditions with a code of OpenWeatherMap": all(200 <= c <= 804 for c in codes) and bool(w["currentCondition"]),
        "no older than three hours": 0 <= now - w["timestamp"] < 3 * 3600,
        "two weeks": len(days) >= 13,
        "two days of hours, one after the other": len(hours) >= 48 and all(b["timestamp"] - a["timestamp"] == 3600 for a, b in zip(hours, hours[1:])),
        "from the hour in progress on": bool(hours) and -3600 < hours[0]["timestamp"] - w["timestamp"] <= 3600,
        "a sun that sets after it rises": all(0 < d["sunRise"] < d["sunSet"] for d in [w] + days),
        "a moon": all(d["moonRise"] > 0 and d["moonSet"] > 0 and 0 <= d["moonPhase"] < 360 for d in [w] + days),
        "humidity, pressure and wind": 0 < w["currentHumidity"] <= 100 and 850 < w["pressure"] < 1100 and w["windSpeed"] >= 0,
        "chances of rain": all(0 <= x["precipProbability"] <= 100 for x in [w] + days + hours) and any(x["precipProbability"] > 0 for x in days + hours),
        "air": w.get("airQuality", {}).get("aqi", -1) >= 0,
    }
    return [name for name, good in checks.items() if not good]


def main(argv):
    if len(argv) < 2:
        print(__doc__, file=sys.stderr)
        return 2
    try:
        with open(argv[0]) as f:
            places = json.load(f)
    except (OSError, ValueError) as e:
        print(f"nothing to read: {e}")
        return 1
    bad = [w["location"] for w in places] != argv[1:]
    if bad:
        print(f"expected {argv[1:]}, got {[w['location'] for w in places]}")
    for w in places:
        air = w.get("airQuality", {}).get("aqi")
        print(f"{w['location']}: {w['currentTemp'] - 273} C, {w['currentCondition']} ({w['currentConditionCode']}), {w['todayMinTemp'] - 273} to {w['todayMaxTemp'] - 273} C, {len(w['forecasts'])} days, {len(w['hourly'])} hours, air {air}")
        for name in wrong(w, time.time()):
            print(f"  not right: {name}")
            bad = True
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
