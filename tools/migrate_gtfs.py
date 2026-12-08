#!/usr/bin/env python3
"""Migrate the frozen COMP 3380 export to GTFS patterns without reassigning events."""

import argparse
import csv
import hashlib
import io
import json
import shutil
import tempfile
from collections import Counter, defaultdict
from contextlib import contextmanager
from datetime import date, timedelta
from pathlib import Path
from zipfile import ZipFile

START = date(2026, 11, 3)
END = date(2026, 11, 22)
WEEKDAYS = 'monday tuesday wednesday thursday friday saturday sunday'.split()
MAX_BYTES = 300_000_000
TABLES = {
    'date': 'date day_of_week is_holiday',
    'weather': 'observation_time date temperature dew_point wind_chill precip_amount wind_speed visibility weather_type',
    'route': 'route_number route_destination route_name',
    'bus_stop': 'stop_number location',
    'route_pattern': 'pattern_id route_number route_destination',
    'route_stop': 'pattern_id sequence_number stop_number',
    'stop_event': 'event_id schedule_time schedule_type route_number route_destination stop_number date observation_time',
    'performance': 'event_id deviation',
    'pass_up': 'event_id pass_up_type',
}
LEGACY = dict(TABLES, route_stop='route_number route_destination sequence_number stop_number',
              stop_event=TABLES['stop_event'].replace('stop_number', 'sequence_number'))
del LEGACY['route_pattern']
UNCHANGED = ('date', 'weather', 'performance', 'pass_up')


def require(condition, message):
    if not condition:
        raise ValueError(message)


def days_between(start, end):
    return [start + timedelta(days=i) for i in range((end - start).days + 1)]


@contextmanager
def csv_rows(directory, table, legacy=False):
    with (directory / f'{table}.csv').open(encoding='utf-8', newline='') as f:
        reader = csv.reader(f, strict=True)
        require(next(reader) == (LEGACY if legacy else TABLES)[table].split(),
                f'Unexpected header: {directory}/{table}.csv')
        yield reader


@contextmanager
def csv_output(directory, table):
    with (directory / f'{table}.csv').open('w', encoding='utf-8', newline='') as f:
        writer = csv.writer(f)
        writer.writerow(TABLES[table].split())
        yield writer


def keyed(rows, key_size):
    result = {}
    for row in rows:
        key = tuple(row[:key_size])
        require(len(key) == key_size and all(key) and key not in result,
                f'Blank or duplicate key {key}')
        result[key] = tuple(row[key_size:])
    return result


def read_keyed(directory, table, key_size, legacy=False):
    with csv_rows(directory, table, legacy) as rows:
        return keyed(rows, key_size)


def gtfs_rows(feed, name):
    with feed.open(f'{name}.txt') as raw, io.TextIOWrapper(raw, encoding='utf-8-sig', newline='') as text:
        yield from csv.DictReader(text, strict=True)


def active_services(calendar, exceptions, window):
    by_day = {d: set() for d in window}
    calendar_ids = set()
    for row in calendar:
        sid = row['service_id']
        require(sid not in calendar_ids, f'Duplicate calendar service {sid}')
        calendar_ids.add(sid)
        for d in window:
            raw = d.strftime('%Y%m%d')
            if row['start_date'] <= raw <= row['end_date'] and row[WEEKDAYS[d.weekday()]] == '1':
                by_day[d].add(sid)
    applied = []
    seen = set()
    for row in exceptions:
        sid, d, kind = row['service_id'], date.fromisoformat(row['date']), row['exception_type']
        if d not in by_day:
            continue
        require((sid, d) not in seen and kind in {'1', '2'}, f'Invalid calendar exception {row}')
        seen.add((sid, d))
        if kind == '1':
            by_day[d].add(sid)
        else:
            by_day[d].discard(sid)
        applied.append({'date': d.isoformat(), 'service_id': sid, 'action': 'add' if kind == '1' else 'remove'})
    return by_day, sorted(applied, key=lambda row: (row['date'], row['service_id']))


