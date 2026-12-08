
package ca.umanitoba.transit;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

public class CsvImporter {

    private static final int BATCH_SIZE = 1000;

    public static void importDates(Connection connection, Path csvFile)
            throws IOException, SQLException {

        
        try (PreparedStatement check = connection.prepareStatement(
                "SELECT COUNT_BIG(*) FROM pulokhma.[Date]");
             ResultSet result = check.executeQuery()) {

            result.next();

            if (result.getLong(1) > 0) {
                throw new IllegalStateException(
                        "Date table is not empty. Import cancelled."
                );
            }
        }

        String sql =
                "INSERT INTO pulokhma.[Date] "
                + "([date], day_of_week, is_holiday) "
                + "VALUES (?, ?, ?)";

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .build();

        int inserted = 0;

        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);

        try (BufferedReader reader =
                     Files.newBufferedReader(csvFile, StandardCharsets.UTF_8);
             CSVParser parser = format.parse(reader);
             PreparedStatement statement =
                     connection.prepareStatement(sql)) {

            
            if (!parser.getHeaderMap().keySet().containsAll(
                    java.util.Arrays.asList(
                            "date", "day_of_week", "is_holiday"))) {
                throw new IllegalArgumentException(
                        "Unexpected columns in date.csv: "
                                + parser.getHeaderMap().keySet()
                );
            }

            for (CSVRecord record : parser) {

                LocalDate date = LocalDate.parse(record.get("date"));
                String dayOfWeek = record.get("day_of_week");

                String holidayValue = record.get("is_holiday");

                if (!holidayValue.equals("0")
                        && !holidayValue.equals("1")) {
                    throw new IllegalArgumentException(
                            "Invalid is_holiday value at CSV row "
                                    + record.getRecordNumber()
                    );
                }

                statement.setDate(1, Date.valueOf(date));
                statement.setString(2, dayOfWeek);
                statement.setBoolean(3, holidayValue.equals("1"));

                statement.addBatch();
                inserted++;

                if (inserted % BATCH_SIZE == 0) {
                    statement.executeBatch();
                }
            }

            
            statement.executeBatch();

            connection.commit();

            System.out.println(
                    "Date import completed. Rows inserted: " + inserted
            );

        } catch (IOException | SQLException | RuntimeException e) {

            connection.rollback();
            throw e;

        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }

    public static void importWeather(Connection connection, Path csvFile)
            throws IOException, SQLException {

        
        try (java.sql.Statement check = connection.createStatement();
            ResultSet result = check.executeQuery(
                    "SELECT COUNT_BIG(*) FROM pulokhma.Weather")) {

            result.next();

            if (result.getLong(1) > 0) {
                throw new IllegalStateException(
                        "Weather table is not empty. Import cancelled.");
            }
        }

        String sql =
                "INSERT INTO pulokhma.Weather "
                + "(observation_time, [date], temperature, dew_point, "
                + "wind_chill, precip_amount, wind_speed, visibility, weather_type) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .build();

        int inserted = 0;
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);

        try (BufferedReader reader =
                    Files.newBufferedReader(csvFile, StandardCharsets.UTF_8);
            CSVParser parser = format.parse(reader);
            PreparedStatement statement = connection.prepareStatement(sql)) {

            if (!parser.getHeaderMap().keySet().containsAll(
                    java.util.Arrays.asList(
                            "observation_time", "date", "temperature",
                            "dew_point", "wind_chill", "precip_amount",
                            "wind_speed", "visibility", "weather_type"))) {

                throw new IllegalArgumentException(
                        "Unexpected columns in weather.csv: "
                                + parser.getHeaderMap().keySet());
            }

            for (CSVRecord record : parser) {

                
                LocalDateTime observationTime =
                        LocalDateTime.parse(
                                record.get("observation_time").replace(" ", "T"));

                LocalDate weatherDate =
                        LocalDate.parse(record.get("date"));

                statement.setTimestamp(
                        1, Timestamp.valueOf(observationTime));

                statement.setDate(
                        2, Date.valueOf(weatherDate));

                
                setNullableDecimal(statement, 3, record.get("temperature"));
                setNullableDecimal(statement, 4, record.get("dew_point"));
                setNullableDecimal(statement, 5, record.get("wind_chill"));
                setNullableDecimal(statement, 6, record.get("precip_amount"));
                setNullableDecimal(statement, 7, record.get("wind_speed"));
                setNullableDecimal(statement, 8, record.get("visibility"));

                
                String weatherType = record.get("weather_type");

                if (weatherType == null || weatherType.trim().isEmpty()) {
                    statement.setNull(9, Types.VARCHAR);
                } else {
                    statement.setString(9, weatherType);
                }

                statement.addBatch();
                inserted++;

                if (inserted % BATCH_SIZE == 0) {
                    statement.executeBatch();
                }
            }

            
            statement.executeBatch();

            connection.commit();

            System.out.println(
                    "Weather import completed. Rows inserted: " + inserted);

        } catch (IOException | SQLException | RuntimeException e) {

            connection.rollback();
            throw e;

        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }


    
    private static void setNullableDecimal(
            PreparedStatement statement,
            int parameterIndex,
            String value) throws SQLException {

        if (value == null || value.trim().isEmpty()) {
            statement.setNull(parameterIndex, Types.DECIMAL);
        } else {
            statement.setBigDecimal(
                    parameterIndex, new BigDecimal(value));
        }
    }
    
