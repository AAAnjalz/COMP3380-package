package ca.umanitoba.transit;

import java.io.FileInputStream;
import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

public class DatabaseConnection {

    private static final String CONFIG_FILE = "auth.cfg";
    
    private static final String URL =
        "jdbc:sqlserver://uranium.cs.umanitoba.ca:1433;"
        + "databaseName=cs3380;"
        + "encrypt=true;"
        + "trustServerCertificate=true;"
        + "loginTimeout=30;";

    public static Connection getConnection()
            throws SQLException, IOException {

        // Use the same explicit test target as the importer when configured.
        // A partial override must not silently fall back to the shared server.
        String url = System.getenv("TRANSIT_JDBC_URL");
        String db = System.getenv("TRANSIT_DB_NAME");
        String user = System.getenv("TRANSIT_DB_USER");
        String pass = System.getenv("TRANSIT_DB_PASSWORD");
        if (url != null || db != null || user != null || pass != null) {
            if (url == null || url.isBlank() || db == null || db.isBlank()
                    || user == null || user.isBlank() || pass == null || pass.isBlank()) {
                throw new IllegalStateException("Set all four TRANSIT_ database settings or none.");
            }
            Properties target = new Properties();
            target.setProperty("databaseName", db);
            target.setProperty("user", user);
            target.setProperty("password", pass);
            Connection conn = DriverManager.getConnection(url, target);
            if (!db.equals(conn.getCatalog())) {
                conn.close();
                throw new SQLException("Connected database does not match TRANSIT_DB_NAME.");
            }
            return conn;
        }
        Properties properties = new Properties();

        try (FileInputStream input =
                     new FileInputStream(CONFIG_FILE)) {
            properties.load(input);
        }

        String username = properties.getProperty("username");
        String password = properties.getProperty("password");

        if (username == null || password == null
                || username.trim().isEmpty()
                || password.trim().isEmpty()) {
            throw new IllegalStateException(
                    "Database credentials are missing in auth.cfg"
            );
        }

        return DriverManager.getConnection(URL, username, password);
    }
}