def optional_gtfs_rows(feed, name):
    return gtfs_rows(feed, name) if f'{name}.txt' in feed.namelist() else ()


def code_for_stop(stop, stop_id):
    code = stop['stop_code']
    require(code.isascii() and code.isdecimal() and 0 < int(code) < 2**31 and str(int(code)) == code,
            f'No valid public stop_code for GTFS stop_id {stop_id}: {code!r}')
    return code


def ordered_stops(entries):
    entries = sorted(entries)
    require(entries and entries[0][0] >= 0 and all(a[0] < b[0] for a, b in zip(entries, entries[1:])),
            'Trip has no stops or invalid GTFS stop_sequence')
    return tuple(code for _, code in entries)


def gtfs_patterns(feed, route_scope, legacy_stop_numbers):
    by_day, exceptions = active_services(optional_gtfs_rows(feed, 'calendar'),
                                         optional_gtfs_rows(feed, 'calendar_dates'), days_between(START, END))
    active_days = defaultdict(set)
    for d, ids in by_day.items():
        for sid in ids:
            active_days[sid].add(d.isoformat())
    route_rows = {row['route_id']: row for row in gtfs_rows(feed, 'routes')}
    trips = {}
    new_names = {}
    excluded = set()
    active_trip_counts = Counter()
    all_trip_counts = Counter()
    for trip in gtfs_rows(feed, 'trips'):
        sid = trip['service_id']
        all_trip_counts[sid] += 1
        if sid not in active_days:
            continue
        active_trip_counts[sid] += 1
        route = route_rows[trip['route_id']]
        number = route['route_short_name']
        if number not in route_scope:
            excluded.add(number)
            continue
        # Public route number + full headsign is the source key, not a fuzzy direction label.
        pair = number, trip['trip_headsign']
        require(all(pair) and all(value == value.strip() for value in pair), f'Invalid route key {pair}')
        name = route['route_long_name']
        require(new_names.setdefault(pair, name) == name, f'Ambiguous GTFS route name for {pair}')
        trip_id = trip['trip_id']
        require(trip_id not in trips, f'Duplicate active trip {trip_id}')
        trips[trip_id] = (pair, sid)

    stop_rows = {row['stop_id']: row for row in gtfs_rows(feed, 'stops')}
    trip_stops = defaultdict(list)
    codes_by_id = {}
    for row in gtfs_rows(feed, 'stop_times'):
        trip_id = row['trip_id']
        if trip_id not in trips:
            continue
        stop_id = row['stop_id']
        if stop_id not in codes_by_id:
            codes_by_id[stop_id] = code_for_stop(stop_rows[stop_id], stop_id)
        trip_stops[trip_id].append((int(row['stop_sequence']), codes_by_id[stop_id]))
    require(trips and trip_stops.keys() == trips.keys(), 'Missing ordered stops for one or more in-scope active trips')
    require(len(set(codes_by_id.values())) == len(codes_by_id),
            'Multiple active GTFS stop_ids share a public code; no automatic resolution')

    pattern_days = defaultdict(set)
    for trip_id, (pair, service) in trips.items():
        pattern_days[pair, ordered_stops(trip_stops[trip_id])].update(active_days[service])
    locations = {}
    for stop_id, code in codes_by_id.items():
        row = stop_rows[stop_id]
        lat, lon = row['stop_lat'], row['stop_lon']
        require(-90 <= float(lat) <= 90 and -180 <= float(lon) <= 180, f'Invalid GTFS coordinates for {stop_id}')
        locations[code] = (f'({lat}, {lon})',)
    stop_report = {
        'active_stop_ids': len(codes_by_id),
        'active_stop_codes': len(locations),
        'legacy_numbers_matching_stop_id': len(legacy_stop_numbers & codes_by_id.keys()),
        'legacy_numbers_matching_stop_code': len(legacy_stop_numbers & locations.keys()),
        'stop_id_to_code_differences': sorted((i, c) for i, c in codes_by_id.items() if i != c),
        'gtfs_only_stop_codes': sorted(locations.keys() - legacy_stop_numbers),
        'legacy_only_stop_numbers': sorted(legacy_stop_numbers - locations.keys()),
    }
    return pattern_days, new_names, locations, {
        'feed_info': list(optional_gtfs_rows(feed, 'feed_info')),
        'active_services_by_date': {d.isoformat(): sorted(ids) for d, ids in by_day.items()},
        'calendar_exceptions_applied': exceptions,
        'trip_templates_by_service_before_filter': dict(all_trip_counts),
        'active_trip_templates_by_service': dict(active_trip_counts),
        'active_in_scope_trip_templates': len(trips),
        'active_out_of_scope_route_numbers': sorted(excluded),
        'stop_identity': stop_report,
    }


