package dev.guayand0.economy.backend.sql;

import java.math.BigDecimal;
import dev.guayand0.economy.backend.AbstractStorageBackend;
import dev.guayand0.economy.type.StorageType;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.nio.file.Files;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

public class SqliteEconomyStorage extends AbstractStorageBackend {

    private Connection sqliteConnection;
    private PreparedStatement sqliteExistsStatement;
    private PreparedStatement sqliteCreateStatement;
    private PreparedStatement sqliteSelectBalanceStatement;
    private PreparedStatement sqliteWriteBalanceStatement;
    private PreparedStatement sqliteUpdatePlayerNameStatement;
    private PreparedStatement sqliteRegisteredAccountsStatement;
    private PreparedStatement sqliteRegisteredAccountCountStatement;
    private PreparedStatement sqliteTopBalancesStatement;

    public SqliteEconomyStorage(Plugin plugin) {
        super(plugin);
        ensureFolderExists(getTypeFolder());
        initialize();
    }

    @Override
    public StorageType getType() {
        return StorageType.SQLITE;
    }

    @Override
    protected boolean doHasAccount(UUID uuid) {
        try {
            PreparedStatement statement = getSqliteExistsStatement();
            statement.setString(1, uuid.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        } catch (SQLException exception) {
            resetSqliteConnection();
            throw new RuntimeException("Could not check player economy in SQLITE storage", exception);
        }
    }

    @Override
    protected boolean doCreateAccount(UUID uuid) {
        try {
            if (sqliteCreateStatement == null) initializeSqliteStatements();
            sqliteCreateStatement.setString(1, uuid.toString());
            return sqliteCreateStatement.executeUpdate() > 0;
        } catch (SQLException exception) {
            resetSqliteConnection();
            throw new RuntimeException("Could not create player economy in SQLITE storage", exception);
        }
    }

    @Override
    protected void doClearAccounts() {
        try (Statement statement = getSqliteConnection().createStatement()) {
            statement.executeUpdate("DELETE FROM economy");
        } catch (SQLException exception) {
            resetSqliteConnection();
            throw new RuntimeException("Could not clear economy accounts from SQLITE storage", exception);
        }
    }

    @Override
    protected void doReplaceAccounts(List<AccountBalance> accounts) {
        Connection connection = null;
        boolean originalAutoCommit = true;
        try {
            connection = getSqliteConnection();
            originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (Statement deleteStatement = connection.createStatement()) {
                deleteStatement.executeUpdate("DELETE FROM economy");
            }
            try (PreparedStatement insertStatement = connection.prepareStatement(
                    "INSERT INTO economy (uuid, player_name, balance, balance_exact) VALUES (?, ?, ?, ?)")) {
                for (AccountBalance account : accounts) {
                    insertStatement.setString(1, account.getUuid().toString());
                    if (account.getPlayerName() == null || account.getPlayerName().trim().isEmpty()) {
                        insertStatement.setNull(2, Types.VARCHAR);
                    } else {
                        insertStatement.setString(2, account.getPlayerName());
                    }
                    insertStatement.setDouble(3, account.getBalance().doubleValue());
                    insertStatement.setString(4, getExactBalanceString(account.getBalance()));
                    insertStatement.executeUpdate();
                }
            }
            connection.commit();
        } catch (Exception exception) {
            if (connection != null) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    exception.addSuppressed(rollbackException);
                }
            }
            resetSqliteConnection();
            throw new RuntimeException("Could not replace economy accounts in SQLITE storage", exception);
        } finally {
            if (connection != null) {
                try {
                    if (!connection.isClosed()) {
                        connection.setAutoCommit(originalAutoCommit);
                    }
                } catch (SQLException exception) {
                    resetSqliteConnection();
                }
            }
        }
    }

    @Override
    protected BigDecimal doGetBalance(UUID uuid) {
        try {
            PreparedStatement statement = getSqliteSelectBalanceStatement();
            statement.setString(1, uuid.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return readBalance(resultSet);
                }
            }
        } catch (SQLException exception) {
            resetSqliteConnection();
            throw new RuntimeException("Could not read player economy from SQLITE storage", exception);
        }

        doSetBalance(uuid, BigDecimal.ZERO);
        return BigDecimal.ZERO;
    }

    @Override
    protected void doSetBalance(UUID uuid, BigDecimal amount) {
        try {
            PreparedStatement statement = getSqliteWriteBalanceStatement();
            statement.setString(1, uuid.toString());
            statement.setDouble(2, amount.doubleValue());
            // Pad the integer part so equal REAL approximations sort by exact value.
            statement.setString(3, getExactBalanceString(amount));
            statement.executeUpdate();
        } catch (SQLException exception) {
            resetSqliteConnection();
            throw new RuntimeException("Could not save player economy to SQLITE storage", exception);
        }
    }

    @Override
    protected void doUpdatePlayerName(UUID uuid, String playerName) {
        try {
            PreparedStatement statement = getSqliteUpdatePlayerNameStatement();
            statement.setString(1, playerName);
            statement.setString(2, uuid.toString());
            statement.executeUpdate();
        } catch (SQLException exception) {
            resetSqliteConnection();
            throw new RuntimeException("Could not update player name in SQLITE storage", exception);
        }
    }

    @Override
    protected List<AccountBalance> doGetTopBalances(int limit) {
        if (limit <= 0) {
            return new ArrayList<>();
        }

        List<AccountBalance> topBalances = new ArrayList<>();
        try {
            PreparedStatement statement = getSqliteTopBalancesStatement();
            statement.setInt(1, limit);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    topBalances.add(new AccountBalance(
                            UUID.fromString(resultSet.getString("uuid")),
                            resultSet.getString("player_name"),
                            readBalance(resultSet)
                    ));
                }
            }
            return topBalances;
        } catch (SQLException exception) {
            resetSqliteConnection();
            throw new RuntimeException("Could not read top economy from SQLITE storage", exception);
        }
    }

    @Override
    public void close() {
        closeSqliteResources();
    }

    @Override
    protected List<AccountBalance> doGetRegisteredAccounts() {
        List<AccountBalance> accounts = new ArrayList<>();
        try {
            PreparedStatement statement = getSqliteRegisteredAccountsStatement();
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    accounts.add(new AccountBalance(
                            UUID.fromString(resultSet.getString("uuid")),
                            resultSet.getString("player_name"),
                            readBalance(resultSet)
                    ));
                }
            }
            return accounts;
        } catch (SQLException exception) {
            resetSqliteConnection();
            throw new RuntimeException("Could not read registered accounts from SQLITE storage", exception);
        }
    }

    @Override
    protected int doGetRegisteredAccountCount() {
        try {
            PreparedStatement statement = getSqliteRegisteredAccountCountStatement();
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getInt(1) : 0;
            }
        } catch (SQLException exception) {
            resetSqliteConnection();
            throw new RuntimeException("Could not count registered accounts from SQLITE storage", exception);
        }
    }

    private void initialize() {
        String sql = "CREATE TABLE IF NOT EXISTS economy (" +
                "uuid CHAR(36) PRIMARY KEY," +
                "player_name TEXT DEFAULT NULL," +
                "balance DOUBLE NOT NULL DEFAULT 0" +
                ")";

        try {
            // Legacy Paper only registers the MySQL driver through JDBC service discovery.
            Class.forName("org.sqlite.JDBC");
            try (Statement statement = getSqliteConnection().createStatement()) {
                statement.executeUpdate(sql);
                ensurePlayerNameColumn(statement);
                ensureExactBalanceColumn(statement);
                statement.executeUpdate("CREATE INDEX IF NOT EXISTS mineconomy_balance_idx ON economy (balance DESC, balance_exact DESC, uuid ASC)");
            }
            initializeSqliteStatements();
        } catch (Exception exception) {
            closeSqliteResources();
            throw new RuntimeException("Could not initialize SQLITE storage", exception);
        }
    }

    private void initializeSqliteStatements() {
        try {
            Connection connection = getSqliteConnection();
            sqliteExistsStatement = connection.prepareStatement("SELECT 1 FROM economy WHERE uuid = ? LIMIT 1");
            sqliteCreateStatement = connection.prepareStatement(
                    "INSERT OR IGNORE INTO economy (uuid, balance, balance_exact) VALUES (?, 0, '00000000000000000000')");
            sqliteSelectBalanceStatement = connection.prepareStatement("SELECT balance, balance_exact FROM economy WHERE uuid = ? LIMIT 1");
            sqliteWriteBalanceStatement = connection.prepareStatement(
                    "INSERT OR REPLACE INTO economy (uuid, balance, balance_exact, player_name) " +
                            "VALUES (?1, ?2, ?3, (SELECT player_name FROM economy WHERE uuid = ?1))"
            );
            sqliteUpdatePlayerNameStatement = connection.prepareStatement(
                    "UPDATE economy SET player_name = ? WHERE uuid = ?"
            );
            sqliteRegisteredAccountsStatement = connection.prepareStatement(
                    "SELECT uuid, player_name, balance, balance_exact FROM economy"
            );
            sqliteRegisteredAccountCountStatement = connection.prepareStatement(
                    "SELECT COUNT(*) FROM economy"
            );
            sqliteTopBalancesStatement = connection.prepareStatement(
                    "SELECT uuid, player_name, balance, balance_exact FROM economy ORDER BY balance DESC, balance_exact DESC, uuid ASC LIMIT ?"
            );
        } catch (SQLException exception) {
            throw new RuntimeException("Could not initialize SQLITE prepared statements", exception);
        }
    }

    private Connection getSqliteConnection() throws SQLException {
        if (sqliteConnection != null && !sqliteConnection.isClosed()) {
            return sqliteConnection;
        }

        closeSqliteResources();
        sqliteConnection = openSqliteConnection();
        sqliteConnection.setAutoCommit(true);

        try (Statement statement = sqliteConnection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA synchronous=NORMAL");
            statement.execute("PRAGMA temp_store=MEMORY");
            statement.execute("PRAGMA cache_size=-20000");
            statement.execute("PRAGMA busy_timeout=5000");
        }

        return sqliteConnection;
    }

    private PreparedStatement getSqliteExistsStatement() throws SQLException {
        if (sqliteExistsStatement == null || sqliteConnection.isClosed()) {
            initializeSqliteStatements();
        }
        return sqliteExistsStatement;
    }

    private PreparedStatement getSqliteSelectBalanceStatement() throws SQLException {
        if (sqliteSelectBalanceStatement == null || sqliteConnection.isClosed()) {
            initializeSqliteStatements();
        }
        return sqliteSelectBalanceStatement;
    }

    private PreparedStatement getSqliteWriteBalanceStatement() throws SQLException {
        if (sqliteWriteBalanceStatement == null || sqliteConnection.isClosed()) {
            initializeSqliteStatements();
        }
        return sqliteWriteBalanceStatement;
    }

    private PreparedStatement getSqliteUpdatePlayerNameStatement() throws SQLException {
        if (sqliteUpdatePlayerNameStatement == null || sqliteConnection.isClosed()) {
            initializeSqliteStatements();
        }
        return sqliteUpdatePlayerNameStatement;
    }

    private PreparedStatement getSqliteRegisteredAccountsStatement() throws SQLException {
        if (sqliteRegisteredAccountsStatement == null || sqliteConnection.isClosed()) {
            initializeSqliteStatements();
        }
        return sqliteRegisteredAccountsStatement;
    }

    private PreparedStatement getSqliteRegisteredAccountCountStatement() throws SQLException {
        if (sqliteRegisteredAccountCountStatement == null || sqliteConnection.isClosed()) {
            initializeSqliteStatements();
        }
        return sqliteRegisteredAccountCountStatement;
    }

    private PreparedStatement getSqliteTopBalancesStatement() throws SQLException {
        if (sqliteTopBalancesStatement == null || sqliteConnection.isClosed()) {
            initializeSqliteStatements();
        }
        return sqliteTopBalancesStatement;
    }

    private void resetSqliteConnection() {
        closeSqliteResources();
    }

    // SQLite applies REAL affinity even to numeric strings. Keep the exact decimal separately.
    private void ensureExactBalanceColumn(Statement statement) throws SQLException {
        try (ResultSet columns = statement.executeQuery("PRAGMA table_info(economy)")) {
            while (columns.next()) {
                if ("balance_exact".equalsIgnoreCase(columns.getString("name"))) return;
            }
        }
        statement.executeUpdate("ALTER TABLE economy ADD COLUMN balance_exact TEXT");
    }

    private BigDecimal readBalance(ResultSet row) throws SQLException {
        String exact = row.getString("balance_exact");
        return exact == null ? BigDecimal.valueOf(row.getDouble("balance")) : new BigDecimal(exact);
    }

    private String getExactBalanceString(BigDecimal amount) {
        String decimal = amount.toPlainString();
        int point = decimal.indexOf('.');
        int digits = point < 0 ? decimal.length() : point;
        return "0000000000000000000".substring(digits) + decimal;
    }

    private void ensurePlayerNameColumn(Statement statement) throws SQLException {
        try {
            statement.execute("ALTER TABLE economy ADD COLUMN player_name TEXT DEFAULT NULL");
        } catch (SQLException exception) {
            String message = exception.getMessage();
            if (message == null || !message.toLowerCase().contains("duplicate column")) {
                throw exception;
            }
        }
    }

    private void closeSqliteResources() {
        try {
            if (sqliteCreateStatement != null) sqliteCreateStatement.close();
        } catch (SQLException ignored) {
        }
        sqliteCreateStatement = null;
        try {
            if (sqliteExistsStatement != null) {
                sqliteExistsStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (sqliteSelectBalanceStatement != null) {
                sqliteSelectBalanceStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (sqliteWriteBalanceStatement != null) {
                sqliteWriteBalanceStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (sqliteUpdatePlayerNameStatement != null) {
                sqliteUpdatePlayerNameStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (sqliteRegisteredAccountsStatement != null) {
                sqliteRegisteredAccountsStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (sqliteRegisteredAccountCountStatement != null) {
                sqliteRegisteredAccountCountStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (sqliteTopBalancesStatement != null) {
                sqliteTopBalancesStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (sqliteConnection != null && !sqliteConnection.isClosed()) {
                sqliteConnection.close();
            }
        } catch (SQLException ignored) {
        }

        sqliteExistsStatement = null;
        sqliteSelectBalanceStatement = null;
        sqliteSelectBalanceStatement = null;
        sqliteWriteBalanceStatement = null;
        sqliteUpdatePlayerNameStatement = null;
        sqliteRegisteredAccountsStatement = null;
        sqliteRegisteredAccountCountStatement = null;
        sqliteTopBalancesStatement = null;
        sqliteConnection = null;
    }

    private Connection openSqliteConnection() throws SQLException {
        String url = "jdbc:sqlite:" + getSqliteFile().getAbsolutePath();
        String key = "org.sqlite.tmpdir";
        if (File.separatorChar != '\\' || System.getProperty(key) != null) {
            return new org.sqlite.JDBC().connect(url, new Properties());
        }

        // Windows service accounts may write to the system temp folder but cannot list it.
        File temp = new File(plugin.getDataFolder(), "sqlite-tmp");
        try {
            Files.createDirectories(temp.toPath());
        } catch (IOException e) {
            throw new SQLException("Cannot create SQLite temporary directory " + temp, e);
        }

        System.setProperty(key, temp.getAbsolutePath());
        try {
            return new org.sqlite.JDBC().connect(url, new Properties());
        } finally {
            System.getProperties().remove(key, temp.getAbsolutePath());
        }
    }

    private File getSqliteFile() {
        return new File(getTypeFolder(), "mineconomy.db");
    }
}
