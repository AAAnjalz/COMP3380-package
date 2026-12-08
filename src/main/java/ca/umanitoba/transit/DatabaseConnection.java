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
