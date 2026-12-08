package ca.umanitoba.transit;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.DuplicateHeaderMode;

/** Loading entry point, separate from the interactive query application. */
public final class ImportMain {
    private static final CSVFormat HEADER_FORMAT = CSVFormat.DEFAULT.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setDuplicateHeaderMode(DuplicateHeaderMode.DISALLOW)
            .build();

    // Parents must be loaded before their foreign-key dependents.
    private static final List<Input> INPUTS = List.of(
            new Input("Route", "route.csv", "route_number, route_destination, route_name",
                    CsvImporter::importRoutes),
            new Input("Bus_Stop", "bus_stop.csv", "stop_number, location",
                    CsvImporter::importBusStops),
            new Input("[Date]", "date.csv", "[date], day_of_week, is_holiday",
                    CsvImporter::importDates),
            new Input("Route_Pattern", "route_pattern.csv", "pattern_id, route_number, route_destination",
                    CsvImporter::importRoutePatterns),
            new Input("Route_Stop", "route_stop.csv", "pattern_id, sequence_number, stop_number",
                    CsvImporter::importRouteStops),
            new Input("Weather", "weather.csv",
                    "observation_time, [date], temperature, dew_point, wind_chill, precip_amount, "
                            + "wind_speed, visibility, weather_type", CsvImporter::importWeather),
            new Input("Stop_Event", "stop_event.csv",
                    "event_id, schedule_time, schedule_type, route_number, route_destination, stop_number, "
                            + "[date], observation_time", CsvImporter::importStopEvents),
            new Input("Performance_Event", "performance.csv", "event_id, deviation",
                    CsvImporter::importPerformanceEvents),
            new Input("Pass_Up_Event", "pass_up.csv", "event_id, pass_up_type",
                    CsvImporter::importPassUpEvents));

    private ImportMain() {}

    public static void main(String[] args) throws IOException, SQLException {
        if (args.length == 1 && args[0].equals("--help")) {
            System.out.println("Usage: ImportMain --validate <csv-directory> | --load <csv-directory>");
            System.out.println("--validate only checks the nine CSV headers; no database connection.");
            System.out.println("--load requires an empty v2 schema and TRANSIT_JDBC_URL, TRANSIT_DB_NAME, "
                    + "TRANSIT_DB_USER, TRANSIT_DB_PASSWORD.");
            return;
        }
        if (args.length != 2 || !(args[0].equals("--validate") || args[0].equals("--load"))) {
            throw new IllegalArgumentException("Usage: ImportMain --validate <csv-directory> | --load <csv-directory>");
        }

        Path directory = Path.of(args[1]);
        for (Input input : INPUTS) {
            input.validateHeader(directory);
        }
        System.out.println("Validated all nine CSV headers in " + directory);
        if (args[0].equals("--validate")) {
            return;
        }

        String url = requireEnvironment("TRANSIT_JDBC_URL");
        String database = requireEnvironment("TRANSIT_DB_NAME");
        Properties properties = new Properties();
        properties.setProperty("databaseName", database);
        properties.setProperty("user", requireEnvironment("TRANSIT_DB_USER"));
        properties.setProperty("password", requireEnvironment("TRANSIT_DB_PASSWORD"));
        try (Connection connection = DriverManager.getConnection(url, properties)) {
            if (!database.equals(connection.getCatalog())) {
                throw new IllegalStateException("Connected database does not match TRANSIT_DB_NAME. No rows loaded.");
            }
            try (Statement statement = connection.createStatement()) {
                for (Input input : INPUTS) {
                    input.requireEmptyTable(statement);
                }
            }
            try {
                for (Input input : INPUTS) {
                    input.loader.load(connection, directory.resolve(input.file));
                }
            } catch (IOException | SQLException | RuntimeException exception) {
                System.err.println("Some rows may already be committed. Use a fresh target for a full --load retry.");
                throw exception;
            }
        }
    }

    private static String requireEnvironment(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Set " + name + " before loading.");
        }
        return value;
    }

    @FunctionalInterface
    private interface Loader {
        void load(Connection connection, Path file) throws IOException, SQLException;
    }

    private static final class Input {
        private final String table;
        private final String file;
        private final String columns;
        private final Loader loader;

        private Input(String table, String file, String columns, Loader loader) {
            this.table = table;
            this.file = file;
            this.columns = columns;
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

        private void requireEmptyTable(Statement statement) throws SQLException {
            // Resolve every required column, not just the table name, to reject the old schema.
            try (ResultSet rows = statement.executeQuery(
                    "SELECT TOP (1) " + columns + " FROM pulokhma." + table)) {
                if (rows.next()) {
                    throw new IllegalStateException("pulokhma." + table
                            + " is not empty. Load into a fresh target; no rows loaded.");
                }
            } catch (SQLException exception) {
                throw new SQLException("Could not check pulokhma." + table
                        + ". Verify that the fresh target was initialized with the new schema.sql. No rows loaded.",
                        exception);
            }
        }
    }
}