    public static void importRoutes(Connection connection, Path csvFile)
            throws IOException, SQLException {

        String checkSql = "SELECT COUNT_BIG(*) FROM pulokhma.Route";

        try (PreparedStatement check = connection.prepareStatement(checkSql);
            ResultSet result = check.executeQuery()) {

            result.next();

            if (result.getLong(1) > 0) {
                throw new IllegalStateException(
                        "Route table is not empty. Import cancelled.");
            }
        }

        String sql =
                "INSERT INTO pulokhma.Route "
                + "(route_number, route_destination, route_name) "
                + "VALUES (?, ?, ?)";

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .build();

        int inserted = 0;
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);

        try (BufferedReader reader =
                    Files.newBufferedReader(csvFile, StandardCharsets.UTF_8);
            CSVParser parser = format.parse(reader);
            PreparedStatement statement = connection.prepareStatement(sql)) {

            if (!parser.getHeaderMap().keySet().containsAll(
                    java.util.Arrays.asList(
                            "route_number",
                            "route_destination",
                            "route_name"))) {

                throw new IllegalArgumentException(
                        "Unexpected columns in route.csv: "
                        + parser.getHeaderMap().keySet());
            }

            for (CSVRecord record : parser) {
                statement.setString(1, record.get("route_number"));
                statement.setString(2, record.get("route_destination"));
                statement.setString(3, record.get("route_name"));

                statement.addBatch();
                inserted++;

                if (inserted % BATCH_SIZE == 0) {
                    statement.executeBatch();
                }
            }

            statement.executeBatch();
            connection.commit();

            System.out.println(
                    "Route import completed. Rows inserted: " + inserted);

        } catch (IOException | SQLException | RuntimeException e) {
            connection.rollback();
            throw e;

        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }
    
    public static void importBusStops(Connection connection, Path csvFile)
            throws IOException, SQLException {

        String checkSql = "SELECT COUNT_BIG(*) FROM pulokhma.Bus_Stop";

        try (PreparedStatement check = connection.prepareStatement(checkSql);
            ResultSet result = check.executeQuery()) {

            result.next();

            if (result.getLong(1) > 0) {
                throw new IllegalStateException(
                        "Bus_Stop table is not empty. Import cancelled.");
            }
        }

        String sql =
                "INSERT INTO pulokhma.Bus_Stop "
                + "(stop_number, location) "
                + "VALUES (?, ?)";

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .build();

        int inserted = 0;
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);

        try (BufferedReader reader =
                    Files.newBufferedReader(csvFile, StandardCharsets.UTF_8);
            CSVParser parser = format.parse(reader);
            PreparedStatement statement = connection.prepareStatement(sql)) {

            if (!parser.getHeaderMap().keySet().containsAll(
                    java.util.Arrays.asList("stop_number", "location"))) {

                throw new IllegalArgumentException(
                        "Unexpected columns in bus_stop.csv: "
                        + parser.getHeaderMap().keySet());
            }

            for (CSVRecord record : parser) {

                int stopNumber = Integer.parseInt(
                        record.get("stop_number"));

                String location = record.get("location");

                statement.setInt(1, stopNumber);
                statement.setString(2, location);

                statement.addBatch();
                inserted++;

                if (inserted % BATCH_SIZE == 0) {
                    statement.executeBatch();
                }
            }

            statement.executeBatch();
            connection.commit();

            System.out.println(
                    "Bus_Stop import completed. Rows inserted: " + inserted);

        } catch (IOException | SQLException | RuntimeException e) {
            connection.rollback();
            throw e;

        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }


