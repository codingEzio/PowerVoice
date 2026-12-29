"""Read Android gfxinfo framestats and report cadence separately for each window."""
import argparse
from pathlib import Path
from statistics import median
import csv
import io
import json


def intervals(values):
    # Ignore unset presentation timestamps and isolate the latest animation.
    valid = [value for value in values if 0 < value < (1 << 63) - 1]
    samples = []
    for a, b in zip(valid, valid[1:]):
        if b - a > 200_000_000:
            samples.clear()
        elif b > a:
            samples.append((b - a) / 1_000_000)
    if not samples:
        return None
    return {"count": len(samples), "medianMs": round(median(samples), 3),
            "elapsedMs": round(sum(samples), 1),
            "over12ms": sum(delta > 12 for delta in samples),
            "over20ms": sum(delta > 20 for delta in samples)}


def report(text):
    for block in text.split("Window: ")[1:]:
        parts = block.split("---PROFILEDATA---")
        if len(parts) < 3:
            continue
        frames = list(csv.DictReader(io.StringIO(parts[1].strip())))
        yield {"window": block.splitlines()[0],
               "intended": intervals([int(row["IntendedVsync"]) for row in frames]),
               "presented": intervals([int(row.get("DisplayPresentTime") or 0) for row in frames])}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("framestats", type=Path, nargs="+")
    for path in parser.parse_args().framestats:
        print(json.dumps({path.name: list(report(path.read_text()))}, ensure_ascii=False))
