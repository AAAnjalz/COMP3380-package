package ca.umanitoba.transit;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.DuplicateHeaderMode;

/** Table reset and CSV loading entry point, separate from the interactive query application. */
public final class ImportMain {
    private static final String SCHEMA = "pulokhma";
    private static final Path SCHEMA_FILE = Path.of("schema.sql");

    private static final CSVFormat HEADER_FORMAT = CSVFormat.DEFAULT.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setDuplicateHeaderMode(DuplicateHeaderMode.DISALLOW)
            .build();

    // Parents must be loaded before their foreign-key dependents.
    private static final List<Input> INPUTS = List.of(
            new Input("Route", "route.csv", "route_number, route_destination, route_name",
                    false, CsvImporter::importRoutes),
            new Input("Bus_Stop", "bus_stop.csv", "stop_number, location",
                    false, CsvImporter::importBusStops),
            new Input("[Date]", "date.csv", "[date], day_of_week, is_holiday",
                    false, CsvImporter::importDates),
            new Input("Route_Pattern", "route_pattern.csv", "pattern_id, route_number, route_destination",
                    false, CsvImporter::importRoutePatterns),
            new Input("Route_Stop", "route_stop.csv", "pattern_id, sequence_number, stop_number",
                    false, CsvImporter::importRouteStops),
            new Input("Weather", "weather.csv",
                    "observation_time, [date], temperature, dew_point, wind_chill, precip_amount, "
                            + "wind_speed, visibility, weather_type", false, CsvImporter::importWeather),
            new Input("Stop_Event", "stop_event.csv",
                    "event_id, schedule_time, schedule_type, route_number, route_destination, stop_number, "
                            + "[date], observation_time", true, CsvImporter::importStopEvents),
            new Input("Performance_Event", "performance.csv", "event_id, deviation",
                    true, CsvImporter::importPerformanceEvents),
            new Input("Pass_Up_Event", "pass_up.csv", "event_id, pass_up_type",
                    false, CsvImporter::importPassUpEvents));

    private ImportMain() {}

    public static void main(String[] args) throws IOException, SQLException {
        if (args.length == 1 && args[0].equals("--help")) {
            printUsage();
            return;
        }
        if (args.length == 1 && args[0].equals("--reset")) {
            try (Connection connection = DatabaseConnection.getConnection()) {
                resetSchema(connection);
            }
            return;
        }
        if (args.length != 2 || !(args[0].equals("--validate") || args[0].equals("--load"))) {
            throw new IllegalArgumentException(
                    "Usage: ImportMain --reset | --validate <csv-directory> | --load <csv-directory>");
        }

        Path directory = Path.of(args[1]);
        for (Input input : INPUTS) {
            input.validateHeader(directory);
        }
        System.out.println("Validated all nine CSV headers in " + directory);
        if (args[0].equals("--validate")) {
            return;
        }

        try (Connection connection = DatabaseConnection.getConnection()) {
            try (Statement statement = connection.createStatement()) {
                for (Input input : INPUTS) {
                    input.verifyColumnsExist(statement);
                }
            }

            if (getRowCount(connection, "Pass_Up_Event") > 0) {
                throw new IllegalStateException(
                        "Tables are already populated. Run --reset first to drop and recreate all tables.");
            }

            for (Input input : INPUTS) {
                if (!input.resumable && getRowCount(connection, input.table) > 0) {
                    System.out.println(input.table + " already loaded; skipping.");
                    continue;
                }
                input.loader.load(connection, directory.resolve(input.file));
            }
            System.out.println("All nine tables populated successfully.");
        }
    }

    private static void printUsage() {
        System.out.println("Usage: ImportMain --reset | --validate <csv-directory> | --load <csv-directory>");
        System.out.println("--reset    drops all existing pulokhma transit tables and creates the fresh 9-table schema.");
        System.out.println("--load     loads all nine CSVs from <csv-directory> (resumes if interrupted).");
        System.out.println("--validate checks the nine CSV headers offline; no database connection.");
    }

    private static void resetSchema(Connection connection) throws IOException, SQLException {
        if (!Files.isRegularFile(SCHEMA_FILE)) {
            throw new IllegalStateException("Cannot find " + SCHEMA_FILE.toAbsolutePath());
        }
        String script = Files.readString(SCHEMA_FILE, StandardCharsets.UTF_8);
        String[] batches = script.split("(?im)^\\s*GO\\s*$");
        try (Statement statement = connection.createStatement()) {
            for (String batch : batches) {
                if (!batch.isBlank()) {
                    statement.execute(batch);
                }
            }
        }
        System.out.println("Dropped old transit tables and created the fresh 9-table schema in " + SCHEMA + ".");
    }

    private static long getRowCount(Connection connection, String table) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT COUNT_BIG(*) FROM " + SCHEMA + "." + table)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    @FunctionalInterface
    private interface Loader {
        void load(Connection connection, Path file) throws IOException, SQLException;
    }

    private static final class Input {
        private final String table;
        private final String file;
        private final String columns;
        private final boolean resumable;
        private final Loader loader;

        private Input(String table, String file, String columns, boolean resumable, Loader loader) {
            this.table = table;
            this.file = file;
            this.columns = columns;
            this.resumable = resumable;
            this.loader = loader;
        }

        private void validateHeader(Path directory) throws IOException {
            Path path = directory.resolve(file);
            List<String> expected = List.of(columns.replace("[", "").replace("]", "").split(", "));
            try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8);
                 CSVParser parser = HEADER_FORMAT.parse(reader)) {
                if (!new HashSet<>(expected).equals(new HashSet<>(parser.getHeaderNames()))) {
                    throw new IllegalArgumentException("Unexpected columns in " + path
                            + ": expected " + expected + ", found " + parser.getHeaderNames());
                }
            }
        }

        private void verifyColumnsExist(Statement statement) throws SQLException {
            try (ResultSet ignored = statement.executeQuery(
                    "SELECT TOP (0) " + columns + " FROM " + SCHEMA + "." + table)) {
                // Column resolution succeeded.
            } catch (SQLException exception) {
                throw new SQLException("Schema mismatch on " + SCHEMA + "." + table
                        + ". Run ImportMain --reset (or schema.sql) first to drop old tables and create the new schema.",
                        exception);
            }
        }
    }
}
