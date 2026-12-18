#!/usr/bin/env python3
"""Create a portable demo backup, keeping genuine sessions and preferences.

Import the resulting file through Settings > Data > Restore. The --remove
option strips only this generator's sample records from an exported backup.
"""

import argparse
import bisect
import json
import random
from datetime import date, datetime, time, timedelta
from pathlib import Path
from zoneinfo import ZoneInfo

SOURCE = "demo-statistics-v1"
DEMO_TAGS = [
    {"id": f"{SOURCE}-reading", "name": "Demo · Reading", "color": 0xFFA9E66F, "archived": False},
    {"id": f"{SOURCE}-working", "name": "Demo · Working", "color": 0xFFB6A1FF, "archived": False},
    {"id": f"{SOURCE}-project", "name": "Demo · Pet project", "color": 0xFFFFAB91, "archived": False},
    {"id": f"{SOURCE}-studying", "name": "Demo · Studying", "color": 0xFF7ED7E5, "archived": False},
]


def milliseconds(value):
    return int(value.timestamp() * 1000)


def without_demo(backup):
    events = [event for event in backup["events"] if event.get("source") != SOURCE]
    used = {event.get("tagId") for event in events}
    tags = [tag for tag in backup["tags"] if not tag["id"].startswith(SOURCE + "-") or tag["id"] in used]
    return {**backup, "events": events, "tags": tags}


def validate(backup, now_ms):
    if backup.get("formatVersion") != 1:
        raise ValueError("Only backup format 1 is supported")
    tags = {tag["id"] for tag in backup["tags"]}
    if len(tags) != len(backup["tags"]):
        raise ValueError("Duplicate tag IDs")
    seen = set()
    intervals = []
    for event in backup["events"]:
        if event["id"] in seen:
            raise ValueError("Duplicate event IDs")
        seen.add(event["id"])
        if event.get("tagId") is not None and event["tagId"] not in tags:
            raise ValueError("Unknown tag")
        if not 0 <= event["startMs"] < event["endMs"] <= now_ms or not event["intervals"]:
            raise ValueError("Invalid event bounds")
        previous = event["startMs"]
        for interval in event["intervals"]:
            start, end = interval["startMs"], interval["endMs"]
            if not previous <= start < end <= event["endMs"]:
                raise ValueError("Invalid active interval")
            previous = end
            intervals.append((start, end))
    intervals.sort()
    if any(left[1] > right[0] for left, right in zip(intervals, intervals[1:])):
        raise ValueError("Overlapping focus intervals")


def generate(backup, through, now, zone):
    result = without_demo(backup)
    existing_tag_ids = {tag["id"] for tag in result["tags"]}
    result["tags"] = result["tags"] + [tag for tag in DEMO_TAGS if tag["id"] not in existing_tag_ids]
    occupied = sorted((part["startMs"], part["endMs"]) for event in result["events"] for part in event["intervals"])
    starts = [part[0] for part in occupied]
    samples = []
    seasonal = [0.55, 0.7, 0.9, 1.0, 1.15, 0.5, 0.35, 0.8, 1.2, 1.1, 0.9, 1.0]
    tag_choices = [DEMO_TAGS[1]["id"]] * 4 + [tag["id"] for tag in DEMO_TAGS] + [None]
    day = through.replace(month=1, day=1)
    now_ms = milliseconds(now)
    while day <= through:
        rng = random.Random(20261218 + day.toordinal())
        weekend = day.weekday() >= 5
        if rng.random() > (0.65 if weekend else 0.13):
            sessions = rng.randint(1, 2) if weekend else rng.randint(2, 4)
            for index in range(sessions):
                start = datetime.combine(day, time(9, 0), zone) + timedelta(minutes=125 * index + rng.randint(-10, 10))
                minutes = max(10, min(95, 5 * round(rng.choice([15, 25, 35, 45, 50, 60, 75, 90]) * seasonal[day.month - 1] / 5)))
                pause = 5 if minutes >= 25 and rng.random() < 0.2 else 0
                end = start + timedelta(minutes=minutes + pause)
                if end >= now:
                    continue
                start_ms, end_ms = milliseconds(start), milliseconds(end)
                insertion = bisect.bisect_left(starts, start_ms)
                if insertion and occupied[insertion - 1][1] > start_ms:
                    continue
                if insertion < len(occupied) and occupied[insertion][0] < end_ms:
                    continue
                if pause:
                    split = start + timedelta(minutes=minutes // 2)
                    active = [{"startMs": start_ms, "endMs": milliseconds(split)},
                              {"startMs": milliseconds(split + timedelta(minutes=pause)), "endMs": end_ms}]
                else:
                    active = [{"startMs": start_ms, "endMs": end_ms}]
                samples.append({"id": f"{SOURCE}-{day.isoformat()}-{index}", "startMs": start_ms,
                                "endMs": end_ms, "tagId": rng.choice(tag_choices), "intervals": active, "source": SOURCE})
                occupied.insert(insertion, (start_ms, end_ms))
                starts.insert(insertion, start_ms)
        day += timedelta(days=1)
    result["events"] = sorted(result["events"] + samples, key=lambda event: event["startMs"], reverse=True)
    result["exportedAtMs"] = now_ms
    validate(result, now_ms)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", required=True, type=Path, help="Original app backup JSON")
    parser.add_argument("--output", required=True, type=Path, help="New backup file; must not exist")
    parser.add_argument("--timezone", default="Europe/Moscow")
    parser.add_argument("--through", type=date.fromisoformat)
    parser.add_argument("--remove", action="store_true", help="Remove demo records from the supplied current backup")
    args = parser.parse_args()
    zone = ZoneInfo(args.timezone)
    now = datetime.now(zone)
    through = args.through or now.date()
    if through > now.date():
        parser.error("The last day must not be in the future")
    original = json.loads(args.base.read_text())
    validate(original, milliseconds(now))
    result = without_demo(original) if args.remove else generate(original, through, now, zone)
    result["exportedAtMs"] = milliseconds(now)
    validate(result, milliseconds(now))
    with args.output.open("x") as output:
        json.dump(result, output, ensure_ascii=False, indent=2)
        output.write("\n")
    samples = [event for event in result["events"] if event.get("source") == SOURCE]
    minutes = sum(part["endMs"] - part["startMs"] for event in samples for part in event["intervals"]) // 60000
    print(json.dumps({"demoSessions": len(samples), "demoMinutes": minutes, "totalSessions": len(result["events"]), "output": str(args.output)}))


if __name__ == "__main__":
    main()