    public static void importRoutePatterns(Connection connection, Path csvFile)
            throws IOException, SQLException {

        importPatternRows(connection, csvFile, "Route_Pattern",
                "pattern_id, route_number, route_destination",
                (statement, record) -> {
                    statement.setInt(1, Integer.parseInt(record.get("pattern_id")));
                    statement.setString(2, record.get("route_number"));
                    statement.setString(3, record.get("route_destination"));
                });
    }

    public static void importRouteStops(Connection connection, Path csvFile)
            throws IOException, SQLException {

        importPatternRows(connection, csvFile, "Route_Stop",
                "pattern_id, sequence_number, stop_number",
                (statement, record) -> {
                    statement.setInt(1, Integer.parseInt(record.get("pattern_id")));
                    statement.setInt(2, Integer.parseInt(record.get("sequence_number")));
                    statement.setInt(3, Integer.parseInt(record.get("stop_number")));
                });
    }

    @FunctionalInterface
    private interface PatternRowBinder {
        void bind(PreparedStatement statement, CSVRecord record) throws SQLException;
    }

    private static void importPatternRows(Connection connection, Path csvFile,
            String table, String columns, PatternRowBinder binder)
            throws IOException, SQLException {

        String checkSql = "SELECT COUNT_BIG(*) FROM pulokhma." + table;

        try (PreparedStatement check = connection.prepareStatement(checkSql);
            ResultSet result = check.executeQuery()) {

            result.next();

            if (result.getLong(1) > 0) {
                throw new IllegalStateException(
                        table + " table is not empty. Import cancelled.");
            }
        }

        String sql = "INSERT INTO pulokhma." + table + " (" + columns + ") VALUES (?, ?, ?)";

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .build();

        int inserted = 0;
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);

        try (BufferedReader reader =
                    Files.newBufferedReader(csvFile, StandardCharsets.UTF_8);
            CSVParser parser = format.parse(reader);
            PreparedStatement statement = connection.prepareStatement(sql)) {

            if (!parser.getHeaderMap().keySet().containsAll(
                    java.util.Arrays.asList(columns.split(", ")))) {
                throw new IllegalArgumentException("Unexpected columns in " + csvFile
                        + ": " + parser.getHeaderNames());
            }

            for (CSVRecord record : parser) {
                binder.bind(statement, record);

                statement.addBatch();
                inserted++;

                if (inserted % BATCH_SIZE == 0) {
                    statement.executeBatch();
                }
            }

            statement.executeBatch();
            connection.commit();

            System.out.println(
                    table + " import completed. Rows inserted: " + inserted);

        } catch (IOException | SQLException | RuntimeException e) {
            connection.rollback();
            throw e;

        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }



    public static void importStopEvents(Connection connection, Path csvFile)
            throws IOException, SQLException {

        final int COMMIT_INTERVAL = 10000;

        
        String progressSql =
                "SELECT COUNT_BIG(*) AS total_records, "
                + "MAX(event_id) AS max_event_id "
                + "FROM pulokhma.Stop_Event";

        long lastImportedId = 0;

        try (PreparedStatement check =
                    connection.prepareStatement(progressSql);
            ResultSet result = check.executeQuery()) {

            result.next();

            long existingCount = result.getLong("total_records");
            long maxId = result.getLong("max_event_id");

            if (existingCount > 0) {

                
                if (existingCount != maxId) {
                    throw new IllegalStateException(
                            "Stop_Event contains gaps or unexpected IDs. "
                            + "Cannot safely resume.");
                }

                lastImportedId = maxId;

                System.out.println(
                        "Resuming after event ID: " + lastImportedId);
            } else {
                System.out.println("Starting a new Stop_Event import.");
            }
        }

        String sql =
                "INSERT INTO pulokhma.Stop_Event "
                + "(event_id, schedule_time, schedule_type, "
                + "route_number, route_destination, stop_number, "
                + "[date], observation_time) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .build();

        long insertedThisRun = 0;
        long expectedNextId = lastImportedId + 1;
        int pendingRecords = 0;

        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);