def write_keyed(directory, table, rows):
    with csv_output(directory, table) as writer:
        writer.writerows(k + v for k, v in rows.items())


def write_patterns(output, pattern_days):
    membership_days = defaultdict(set)
    repeated = []
    with csv_output(output, 'route_pattern') as patterns, csv_output(output, 'route_stop') as stops:
        for pid, ((rn, rd), sequence) in enumerate(sorted(pattern_days), 1):
            patterns.writerow((pid, rn, rd))
            stops.writerows((pid, i, stop) for i, stop in enumerate(sequence, 1))
            for stop, visits in Counter(sequence).items():
                membership_days[rn, rd, stop].update(pattern_days[(rn, rd), sequence])
                if visits > 1:
                    repeated.append((pid, rn, rd, stop, visits))
    return membership_days, repeated


def migrate_events(legacy, output, legacy_memberships):
    with csv_rows(legacy, 'stop_event', legacy=True) as events, csv_output(output, 'stop_event') as result:
        for eid, time, tag, rn, rd, seq, d, weather in events:
            # Recover the existing physical stop, not a GTFS pattern or ordinal.
            stop, = legacy_memberships[rn, rd, seq]
            result.writerow((eid, time, tag, rn, rd, stop, d, weather))


def event_id(text):
    value = int(text)
    require(0 < value < 2**63 and text == str(value), f'Invalid event_id {text!r}')
    return value


