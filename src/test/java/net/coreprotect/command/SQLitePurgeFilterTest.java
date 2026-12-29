package net.coreprotect.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import org.junit.jupiter.api.Test;

import net.coreprotect.database.PurgeFilter;

class SQLitePurgeFilterTest {

    @Test
    void reportsFilterFailureWithoutRemovingRowsFromTheSource() throws Exception {
        PurgeFilter filter = new PurgeFilter(0, 100, 1, null, List.of(), List.of(), List.of(), false);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE source_block (time INTEGER, wid INTEGER)");
            statement.execute("INSERT INTO source_block VALUES (50,1), (50,2), (150,1)");
            statement.execute("CREATE TABLE rebuilt_block AS SELECT * FROM source_block");
            statement.execute("CREATE TRIGGER reject_filter BEFORE DELETE ON rebuilt_block BEGIN SELECT RAISE(ABORT, 'filter failed'); END");

            SQLException failure = assertThrows(SQLException.class,
                    () -> PurgeCommand.filterRebuiltSQLiteTable(connection, "block", "rebuilt_", filter));
            assertTrue(failure.getMessage().contains("filter failed"));
            assertEquals(3, countRows(statement, "source_block"));
            assertEquals(3, countRows(statement, "rebuilt_block"));

            statement.execute("DROP TRIGGER reject_filter");
            PurgeCommand.filterRebuiltSQLiteTable(connection, "block", "rebuilt_", filter);
            assertEquals(3, countRows(statement, "source_block"));
            assertEquals(2, countRows(statement, "rebuilt_block"));
        }
    }

    private static int countRows(Statement statement, String table) throws SQLException {
        try (ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            assertTrue(rows.next());
            return rows.getInt(1);
        }
    }
}