        try (BufferedReader reader =
                    Files.newBufferedReader(csvFile, StandardCharsets.UTF_8);
            CSVParser parser = format.parse(reader);
            PreparedStatement statement = connection.prepareStatement(sql)) {

            if (!parser.getHeaderMap().keySet().containsAll(
                    java.util.Arrays.asList(
                            "event_id",
                            "schedule_time",
                            "schedule_type",
                            "route_number",
                            "route_destination",
                            "stop_number",
                            "date",
                            "observation_time"))) {

                throw new IllegalArgumentException(
                        "Unexpected columns in stop_event.csv: "
                        + parser.getHeaderMap().keySet());
            }

            for (CSVRecord record : parser) {

                long eventId = Long.parseLong(record.get("event_id"));

                
                if (eventId <= lastImportedId) {
                    continue;
                }

                
                if (eventId != expectedNextId) {
                    throw new IllegalArgumentException(
                            "Unexpected event ID. Expected "
                            + expectedNextId + " but found " + eventId);
                }

                statement.setLong(1, eventId);

                statement.setTimestamp(
                        2, Timestamp.valueOf(record.get("schedule_time")));

                statement.setString(
                        3, record.get("schedule_type"));

                statement.setString(
                        4, record.get("route_number"));

                statement.setString(
                        5, record.get("route_destination"));

                statement.setInt(
                        6, Integer.parseInt(record.get("stop_number")));

                statement.setDate(
                        7, Date.valueOf(record.get("date")));

                statement.setTimestamp(
                        8, Timestamp.valueOf(record.get("observation_time")));

                statement.addBatch();

                insertedThisRun++;
                pendingRecords++;
                expectedNextId++;

                
                if (pendingRecords >= BATCH_SIZE) {
                    statement.executeBatch();
                    pendingRecords = 0;
                }

                
                if (insertedThisRun % COMMIT_INTERVAL == 0) {

                    if (pendingRecords > 0) {
                        statement.executeBatch();
                        pendingRecords = 0;
                    }

                    connection.commit();

                    System.out.printf(
                            "Committed %,d new records. Last event ID: %,d%n",
                            insertedThisRun, eventId);
                }
            }

            
            if (pendingRecords > 0) {
                statement.executeBatch();
            }

            connection.commit();

            System.out.printf(
                    "Stop_Event import completed. "
                    + "New rows inserted: %,d. Total event IDs reached: %,d%n",
                    insertedThisRun, expectedNextId - 1);

        } catch (IOException | SQLException | RuntimeException e) {

            connection.rollback();

            System.err.println(
                    "Import interrupted. The last committed event ID was "
                    + (expectedNextId - 1
                    - (insertedThisRun % COMMIT_INTERVAL))
                    + ". You can run the importer again to resume.");

            throw e;

        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }


    public static void importPerformanceEvents(
            Connection connection, Path csvFile)
            throws IOException, SQLException {

        final int COMMIT_INTERVAL = 10000;

        
        String progressSql =
                "SELECT COUNT_BIG(*) AS total_records, "
                + "MAX(event_id) AS max_event_id "
                + "FROM pulokhma.Performance_Event";

        long lastImportedId = 0;

        try (PreparedStatement check =
                    connection.prepareStatement(progressSql);
            ResultSet result = check.executeQuery()) {

            result.next();

            long existingCount = result.getLong("total_records");
            long maxId = result.getLong("max_event_id");

            if (existingCount > 0) {

                
                if (existingCount != maxId) {
                    throw new IllegalStateException(
                            "Performance_Event contains gaps. "
                            + "Cannot safely resume.");
                }

                lastImportedId = maxId;

                System.out.println(
                        "Resuming after event ID: " + lastImportedId);

            } else {
                System.out.println(
                        "Starting a new Performance_Event import.");
            }
        }

        String sql =
                "INSERT INTO pulokhma.Performance_Event "
                + "(event_id, deviation) VALUES (?, ?)";

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .build();

        long insertedThisRun = 0;
        long previousEventId = 0;
        int pendingRecords = 0;

        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);

