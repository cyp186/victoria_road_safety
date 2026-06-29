package app;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Class for Managing the JDBC Connection to a SQLLite Database.
 * Allows SQL queries to be used with the SQLLite Databse in Java.
 *
 * @author Chanyong Park, email: s4021263@rmit.edu.vn
 * @author Vedant Goel, email: santha.sumanasekara@rmit.edu.au
 */
public class JDBCConnection {

    private static final String DB_FILE = "database/Road_Accidents v2.0.db";

    // Name of database file (contained in database folder)
    public static final String DATABASE = resolveDatabaseUrl();

    private static String resolveDatabaseUrl() {
        Path db = findDatabase(Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize());
        if (db != null) {
            return "jdbc:sqlite:" + db;
        }
        return "jdbc:sqlite:" + DB_FILE;
    }

    private static Path findDatabase(Path start) {
        for (Path dir = start; dir != null; dir = dir.getParent()) {
            Path direct = dir.resolve(DB_FILE);
            if (Files.exists(direct)) {
                return direct;
            }

            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, Files::isDirectory)) {
                for (Path child : stream) {
                    Path nested = child.resolve(DB_FILE);
                    if (Files.exists(nested)) {
                        return nested;
                    }
                }
            } catch (IOException ignored) {
            }

            Path parent = dir.getParent();
            if (parent == null || parent.equals(dir)) {
                break;
            }
        }
        return null;
    }

    /**
     * This creates a JDBC Object so we can keep talking to the database
     */
    public JDBCConnection() {
        System.out.println("Created JDBC Connection Object");
    }

    // TODO: Keep adding more methods here to complete your milestone assessments
}