def validate(output, membership_days, expected_days):
    dates = read_keyed(output, 'date', 1)
    weather = read_keyed(output, 'weather', 1)
    require(dates.keys() == {(d,) for d in expected_days}, 'Dates differ from the project window')
    require(all((values[0],) in dates for values in weather.values()), 'Orphan Weather.date')
    route = read_keyed(output, 'route', 2)
    stops = read_keyed(output, 'bus_stop', 1)
    patterns = read_keyed(output, 'route_pattern', 1)
    require(all(pair in route for pair in patterns.values()), 'Orphan Route_Pattern route')
    pattern_stops = read_keyed(output, 'route_stop', 2)
    sequences = defaultdict(list)
    for (pid, ordinal), stop_key in pattern_stops.items():
        require((pid,) in patterns and stop_key in stops, f'Orphan Route_Stop {(pid, ordinal)}')
        sequences[pid,].append(int(ordinal))
    require(sequences.keys() == patterns.keys() and all(sorted(v) == list(range(1, len(v) + 1))
                                                       for v in sequences.values()), 'Noncontiguous pattern ordinals')

    pending = set()
    daily = defaultdict(Counter)
    misses = defaultdict(Counter)
    pass_ups = read_keyed(output, 'pass_up', 1)
    require(all(tag in {('Bus Full',), ('Wheelchair Accommodation',)} for tag in pass_ups.values()),
            'Invalid pass-up type')
    pass_up_ids = {event_id(eid) for eid, in pass_ups}
    pass_up_coverage = Counter()
    pass_up_misses = defaultdict(Counter)

    with csv_rows(output, 'stop_event') as events:
        for eid, time, tag, rn, rd, stop, d, obs in events:
            value = event_id(eid)
            require(value not in pending, f'Duplicate event_id {eid}')
            require((rn, rd) in route and (stop,) in stops and (d,) in dates and (obs,) in weather,
                    f'Orphan Stop_Event FK at event {eid}')
            require(time[:10] == d and weather[obs,][0] == d and tag in {'Weekday', 'Saturday', 'Sunday'},
                    f'Invalid date or schedule type at event {eid}')
            pending.add(value)
            active_days = membership_days.get((rn, rd, stop), ())
            coverage = ('scheduled_on_event_date' if d in active_days else
                        'scheduled_in_window_only' if active_days else 'not_scheduled_in_window')
            daily[d][coverage] += 1
            if coverage != 'scheduled_on_event_date':
                misses[rn, rd, stop][coverage] += 1
            if value in pass_up_ids:
                pass_up_coverage[coverage] += 1
                if coverage != 'scheduled_on_event_date':
                    pass_up_misses[rn, rd, stop][coverage] += 1

    event_count = len(pending)
    require(pass_up_ids <= pending, 'Orphan Pass_Up event_id')
    performance_count = 0
    with csv_rows(output, 'performance') as rows:
        for eid, deviation in rows:
            value = event_id(eid)
            require(value in pending, f'Orphan or duplicate Performance event_id {eid}')
            require(-7200 <= int(deviation) <= 7200, f'Invalid deviation at event {eid}')
            pending.remove(value)
            performance_count += 1
    require(pending <= pass_up_ids, 'Unclassified events')
    counts = {'date': len(dates), 'weather': len(weather), 'route': len(route), 'bus_stop': len(stops),
              'route_pattern': len(patterns), 'route_stop': len(pattern_stops), 'stop_event': event_count,
              'performance': performance_count, 'pass_up': len(pass_ups)}
    coverage = Counter()
    for day_counts in daily.values():
        coverage.update(day_counts)
    return counts, {
        'pk_unique_fk_zero_orphans': True,
        'total_subclass_coverage': True,
        'performance_and_pass_up': len(pass_up_ids) - len(pending),
        'performance_only': event_count - len(pass_up_ids),
        'pass_up_only': len(pending),
        'events_by_gtfs_membership': dict(coverage),
        'events_by_date_and_gtfs_membership': dict(daily),
        'pass_up_subclass_by_gtfs_membership': dict(pass_up_coverage),
        'nonmatches': [{'route_stop': key, 'events': dict(misses[key]),
                        'pass_ups': dict(pass_up_misses.get(key, {}))} for key in sorted(misses)],
    }


