# November 2026 GTFS migration

## Reproduce

Run from the `COMP-3380` clone with Python 3.11 or newer (standard library only):

```sh
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s tools -v
python3 tools/migrate_gtfs.py
```

Defaults read `../comp-3380-transit-cleanup/normalized_csvs/` and the pinned [`sources/winnipeg-transit-gtfs-2026-12-08.zip`](../sources/winnipeg-transit-gtfs-2026-12-08.zip), and write the nine CSVs in `data/` and [`gtfs_migration_report.json`](gtfs_migration_report.json). To regenerate without changing `data/`:

```sh
scratch=$(mktemp -d)
python3 tools/migrate_gtfs.py --output "$scratch/data" --report "$scratch/report.json"
diff -qr data "$scratch/data"
cmp tools/gtfs_migration_report.json "$scratch/report.json"
```

The migration does not run SQL, regenerate the legacy export, or fetch a live feed. The frozen legacy export's 204,420,297-byte `stop_event.csv` matched the size and SHA-256 in the clone's original Git LFS pointer. The other seven legacy input CSVs matched the original clone CSVs byte for byte. The supplied Winnipeg Transit ZIP advertises September 6, 2026–April 10, 2027 in `feed_info.txt`; `../Data-Clean-Up/gtfs/download.headers` records the December 8, 2026 download response. The JSON report records the hashes of the exact local inputs and outputs. Keep this ZIP if reproducing the same result; the live feed can change.

## Rules and results

- **Service and order:** Include trips whose service is active at least once from November 3 through 22, 2026, inclusive (`calendar.txt` weekday/date boundaries plus `calendar_dates.txt` additions and removals). The two in-window exceptions replace weekday service with Sunday service on November 11. The trip set is scoped to the legacy public route numbers. It contains 11,537 active trip templates; 11,565 templates of the later schedule were excluded. Within each route and headsign, distinct ordered stop-code lists become separate patterns. The feed's numeric `stop_sequence` orders stops; the output uses a contiguous ordinal starting at 1. Deterministic pattern IDs are assigned in sorted route/destination/stop-list order. Two Route 28 `Templeton Walmart` patterns each visit stops `30892` and `30893` twice; all visits were retained.
- **Destinations:** The exact `(route_short_name, trip_headsign)` keys agree with 179 legacy route/destination pairs. Only legacy `211 / Unknown` lacks a scheduled pair; there are no scheduled-only pairs in scope. No alias, fuzzy match, or spelling change was needed. `route.csv` is byte-identical to the legacy file.
- **Stop identity:** In-scope active `stop_id` values are internal join keys between GTFS files. The 3,888 unique public `stop_code` values match all 3,880 legacy stop numbers; a direct join on `stop_id` would match 3,853. Eight scheduled-only public codes were added with GTFS coordinates; no legacy stop or coordinate was replaced. The JSON report lists the IDs that differ from their codes and the eight additions.
- **Scheduled vs. observed:** Ignoring order and repeated visits, 6,919 `(route, destination, stop)` memberships appear in both sources, 66 only in the schedule, and four only in the legacy export (all for `211 / Unknown`). Of 2,271,361 existing event rows, 2,271,330 have that membership in at least one scheduled pattern active on the recorded date, and 31 (including one pass-up) have no in-window membership. Those 31 are retained; no pattern was fabricated for them. This is a membership comparison, not a match to a trip, time, or pattern occurrence, and not evidence that an unmatched bus did not run.
- **Events and verification:** Every original event retains its ID, timestamps, type, route, and destination. Its old sequence reference is replaced by the public stop number looked up through the **legacy** `route_stop.csv`, not through GTFS. No event receives a `pattern_id`. Subclass files are byte-identical: 2,271,065 performance rows and 984 pass-ups, with 688 shared event IDs and 296 pass-up-only IDs. PKs, FKs, contiguous pattern ordinals, subclass completeness, and the 300,000,000-byte CSV cap passed validation. A second generation matched the entire `data/` directory and report byte for byte.

| CSV | Rows |
|---|---:|
| `date.csv` | 20 |
| `weather.csv` | 480 |
| `route.csv` | 180 |
| `bus_stop.csv` | 3,888 |
| `route_pattern.csv` | 294 |
| `route_stop.csv` | 10,377 |
| `stop_event.csv` | 2,271,361 |
| `performance.csv` | 2,271,065 |
| `pass_up.csv` | 984 |

Total: 239,809,749 bytes across the nine CSVs. The CSV dependency order is Date before Weather; Route before Route Pattern; Route Pattern and Bus Stop before Route Stop; Route, Bus Stop, Date and Weather before Stop Event; then both event subclasses. Route Stop is not a parent of Stop Event.
