package ca.umanitoba.transit;

import java.sql.*;
import java.util.Scanner;
import java.util.ArrayList;
import java.util.InputMismatchException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

public class Main {

    public static void main(String[] args) throws Exception {

        Scanner scanner = new Scanner(System.in);
        Connection conn = DatabaseConnection.getConnection();

        System.out.println("Connected to SQL Server!");

        while (true) {
            System.out.println("\n===== Winnipeg Transit Analytics =====\n");
            System.out.println("1. Which routes run latest on average?");
            System.out.println("2. How does weather affect punctuality?");
            System.out.println("3. Are holidays and weekends different?");
            System.out.println("4. When during the day does a route fall behind?");
            System.out.println("5. Do pass-ups rise in certain weather?");
            System.out.println("6. Which stops see the most pass-ups?");
            System.out.println("7. Which routes are worse than the system average?");
            System.out.println("8. Stops of a route pattern in order");
            System.out.println("9. Late departures that also recorded a pass-up");
            System.out.println("10. Daily dashboard of weather, delay and pass-ups");
            System.out.println("11. Which routes have the most wheelchair-accommodation pass-ups?");
            System.out.println("12. What were the weather conditions on a chosen day?");
            System.out.println("13. Which stops for a route and destination have the greatest average delay?");
            System.out.println("0. Exit");
            System.out.println();
            System.out.print("Enter your choice: \n");

            
            int choice = 0;
            boolean validInput = false;
            while(!validInput){
                try{
                    choice = scanner.nextInt();
                    validInput = true;
                }catch(InputMismatchException e){
                    System.out.print("Invalid input. Enter a number: ");
                    scanner.nextLine();
                }
            }


            try {
                switch (choice) {
                    case 1:
                        query1(conn, scanner);
                        break;
                    case 2:
                        query2(conn, scanner);
                        break;
                    case 3:
                        query3(conn, scanner);
                        break;
                    case 4:
                        query4(conn, scanner);
                        break;
                    case 5:
                        query5(conn, scanner);
                        break;
                    case 6:
                        query6(conn, scanner);
                        break;
                    case 7:
                        query7(conn);
                        break;
                    case 8:
                        query8(conn, scanner);
                        break;
                    case 9:
                        query9(conn, scanner);
                        break;
                    case 10:
                        query10(conn, scanner);
                        break;
                    case 11:
                        query11(conn);
                        break;
                    case 12:
                        query12(conn, scanner);
                        break;
                    case 13:
                        query13(conn, scanner);
                        break;

                    case 0:
                        conn.close();
                        scanner.close();
                        return;

                    default:
                        System.out.println("Invalid choice.");
                }
            } catch (SQLException e) {
                System.out.println("Database error while executing query " + choice + ": " + e.getMessage());
            }
        }
    }

private static void query1(Connection conn, Scanner scanner)
        throws SQLException {

    int topN = 0;
    int minDepartures = 0;
    boolean validInput = false;

    while (!validInput) {
        System.out.print("Enter number of routes to display: ");

    try {
        topN = scanner.nextInt();

        if (topN > 0) {
            validInput = true;
        } else {
            System.out.println("Enter a positive number.");
        }
    } catch (InputMismatchException e) {
        System.out.println("Invalid input. Enter an integer.");
        scanner.nextLine();
    }
}

validInput = false;

while (!validInput) {
    System.out.print("Enter minimum departures: ");

    try {
        minDepartures = scanner.nextInt();

        if (minDepartures >= 0) {
            validInput = true;
        } else {
            System.out.println("Enter a non-negative number.");
        }
    } catch (InputMismatchException e) {
        System.out.println("Invalid input. Enter an integer.");
        scanner.nextLine();
    }
}

    String sql = "SELECT TOP (?) r.route_number, r.route_destination, "
        + "r.route_name, COUNT(*) AS departures, "
        + "AVG(CAST(p.deviation AS FLOAT)) AS avg_deviation_sec "
        + "FROM pulokhma.Stop_Event e "
        + "JOIN pulokhma.Performance_Event p ON e.event_id = p.event_id "
        + "JOIN pulokhma.Route r ON r.route_number = e.route_number "
        + "AND r.route_destination = e.route_destination "
        + "GROUP BY r.route_number, r.route_destination, r.route_name "
        + "HAVING COUNT(*) >= ? "
        + "ORDER BY avg_deviation_sec DESC";

    PreparedStatement stmt = conn.prepareStatement(sql);

    stmt.setInt(1, topN);
    stmt.setInt(2, minDepartures);

    ResultSet rs = stmt.executeQuery();

    while (rs.next()) {
        System.out.printf("%s | %s | %s | %d departures | %.2f seconds%n",
                rs.getString("route_number"),
                rs.getString("route_destination"),
                rs.getString("route_name"),
                rs.getInt("departures"),
                rs.getDouble("avg_deviation_sec"));
    }

    rs.close();
    stmt.close();
}

private static void query2(Connection conn, Scanner scanner)
        throws SQLException {

    scanner.nextLine();

    System.out.print("Enter route number (blank for all routes): ");
    String routeNumber = scanner.nextLine().trim();

    int minDepartures = 0;
    boolean validInput = false;

    while (!validInput) {
        System.out.print("Enter minimum departures: ");

    try {
        minDepartures = scanner.nextInt();

        if (minDepartures >= 0) {
            validInput = true;
        } else {
            System.out.println("Enter a non-negative number.");
        }

    } catch (InputMismatchException e) {
        System.out.println("Invalid input. Enter an integer.");
        scanner.nextLine();
    }
}

    String sql = "SELECT w.weather_type, COUNT(*) AS departures, "
            + "AVG(CAST(p.deviation AS FLOAT)) AS avg_deviation_sec, "
            + "AVG(CAST(ABS(p.deviation) AS FLOAT)) AS avg_abs_deviation_sec "
            + "FROM pulokhma.Stop_Event e "
            + "JOIN pulokhma.Performance_Event p ON e.event_id = p.event_id "
            + "JOIN pulokhma.Weather w ON w.observation_time = e.observation_time "
            + "WHERE (? IS NULL OR e.route_number = ?) "
            + "GROUP BY w.weather_type "
            + "HAVING COUNT(*) >= ? "
            + "ORDER BY avg_abs_deviation_sec DESC";

    PreparedStatement stmt = conn.prepareStatement(sql);

    if (routeNumber.isEmpty()) {
        stmt.setNull(1, Types.VARCHAR);
        stmt.setNull(2, Types.VARCHAR);
    } else {
        stmt.setString(1, routeNumber);
        stmt.setString(2, routeNumber);
    }

    stmt.setInt(3, minDepartures);

    ResultSet rs = stmt.executeQuery();


    while (rs.next()) {

        System.out.printf("%s | %d departures | Avg deviation: %.2f sec | Avg absolute deviation: %.2f sec%n",
                rs.getString("weather_type"),
                rs.getInt("departures"),
                rs.getDouble("avg_deviation_sec"),
                rs.getDouble("avg_abs_deviation_sec"));
    }

    rs.close();
    stmt.close();
}

private static void query3(Connection conn, Scanner scanner)
        throws SQLException {

    scanner.nextLine();

    String routeNumber = "";
    boolean validInput = false;

    while (!validInput) {
        System.out.print("Enter route number (blank for all routes): ");
        routeNumber = scanner.nextLine().trim();

        if (routeNumber.isEmpty()) {
            validInput = true;
        } else {
            String checkSql = "SELECT route_number FROM pulokhma.Route "
                    + "WHERE route_number = ?";

            try (PreparedStatement checkStmt = conn.prepareStatement(checkSql)) {
                checkStmt.setString(1, routeNumber);

                try (ResultSet checkRs = checkStmt.executeQuery()) {
                    if (checkRs.next()) {
                        validInput = true;
                    } else {
                        System.out.println("Invalid route number. Try again.");
                    }
                }
            }
        }
    }

    String sql = "SELECT d.day_of_week, d.is_holiday, "
            + "COUNT(*) AS departures, "
            + "AVG(CAST(p.deviation AS FLOAT)) AS avg_deviation_sec "
            + "FROM pulokhma.Stop_Event e "
            + "JOIN pulokhma.Performance_Event p ON e.event_id = p.event_id "
            + "JOIN pulokhma.[Date] d ON d.[date] = e.[date] "
            + "WHERE (? IS NULL OR e.route_number = ?) "
            + "GROUP BY d.day_of_week, d.is_holiday "
            + "ORDER BY avg_deviation_sec DESC";

    PreparedStatement stmt = conn.prepareStatement(sql);

    if (routeNumber.isEmpty()) {
        stmt.setNull(1, Types.VARCHAR);
        stmt.setNull(2, Types.VARCHAR);
    } else {
        stmt.setString(1, routeNumber);
        stmt.setString(2, routeNumber);
    }

    ResultSet rs = stmt.executeQuery();

    if (!routeNumber.isEmpty()) {
        System.out.println("\nFor route: " + routeNumber);
    }

    boolean found = false;

    while (rs.next()) {
        found = true;

        System.out.printf("%s | Holiday: %s | %d departures | Avg deviation: %.2f sec%n",
                rs.getString("day_of_week"),
                rs.getBoolean("is_holiday") ? "Yes" : "No",
                rs.getInt("departures"),
                rs.getDouble("avg_deviation_sec"));
    }

    if (!found) {
        System.out.println("No performance records found.");
    }

    rs.close();
    stmt.close();
}

private static void query4(Connection conn, Scanner scanner)
        throws SQLException {

    scanner.nextLine();

    String routesSql = "SELECT DISTINCT route_number "
            + "FROM pulokhma.Route ORDER BY route_number";

    Statement routeStmt = conn.createStatement();
    ResultSet routes = routeStmt.executeQuery(routesSql);

    ArrayList<String> availableRoutes = new ArrayList<>();

    System.out.println("Available routes:");

    while (routes.next()) {
        String route = routes.getString("route_number");
        availableRoutes.add(route);
        System.out.print(route + " ");
    }

    routes.close();
    routeStmt.close();

    if (availableRoutes.isEmpty()) {
        System.out.println("No routes found.");
        return;
    }

    // Validate route number
    String routeNumber = "";
    boolean validInput = false;

    while (!validInput) {
        System.out.print("\nEnter route number: ");
        routeNumber = scanner.nextLine().trim();

        if (availableRoutes.contains(routeNumber)) {
            validInput = true;
        } else {
            System.out.println("Invalid route number. Try again.");
        }
    }

    String sql = "SELECT DATEPART(HOUR, e.schedule_time) AS hour_of_day, "
            + "COUNT(*) AS departures, "
            + "AVG(CAST(p.deviation AS FLOAT)) AS avg_deviation_sec "
            + "FROM pulokhma.Stop_Event e "
            + "JOIN pulokhma.Performance_Event p ON e.event_id = p.event_id "
            + "WHERE e.route_number = ? "
            + "GROUP BY DATEPART(HOUR, e.schedule_time) "
            + "ORDER BY hour_of_day";

    PreparedStatement stmt = conn.prepareStatement(sql);

    stmt.setString(1, routeNumber);

    ResultSet rs = stmt.executeQuery();

    boolean found = false;

    while (rs.next()) {
        found = true;

        System.out.printf("%02d:00 | %d departures | Avg deviation: %.2f sec%n",
                rs.getInt("hour_of_day"),
                rs.getInt("departures"),
                rs.getDouble("avg_deviation_sec"));
    }

    if (!found) {
        System.out.println("No performance records found for this route.");
    }

    rs.close();
    stmt.close();
}

private static void query5(Connection conn, Scanner scanner)
        throws SQLException {

    int choice = 0;
    boolean validInput = false;

    System.out.println("0. All pass-up types");
    System.out.println("1. Bus Full");
    System.out.println("2. Wheelchair Accommodation");

    while (!validInput) {
        System.out.print("Enter your choice: ");

        try {
            choice = scanner.nextInt();

            if (choice >= 0 && choice <= 2) {
                validInput = true;
            } else {
                System.out.println("Invalid choice. Enter 0, 1 or 2.");
            }

        } catch (InputMismatchException e) {
            System.out.println("Invalid input. Enter an integer.");
            scanner.nextLine();
        }
    }

    String passUpType;

    switch (choice) {
        case 1:
            passUpType = "Bus Full";
            break;
        case 2:
            passUpType = "Wheelchair Accommodation";
            break;
        default:
            passUpType = "";
            break;
    }

    String sql = "SELECT w.weather_type, COUNT(*) AS pass_ups, "
            + "COUNT(*) * 1.0 / hrs.hours_observed AS pass_ups_per_hour "
            + "FROM pulokhma.Stop_Event e "
            + "JOIN pulokhma.Pass_Up_Event p ON e.event_id = p.event_id "
            + "JOIN pulokhma.Weather w ON w.observation_time = e.observation_time "
            + "JOIN (SELECT weather_type, COUNT(*) AS hours_observed "
            + "FROM pulokhma.Weather GROUP BY weather_type) hrs "
            + "ON hrs.weather_type = w.weather_type "
            + "WHERE (? IS NULL OR p.pass_up_type = ?) "
            + "GROUP BY w.weather_type, hrs.hours_observed "
            + "ORDER BY pass_ups_per_hour DESC";

    PreparedStatement stmt = conn.prepareStatement(sql);

    if (passUpType.isEmpty()) {
        stmt.setNull(1, Types.VARCHAR);
        stmt.setNull(2, Types.VARCHAR);
    } else {
        stmt.setString(1, passUpType);
        stmt.setString(2, passUpType);
    }

    ResultSet rs = stmt.executeQuery();

    boolean found = false;

    while (rs.next()) {
        found = true;

        System.out.printf("%s | %d pass-ups | %.2f pass-ups/hour%n",
                rs.getString("weather_type"),
                rs.getInt("pass_ups"),
                rs.getDouble("pass_ups_per_hour"));
    }

    if (!found) {
        System.out.println("No matching pass-up records found.");
    }

    rs.close();
    stmt.close();
}

private static void query6(Connection conn, Scanner scanner)
        throws SQLException {

    int topN = 0;
    int choice = 0;
    boolean validInput = false;

    // Validate number of stops
    while (!validInput) {
        System.out.print("Enter number of stops to display: ");

        try {
            topN = scanner.nextInt();

            if (topN > 0) {
                validInput = true;
            } else {
                System.out.println("Enter a positive number.");
            }

        } catch (InputMismatchException e) {
            System.out.println("Invalid input. Enter an integer.");
            scanner.nextLine();
        }
    }

    validInput = false;

    System.out.println("0. All pass-up types");
    System.out.println("1. Bus Full");
    System.out.println("2. Wheelchair Accommodation");

    // Validate pass-up type
    while (!validInput) {
        System.out.print("Enter your choice: ");

        try {
            choice = scanner.nextInt();

            if (choice >= 0 && choice <= 2) {
                validInput = true;
            } else {
                System.out.println("Invalid choice. Enter 0, 1 or 2.");
            }

        } catch (InputMismatchException e) {
            System.out.println("Invalid input. Enter an integer.");
            scanner.nextLine();
        }
    }

    String passUpType;

    switch (choice) {
        case 1:
            passUpType = "Bus Full";
            break;
        case 2:
            passUpType = "Wheelchair Accommodation";
            break;
        default:
            passUpType = "";
            break;
    }

    String sql = "SELECT TOP (?) b.stop_number, b.location, "
            + "COUNT(*) AS pass_ups "
            + "FROM pulokhma.Stop_Event e "
            + "JOIN pulokhma.Pass_Up_Event p ON e.event_id = p.event_id "
            + "JOIN pulokhma.Bus_Stop b ON b.stop_number = e.stop_number "
            + "WHERE (? IS NULL OR p.pass_up_type = ?) "
            + "GROUP BY b.stop_number, b.location "
            + "ORDER BY pass_ups DESC, b.stop_number";

    try (PreparedStatement stmt = conn.prepareStatement(sql)) {
        stmt.setInt(1, topN);

        if (passUpType.isEmpty()) {
            stmt.setNull(2, Types.VARCHAR);
            stmt.setNull(3, Types.VARCHAR);
        } else {
            stmt.setString(2, passUpType);
            stmt.setString(3, passUpType);
        }

        try (ResultSet rs = stmt.executeQuery()) {
            boolean found = false;

            while (rs.next()) {
                found = true;

                System.out.printf("Stop %s | %s | %d pass-ups%n",
                        rs.getString("stop_number"),
                        rs.getString("location"),
                        rs.getInt("pass_ups"));
            }

            if (!found) {
                System.out.println("No matching pass-up records found.");
            }
        }
    }
}
private static void query7(Connection conn)
        throws SQLException {

    String sql = "SELECT r.route_number, r.route_destination, "
            + "AVG(CAST(p.deviation AS FLOAT)) AS avg_deviation_sec "
            + "FROM pulokhma.Stop_Event e "
            + "JOIN pulokhma.Performance_Event p ON e.event_id = p.event_id "
            + "JOIN pulokhma.Route r ON r.route_number = e.route_number "
            + "AND r.route_destination = e.route_destination "
            + "GROUP BY r.route_number, r.route_destination "
            + "HAVING AVG(CAST(p.deviation AS FLOAT)) > "
            + "(SELECT AVG(CAST(deviation AS FLOAT)) "
            + "FROM pulokhma.Performance_Event) "
            + "ORDER BY avg_deviation_sec DESC";

    PreparedStatement stmt = conn.prepareStatement(sql);

    ResultSet rs = stmt.executeQuery();

    while (rs.next()) {
        System.out.printf("Route %s | %s | Avg deviation: %.2f sec%n",
                rs.getString("route_number"),
                rs.getString("route_destination"),
                rs.getDouble("avg_deviation_sec"));
    }

    rs.close();
    stmt.close();
}

private static void query9(Connection conn, Scanner scanner)
        throws SQLException {

    int minLateSec = 0;
    boolean validInput = false;

    while (!validInput) {
        System.out.print("Enter minimum delay in seconds: ");

        try {
            minLateSec = scanner.nextInt();

            if (minLateSec > 0) {
                validInput = true;
            } else {
                System.out.println("Enter a positive number.");
            }

        } catch (InputMismatchException e) {
            System.out.println("Invalid input. Enter an integer.");
            scanner.nextLine();
        }
    }

    String sql = "SELECT e.event_id, e.route_number, "
            + "e.route_destination, e.schedule_time, "
            + "p.deviation, pu.pass_up_type, w.weather_type "
            + "FROM pulokhma.Stop_Event e "
            + "JOIN pulokhma.Performance_Event p ON e.event_id = p.event_id "
            + "JOIN pulokhma.Pass_Up_Event pu ON e.event_id = pu.event_id "
            + "LEFT JOIN pulokhma.Weather w "
            + "ON w.observation_time = e.observation_time "
            + "WHERE p.deviation >= ? "
            + "ORDER BY p.deviation DESC";

    PreparedStatement stmt = conn.prepareStatement(sql);

    stmt.setInt(1, minLateSec);

    ResultSet rs = stmt.executeQuery();

    boolean found = false;

    while (rs.next()) {
        found = true;

        System.out.printf(
                "Event %d | Route %s | %s | %s | Delay: %d sec | %s | %s%n",
                rs.getLong("event_id"),
                rs.getString("route_number"),
                rs.getString("route_destination"),
                rs.getTimestamp("schedule_time"),
                rs.getInt("deviation"),
                rs.getString("pass_up_type"),
                rs.getString("weather_type"));
    }

    if (!found) {
        System.out.println("No matching late departures with pass-ups found.");
    }

    rs.close();
    stmt.close();
}

private static void query8(Connection conn, Scanner scanner)
        throws SQLException {

    scanner.nextLine();

    String routesSql = "SELECT DISTINCT route_number "
            + "FROM pulokhma.Route ORDER BY route_number";

    Statement routeStmt = conn.createStatement();
    ResultSet routes = routeStmt.executeQuery(routesSql);

    ArrayList<String> availableRoutes = new ArrayList<>();

    System.out.println("Available routes:");

    while (routes.next()) {
        String route = routes.getString("route_number");
        availableRoutes.add(route);
        System.out.print(route + " ");
    }

    routes.close();
    routeStmt.close();

    if (availableRoutes.isEmpty()) {
        System.out.println("No routes found.");
        return;
    }

    // Validate route number
    String routeNumber = "";
    boolean validInput = false;

    while (!validInput) {
        System.out.print("\nEnter route number: ");
        routeNumber = scanner.nextLine().trim();

        if (availableRoutes.contains(routeNumber)) {
            validInput = true;
        } else {
            System.out.println("Invalid route number. Try again.");
        }
    }

    // Display destinations for the selected route
    String destSql = "SELECT DISTINCT route_destination "
            + "FROM pulokhma.Route WHERE route_number = ? "
            + "ORDER BY route_destination";

    PreparedStatement destStmt = conn.prepareStatement(destSql);
    destStmt.setString(1, routeNumber);

    ResultSet destRs = destStmt.executeQuery();

    ArrayList<String> destinations = new ArrayList<>();

    System.out.println("Available destinations:");

    while (destRs.next()) {
        destinations.add(destRs.getString("route_destination"));

        System.out.println(destinations.size() + ". "
                + destRs.getString("route_destination"));
    }

    destRs.close();
    destStmt.close();

    if (destinations.isEmpty()) {
        System.out.println("No destinations found.");
        return;
    }

    // Validate destination choice
    int choice = 0;
    validInput = false;

    while (!validInput) {
        System.out.print("Choose destination: ");

        try {
            choice = scanner.nextInt();

            if (choice >= 1 && choice <= destinations.size()) {
                validInput = true;
            } else {
                System.out.println("Invalid destination. Try again.");
            }

        } catch (InputMismatchException e) {
            System.out.println("Invalid input. Enter an integer.");
            scanner.nextLine();
        }
    }

    String destination = destinations.get(choice - 1);

    String patternsSql = "SELECT pattern_id FROM pulokhma.Route_Pattern "
            + "WHERE route_number = ? AND route_destination = ? ORDER BY pattern_id";
    ArrayList<Integer> patternIds = new ArrayList<>();

    try (PreparedStatement stmt = conn.prepareStatement(patternsSql)) {
        stmt.setString(1, routeNumber);
        stmt.setString(2, destination);
        try (ResultSet patterns = stmt.executeQuery()) {
            while (patterns.next()) {
                patternIds.add(patterns.getInt("pattern_id"));
            }
        }
    }

    if (patternIds.isEmpty()) {
        System.out.println("No patterns found for this route and destination.");
        return;
    }

    System.out.println("Available pattern IDs: " + patternIds);
    int patternId;
    while (true) {
        System.out.print("Enter pattern ID: ");
        try {
            patternId = scanner.nextInt();
            if (patternIds.contains(patternId)) {
                break;
            }
            System.out.println("Invalid pattern ID. Choose one of the listed IDs.");
        } catch (InputMismatchException e) {
            System.out.println("Invalid input. Enter an integer.");
            scanner.nextLine();
        }
    }

    String sql = "SELECT rs.sequence_number, b.stop_number, b.location "
            + "FROM pulokhma.Route_Stop rs "
            + "JOIN pulokhma.Bus_Stop b ON b.stop_number = rs.stop_number "
            + "WHERE rs.pattern_id = ? "
            + "ORDER BY rs.sequence_number";

    try (PreparedStatement stmt = conn.prepareStatement(sql)) {
        stmt.setInt(1, patternId);
        try (ResultSet rs = stmt.executeQuery()) {
            System.out.printf("%nRoute %s | %s | Pattern %d%n", routeNumber, destination, patternId);
            if (!rs.next()) {
                System.out.println("No stops found for this pattern.");
                return;
            }

            System.out.println("Sequence | Stop | Location");
            do {
                System.out.printf("%d | Stop %s | %s%n",
                        rs.getInt("sequence_number"),
                        rs.getString("stop_number"),
                        rs.getString("location"));
            } while (rs.next());
        }
    }
}

//problematic
private static void query10(Connection conn, Scanner scanner)
        throws SQLException {

    scanner.nextLine();

    LocalDate fromDate = null;
    LocalDate toDate = null;
    boolean validInput = false;

    // Validate start date
    while (!validInput) {
        System.out.print("Enter start date (YYYY-MM-DD): ");

        try {
            fromDate = LocalDate.parse(scanner.nextLine().trim());
            validInput = true;

        } catch (DateTimeParseException e) {
            System.out.println("Invalid date. Use YYYY-MM-DD.");
        }
    }

    validInput = false;

    // Validate end date
    while (!validInput) {
        System.out.print("Enter end date (YYYY-MM-DD): ");

        try {
            toDate = LocalDate.parse(scanner.nextLine().trim());

            if (toDate.isBefore(fromDate)) {
                System.out.println("End date cannot be before start date.");
            } else {
                validInput = true;
            }

        } catch (DateTimeParseException e) {
            System.out.println("Invalid date. Use YYYY-MM-DD.");
        }
    }

    String sql = "WITH weather_daily AS ( "
            + "SELECT [date], AVG(CAST(temperature AS FLOAT)) AS avg_temp, "
            + "MIN(visibility) AS min_visibility "
            + "FROM pulokhma.Weather GROUP BY [date]), "

            + "delay_daily AS ( "
            + "SELECT e.[date], "
            + "AVG(CAST(p.deviation AS FLOAT)) AS avg_deviation_sec "
            + "FROM pulokhma.Stop_Event e "
            + "JOIN pulokhma.Performance_Event p ON e.event_id = p.event_id "
            + "GROUP BY e.[date]), "

            + "passup_daily AS ( "
            + "SELECT e.[date], COUNT(*) AS pass_ups "
            + "FROM pulokhma.Stop_Event e "
            + "JOIN pulokhma.Pass_Up_Event p ON e.event_id = p.event_id "
            + "GROUP BY e.[date]) "

            + "SELECT d.[date], d.day_of_week, d.is_holiday, "
            + "w.avg_temp, w.min_visibility, dl.avg_deviation_sec, "
            + "ISNULL(pu.pass_ups, 0) AS pass_ups "
            + "FROM pulokhma.[Date] d "
            + "LEFT JOIN weather_daily w ON w.[date] = d.[date] "
            + "LEFT JOIN delay_daily dl ON dl.[date] = d.[date] "
            + "LEFT JOIN passup_daily pu ON pu.[date] = d.[date] "
            + "WHERE d.[date] BETWEEN ? AND ? "
            + "ORDER BY d.[date]";

    PreparedStatement stmt = conn.prepareStatement(sql);

    stmt.setDate(1, Date.valueOf(fromDate));
    stmt.setDate(2, Date.valueOf(toDate));

    ResultSet rs = stmt.executeQuery();

    boolean found = false;

    while (rs.next()) {
        found = true;

        System.out.printf(
                "%s | %s | Holiday: %s | Temp: %s C | "
                + "Visibility: %s | Avg deviation: %s sec | Pass-ups: %d%n",
                rs.getDate("date"),
                rs.getString("day_of_week"),
                rs.getBoolean("is_holiday") ? "Yes" : "No",
                rs.getObject("avg_temp"),
                rs.getObject("min_visibility"),
                rs.getObject("avg_deviation_sec"),
                rs.getInt("pass_ups"));
    }

    if (!found) {
        System.out.println("No records found for the selected date range.");
    }

    rs.close();
    stmt.close();
}

private static void query11(Connection conn)
        throws SQLException {

    String sql = "SELECT e.route_number, e.route_destination, "
            + "COUNT(*) AS wheelchair_pass_ups "
            + "FROM pulokhma.Stop_Event e "
            + "JOIN pulokhma.Pass_Up_Event pu ON pu.event_id = e.event_id "
            + "WHERE pu.pass_up_type = 'Wheelchair Accommodation' "
            + "GROUP BY e.route_number, e.route_destination "
            + "ORDER BY wheelchair_pass_ups DESC";

    PreparedStatement stmt = conn.prepareStatement(sql);

    ResultSet rs = stmt.executeQuery();

    boolean found = false;

    while (rs.next()) {
        found = true;

        System.out.printf("Route %s | %s | %d wheelchair pass-ups%n",
                rs.getString("route_number"),
                rs.getString("route_destination"),
                rs.getInt("wheelchair_pass_ups"));
    }

    if (!found) {
        System.out.println("No wheelchair accommodation pass-ups found.");
    }

    rs.close();
    stmt.close();
}

private static void query12(Connection conn, Scanner scanner)
        throws SQLException {

    scanner.nextLine();

    LocalDate selectedDate = null;
    boolean validInput = false;

    while (!validInput) {
        System.out.print("Enter date (YYYY-MM-DD): ");

        try {
            selectedDate = LocalDate.parse(scanner.nextLine().trim());
            validInput = true;

        } catch (DateTimeParseException e) {
            System.out.println("Invalid date. Use YYYY-MM-DD.");
        }
    }

    String sql = "SELECT observation_time, temperature, "
            + "wind_speed, visibility, weather_type "
            + "FROM pulokhma.Weather "
            + "WHERE [date] = ? "
            + "ORDER BY observation_time";

    PreparedStatement stmt = conn.prepareStatement(sql);

    stmt.setDate(1, Date.valueOf(selectedDate));

    ResultSet rs = stmt.executeQuery();

    boolean found = false;

    while (rs.next()) {
        found = true;

        System.out.printf(
                "%s | Temp: %s C | Wind: %s km/h | Visibility: %s km | %s%n",
                rs.getTimestamp("observation_time"),
                rs.getObject("temperature"),
                rs.getObject("wind_speed"),
                rs.getObject("visibility"),
                rs.getString("weather_type"));
    }

    if (!found) {
        System.out.println("No weather records found for " + selectedDate);
    }

    rs.close();
    stmt.close();
}

private static void query13(Connection conn, Scanner scanner)
        throws SQLException {

    scanner.nextLine();

    String routesSql = "SELECT DISTINCT route_number "
            + "FROM pulokhma.Route ORDER BY route_number";

    Statement routeStmt = conn.createStatement();
    ResultSet routes = routeStmt.executeQuery(routesSql);

    ArrayList<String> availableRoutes = new ArrayList<>();

    System.out.println("Available routes:");

    while (routes.next()) {
        String route = routes.getString("route_number");
        availableRoutes.add(route);
        System.out.print(route + " ");
    }

    routes.close();
    routeStmt.close();

    if (availableRoutes.isEmpty()) {
        System.out.println("No routes found.");
        return;
    }

    // Validate route number
    String routeNumber = "";
    boolean validInput = false;

    while (!validInput) {
        System.out.print("\nEnter route number: ");
        routeNumber = scanner.nextLine().trim();

        if (availableRoutes.contains(routeNumber)) {
            validInput = true;
        } else {
            System.out.println("Invalid route number. Try again.");
        }
    }

    // Display available destinations
    String destSql = "SELECT DISTINCT route_destination "
            + "FROM pulokhma.Route WHERE route_number = ? "
            + "ORDER BY route_destination";

    PreparedStatement destStmt = conn.prepareStatement(destSql);
    destStmt.setString(1, routeNumber);

    ResultSet destRs = destStmt.executeQuery();

    ArrayList<String> destinations = new ArrayList<>();

    System.out.println("Available destinations:");

    while (destRs.next()) {
        destinations.add(destRs.getString("route_destination"));

        System.out.println(destinations.size() + ". "
                + destRs.getString("route_destination"));
    }

    destRs.close();
    destStmt.close();

    if (destinations.isEmpty()) {
        System.out.println("No destinations found.");
        return;
    }

    // Validate destination choice
    int choice = 0;
    validInput = false;

    while (!validInput) {
        System.out.print("Choose destination: ");

        try {
            choice = scanner.nextInt();

            if (choice >= 1 && choice <= destinations.size()) {
                validInput = true;
            } else {
                System.out.println("Invalid destination. Try again.");
            }

        } catch (InputMismatchException e) {
            System.out.println("Invalid input. Enter an integer.");
            scanner.nextLine();
        }
    }

    String destination = destinations.get(choice - 1);

    // Execute the main query
    String sql = "SELECT b.stop_number, b.location, COUNT(*) AS departures, "
            + "AVG(CAST(p.deviation AS FLOAT)) AS avg_deviation_sec "
            + "FROM pulokhma.Stop_Event e "
            + "JOIN pulokhma.Performance_Event p ON p.event_id = e.event_id "
            + "JOIN pulokhma.Bus_Stop b ON b.stop_number = e.stop_number "
            + "WHERE e.route_number = ? "
            + "AND e.route_destination = ? "
            + "GROUP BY b.stop_number, b.location "
            + "ORDER BY avg_deviation_sec DESC, b.stop_number";

    try (PreparedStatement stmt = conn.prepareStatement(sql)) {
        stmt.setString(1, routeNumber);
        stmt.setString(2, destination);

        try (ResultSet rs = stmt.executeQuery()) {
            boolean found = false;

            while (rs.next()) {
                found = true;

                System.out.printf(
                        "Stop %s | %s | %d departures | Avg delay: %.2f sec%n",
                        rs.getString("stop_number"),
                        rs.getString("location"),
                        rs.getInt("departures"),
                        rs.getDouble("avg_deviation_sec"));
            }

            if (!found) {
                System.out.println("No performance records found for this route and destination.");
            }
        }
    }
}
}
