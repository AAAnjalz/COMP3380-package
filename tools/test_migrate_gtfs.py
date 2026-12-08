import unittest
from datetime import date

from migrate_gtfs import active_services, code_for_stop, ordered_stops


class MigrationTests(unittest.TestCase):
    def test_window_and_calendar_overrides(self):
        before, wednesday, after = (date(2026, 11, i) for i in (10, 11, 12))
        calendar = [
            {'service_id': 'normal', 'start_date': '20261110', 'end_date': '20261112',
             'tuesday': '1', 'wednesday': '1', 'thursday': '1'},
            {'service_id': 'ends_before', 'start_date': '20261001', 'end_date': '20261110',
             'tuesday': '1'},
        ]
        exceptions = [
            {'service_id': 'normal', 'date': '20261111', 'exception_type': '2'},
            {'service_id': 'exception_only', 'date': '20261111', 'exception_type': '1'},
            {'service_id': 'outside_window', 'date': '20261113', 'exception_type': '1'},
        ]
        by_day, applied = active_services(calendar, exceptions, [before, wednesday, after])
        self.assertEqual(by_day, {before: {'normal', 'ends_before'},
                                  wednesday: {'exception_only'}, after: {'normal'}})
        self.assertEqual(len(applied), 2)

    def test_order_by_sequence_with_gaps_and_repeated_stops(self):
        self.assertEqual(ordered_stops([(50, '51'), (10, '51'), (20, '52')]), ('51', '52', '51'))
        with self.assertRaisesRegex(ValueError, 'invalid GTFS stop_sequence'):
            ordered_stops([(1, '51'), (1, '52')])

    def test_public_stop_code_never_falls_back_to_stop_id(self):
        self.assertEqual(code_for_stop({'stop_code': '12345'}, '76543_merged_999'), '12345')
        with self.assertRaisesRegex(ValueError, 'No valid public stop_code'):
            code_for_stop({'stop_code': ''}, '12345')


if __name__ == '__main__':
    unittest.main()