def sha256(path):
    digest = hashlib.sha256()
    with path.open('rb') as f:
        for block in iter(lambda: f.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest()


def migrate(legacy, gtfs, output, report_path):
    require(not (output == legacy or output in legacy.parents or legacy in output.parents),
            'Output must not overlap the frozen legacy input')
    require(report_path != gtfs and report_path != legacy and legacy not in report_path.parents and
            report_path not in {output / f'{table}.csv' for table in TABLES},
            'Report must not overwrite migration inputs or output CSVs')
    legacy_routes = read_keyed(legacy, 'route', 2, legacy=True)
    legacy_stops = read_keyed(legacy, 'bus_stop', 1, legacy=True)
    legacy_memberships = read_keyed(legacy, 'route_stop', 3, legacy=True)
    observed = {(rn, rd, stop) for (rn, rd, _), (stop,) in legacy_memberships.items()}
    require(all((rn, rd) in legacy_routes and (stop,) in legacy_stops for rn, rd, stop in observed),
            'Invalid legacy Route_Stop foreign keys')
    with ZipFile(gtfs) as feed:
        pattern_days, source_names, source_stops, report = gtfs_patterns(
            feed, {rn for rn, _ in legacy_routes}, {stop for stop, in legacy_stops})
    gtfs_routes = {k: (v,) for k, v in source_names.items()}
    gtfs_stops = {(k,): v for k, v in source_stops.items()}
    # Legacy rows win on conflicts; append only new keys sourced directly from GTFS.
    output.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='.migration-', dir=output) as temp:
        stage = Path(temp)
        for name in UNCHANGED:
            shutil.copyfile(legacy / f'{name}.csv', stage / f'{name}.csv')
        for name, old, source in (('route', legacy_routes, gtfs_routes), ('bus_stop', legacy_stops, gtfs_stops)):
            if source.keys() <= old.keys():
                shutil.copyfile(legacy / f'{name}.csv', stage / f'{name}.csv')
            else:
                additions = {k: source[k] for k in sorted(source.keys() - old.keys())}
                write_keyed(stage, name, old | additions)
        membership_days, repeated = write_patterns(stage, pattern_days)
        migrate_events(legacy, stage, legacy_memberships)
        counts, validation = validate(stage, membership_days, [d.isoformat() for d in days_between(START, END)])
        files = {table: stage / f'{table}.csv' for table in TABLES}
        sizes = {table: path.stat().st_size for table, path in files.items()}
        require(sum(sizes.values()) <= MAX_BYTES, f'CSV size exceeds {MAX_BYTES} bytes')
        report.update({
            'window_inclusive': [START.isoformat(), END.isoformat()],
            'input_sha256': {'gtfs': sha256(gtfs), **{t: sha256(legacy / f'{t}.csv') for t in LEGACY}},
            'route_destination_identity': {
                'method': 'exact GTFS route_short_name and trip_headsign against the legacy route key',
                'exact_pairs': len(source_names.keys() & legacy_routes.keys()),
                'gtfs_only_pairs': sorted(source_names.keys() - legacy_routes.keys()),
                'legacy_only_pairs': sorted(legacy_routes.keys() - source_names.keys()),
            },
            'route_stop_membership': {
                'exact_memberships': len(observed & membership_days.keys()),
                'gtfs_only_memberships': sorted(membership_days.keys() - observed),
                'legacy_only_memberships': sorted(observed - membership_days.keys()),
            },
            'repeated_stop_visits': [{'pattern_id': pid, 'route': (rn, rd), 'stop': stop, 'visits': visits}
                                     for pid, rn, rd, stop, visits in repeated],
            'validation': validation,
            'outputs': {table: {'rows': counts[table], 'bytes': sizes[table], 'sha256': sha256(path)}
                        for table, path in files.items()},
            'total_csv_bytes': sum(sizes.values()),
        })
        # Publish only after all files passed validation.
        for name, path in files.items():
            path.replace(output / f'{name}.csv')
    report_path.parent.mkdir(parents=True, exist_ok=True)
    report_path.write_text(json.dumps(report, indent=2, sort_keys=True) + '\n', encoding='utf-8')
    print(f'Wrote {len(TABLES)} tables, {sum(sizes.values()):,} bytes to {output}; report: {report_path}')


def main():
    clone = Path(__file__).resolve().parents[1]
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--legacy', type=Path, default=clone.parent / 'comp-3380-transit-cleanup/normalized_csvs')
    parser.add_argument('--gtfs', type=Path, default=clone / 'sources/winnipeg-transit-gtfs-2026-12-08.zip')
    parser.add_argument('--output', type=Path, default=clone / 'data')
    parser.add_argument('--report', type=Path, default=clone / 'tools/gtfs_migration_report.json')
    args = parser.parse_args()
    migrate(args.legacy.resolve(), args.gtfs.resolve(), args.output.resolve(), args.report.resolve())


if __name__ == '__main__':
    main()