        try (BufferedReader reader =
                    Files.newBufferedReader(csvFile, StandardCharsets.UTF_8);
            CSVParser parser = format.parse(reader);
            PreparedStatement statement = connection.prepareStatement(sql)) {

            if (!parser.getHeaderMap().keySet().containsAll(
                    java.util.Arrays.asList("event_id", "deviation"))) {

                throw new IllegalArgumentException(
                        "Unexpected columns in performance.csv: "
                        + parser.getHeaderMap().keySet());
            }

            for (CSVRecord record : parser) {

                long eventId = Long.parseLong(record.get("event_id"));

                
                if (eventId <= lastImportedId) {
                    continue;
                }

                
                if (eventId <= previousEventId) {
                    throw new IllegalArgumentException(
                            "Performance event IDs are not in ascending order.");
                }

                statement.setLong(1, eventId);
                statement.setInt(
                        2, Integer.parseInt(record.get("deviation")));

                statement.addBatch();

                previousEventId = eventId;
                insertedThisRun++;
                pendingRecords++;

                if (pendingRecords >= BATCH_SIZE) {
                    statement.executeBatch();
                    pendingRecords = 0;
                }

                if (insertedThisRun % COMMIT_INTERVAL == 0) {

                    if (pendingRecords > 0) {
                        statement.executeBatch();
                        pendingRecords = 0;
                    }

                    connection.commit();

                    System.out.printf(
                            "Committed %,d new records. Last event ID: %,d%n",
                            insertedThisRun, eventId);
                }
            }

            if (pendingRecords > 0) {
                statement.executeBatch();
            }

            connection.commit();

            System.out.printf(
                    "Performance_Event import completed. "
                    + "New rows inserted: %,d%n",
                    insertedThisRun);

        } catch (IOException | SQLException | RuntimeException e) {

            connection.rollback();

            System.err.println(
                    "Import interrupted. Run the importer again to resume "
                    + "from the last committed event ID.");

            throw e;

        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }


    public static void importPassUpEvents(
            Connection connection, Path csvFile)
            throws IOException, SQLException {

        String checkSql =
                "SELECT COUNT_BIG(*) FROM pulokhma.Pass_Up_Event";

        try (PreparedStatement check = connection.prepareStatement(checkSql);
            ResultSet result = check.executeQuery()) {

            result.next();

            if (result.getLong(1) > 0) {
                throw new IllegalStateException(
                        "Pass_Up_Event table is not empty. Import cancelled.");
            }
        }

        String sql =
                "INSERT INTO pulokhma.Pass_Up_Event "
                + "(event_id, pass_up_type) VALUES (?, ?)";

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .build();

        int inserted = 0;
        boolean originalAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);

        try (BufferedReader reader =
                    Files.newBufferedReader(csvFile, StandardCharsets.UTF_8);
            CSVParser parser = format.parse(reader);
            PreparedStatement statement = connection.prepareStatement(sql)) {

            if (!parser.getHeaderMap().keySet().containsAll(
                    java.util.Arrays.asList("event_id", "pass_up_type"))) {

                throw new IllegalArgumentException(
                        "Unexpected columns in pass_up.csv: "
                        + parser.getHeaderMap().keySet());
            }

            for (CSVRecord record : parser) {

                long eventId = Long.parseLong(record.get("event_id"));
                String passUpType = record.get("pass_up_type");

                if (!passUpType.equals("Bus Full")
                        && !passUpType.equals("Wheelchair Accommodation")) {

                    throw new IllegalArgumentException(
                            "Invalid pass_up_type at CSV row "
                            + record.getRecordNumber() + ": " + passUpType);
                }

                statement.setLong(1, eventId);
                statement.setString(2, passUpType);

                statement.addBatch();
                inserted++;

                if (inserted % BATCH_SIZE == 0) {
                    statement.executeBatch();
                }
            }

            statement.executeBatch();
            connection.commit();

            System.out.println(
                    "Pass_Up_Event import completed. Rows inserted: "
                    + inserted);

        } catch (IOException | SQLException | RuntimeException e) {

            connection.rollback();
            throw e;

        } finally {
            connection.setAutoCommit(originalAutoCommit);
        }
    }

}
