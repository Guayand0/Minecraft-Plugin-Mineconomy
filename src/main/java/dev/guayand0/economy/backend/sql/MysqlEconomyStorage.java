package dev.guayand0.economy.backend.sql;

import java.math.BigDecimal;
import dev.guayand0.economy.Money;
import dev.guayand0.economy.backend.AbstractStorageBackend;
import dev.guayand0.economy.type.StorageType;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public class MysqlEconomyStorage extends AbstractStorageBackend {

    private final Object mysqlLock = new Object();
    private final MysqlStorageSettings settings;
    private Connection mysqlConnection;
    private PreparedStatement mysqlSelectBalanceStatement;
    private PreparedStatement mysqlExistsStatement;
    private PreparedStatement mysqlInsertIfMissingStatement;
    private PreparedStatement mysqlCreateStatement;
    private PreparedStatement mysqlWriteBalanceStatement;
    private PreparedStatement mysqlUpdatePlayerNameStatement;
    private PreparedStatement mysqlRegisteredAccountsStatement;
    private PreparedStatement mysqlRegisteredAccountCountStatement;
    private PreparedStatement mysqlTopBalancesStatement;
    private PreparedStatement mysqlAdjustStatement;
    private final Map<String, PreparedStatement> mysqlBalanceStatementsByTable = new ConcurrentHashMap<>();
    private final Map<String, PreparedStatement> mysqlTopStatementsByTable = new ConcurrentHashMap<>();
    private volatile long lastLookupFailureLogAt;
    private volatile boolean mysqlLookupUnavailable;
    private final ThreadLocal<Boolean> retrying = new ThreadLocal<>();

    public MysqlEconomyStorage(Plugin plugin) {
        super(plugin);
        this.settings = MysqlStorageSettings.fromConfig(plugin);
        initialize();
    }

    @Override
    public StorageType getType() {
        return StorageType.MYSQL;
    }

    @Override
    protected boolean doHasAccount(UUID uuid) {
        synchronized (mysqlLock) {
            try {
                PreparedStatement statement = getMysqlExistsStatement();
                statement.setString(1, uuid.toString());
                try (ResultSet resultSet = statement.executeQuery()) {
                    return resultSet.next();
                }
            } catch (SQLException exception) {
                return retryMysqlBooleanOperation(() -> doHasAccount(uuid), exception, "Could not check player economy in MYSQL storage");
            }
        }
    }

    @Override
    protected boolean doCreateAccount(UUID uuid) {
        synchronized (mysqlLock) {
            try {
                if (mysqlCreateStatement == null) initializeMysqlStatements();
                mysqlCreateStatement.setString(1, uuid.toString());
                mysqlCreateStatement.executeUpdate();
                return true;
            } catch (SQLException exception) {
                if (exception.getErrorCode() == 1062) {
                    return false;
                }
                return retryMysqlBooleanOperation(() -> doCreateAccount(uuid), exception, "Could not create player economy account in MYSQL storage");
            }
        }
    }

    @Override
    protected BalanceChange doAdjustBalance(UUID uuid, BigDecimal amount, boolean deposit) {
        synchronized (mysqlLock) {
            if (amount.signum() == 0) return BalanceChange.SUCCESS;
            // The UPDATE evaluates the bounds against the current row on the server.
            doCreateAccount(uuid);
            try {
                return executeAdjustment(uuid, amount, deposit) ? BalanceChange.SUCCESS
                        : deposit ? BalanceChange.LIMIT_EXCEEDED : BalanceChange.INSUFFICIENT_FUNDS;
            } catch (SQLException exception) {
                resetMysqlConnection();
                throw new RuntimeException("Could not adjust MYSQL balance", exception);
            }
        }
    }

    private boolean executeAdjustment(UUID uuid, BigDecimal amount, boolean deposit) throws SQLException {
        if (mysqlAdjustStatement == null) initializeMysqlStatements();
        mysqlAdjustStatement.setBigDecimal(1, Money.MAX);
        mysqlAdjustStatement.setBigDecimal(2, deposit ? amount : amount.negate());
        mysqlAdjustStatement.setString(3, uuid.toString());
        mysqlAdjustStatement.setBigDecimal(4, Money.MAX);
        mysqlAdjustStatement.setBigDecimal(5, deposit ? BigDecimal.ZERO : amount);
        mysqlAdjustStatement.setBigDecimal(6, deposit ? Money.MAX.subtract(amount) : Money.MAX);
        return mysqlAdjustStatement.executeUpdate() > 0;
    }

    @Override
    protected BalanceChange doTransfer(UUID from, UUID to, BigDecimal amount) {
        synchronized (mysqlLock) {
            if (amount.signum() == 0) return BalanceChange.SUCCESS;
            doCreateAccount(from);
            doCreateAccount(to);
            Connection connection = null;
            try {
                connection = getMysqlConnection();
                connection.setAutoCommit(false);
                UUID first = from.toString().compareTo(to.toString()) < 0 ? from : to;
                UUID second = first.equals(from) ? to : from;
                // Acquire row locks in UUID order across all servers.
                for (UUID account : new UUID[]{first, second}) {
                    boolean deposit = account.equals(to);
                    if (!executeAdjustment(account, amount, deposit)) {
                        connection.rollback();
                        return deposit ? BalanceChange.LIMIT_EXCEEDED : BalanceChange.INSUFFICIENT_FUNDS;
                    }
                }
                connection.commit();
                return BalanceChange.SUCCESS;
            } catch (SQLException exception) {
                if (connection != null) {
                    try {
                        connection.rollback();
                    } catch (SQLException rollbackException) {
                        exception.addSuppressed(rollbackException);
                    }
                }
                resetMysqlConnection();
                throw new RuntimeException("Could not transfer MYSQL balance", exception);
            } finally {
                if (connection != null) {
                    try {
                        if (!connection.isClosed()) connection.setAutoCommit(true);
                    } catch (SQLException exception) {
                        resetMysqlConnection();
                    }
                }
            }
        }
    }

    @Override
    protected BigDecimal doGetBalance(UUID uuid) {
        synchronized (mysqlLock) {
            try {
                PreparedStatement statement = getMysqlSelectBalanceStatement();
                statement.setString(1, uuid.toString());
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next()) {
                        return resultSet.getBigDecimal("balance");
                    }
                }
            } catch (SQLException exception) {
                return retryMysqlDecimalOperation(() -> doGetBalance(uuid), exception, "Could not read player economy from MYSQL storage");
            }

            if (doCreateAccount(uuid)) return BigDecimal.ZERO;
            // Another server may have created and funded the account after the SELECT.
            try {
                PreparedStatement statement = getMysqlSelectBalanceStatement();
                statement.setString(1, uuid.toString());
                try (ResultSet row = statement.executeQuery()) {
                    if (row.next()) return row.getBigDecimal(1);
                }
                throw new SQLException("Account disappeared during lookup");
            } catch (SQLException exception) {
                return retryMysqlDecimalOperation(() -> doGetBalance(uuid), exception, "Could not read player economy from MYSQL storage");
            }
        }
    }

    @Override
    protected void doSetBalance(UUID uuid, BigDecimal amount) {
        synchronized (mysqlLock) {
            try {
                PreparedStatement statement = getMysqlWriteBalanceStatement();
                statement.setString(1, uuid.toString());
                statement.setBigDecimal(2, amount);
                statement.executeUpdate();
            } catch (SQLException exception) {
                // A failed response can follow a successful write. Replaying an
                // absolute balance could overwrite a later change from another server.
                resetMysqlConnection();
                throw new RuntimeException("Could not save player economy to MYSQL storage", exception);
            }
        }
    }

    @Override
    protected void doUpdatePlayerName(UUID uuid, String playerName) {
        synchronized (mysqlLock) {
            try {
                PreparedStatement statement = getMysqlUpdatePlayerNameStatement();
                statement.setString(1, playerName);
                statement.setString(2, uuid.toString());
                statement.executeUpdate();
            } catch (SQLException exception) {
                retryMysqlVoidOperation(() -> doUpdatePlayerName(uuid, playerName), exception, "Could not update player name in MYSQL storage");
            }
        }
    }

    @Override
    protected List<AccountBalance> doGetTopBalances(int limit) {
        synchronized (mysqlLock) {
            if (limit <= 0) {
                return new ArrayList<>();
            }

            List<AccountBalance> topBalances = new ArrayList<>();
            try {
                PreparedStatement statement = getMysqlTopBalancesStatement();
                statement.setInt(1, limit);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        UUID uuid = UUID.fromString(resultSet.getString("uuid"));
                        topBalances.add(new AccountBalance(uuid, resultSet.getString("player_name"), resultSet.getBigDecimal("balance")));
                    }
                }
                return topBalances;
            } catch (SQLException exception) {
                return retryMysqlTopOperation(() -> doGetTopBalances(limit), exception, "Could not read top economy from MYSQL storage");
            }
        }
    }

    @Override
    protected List<AccountBalance> doGetRegisteredAccounts() {
        synchronized (mysqlLock) {
            List<AccountBalance> accounts = new ArrayList<>();
            try {
                PreparedStatement statement = getMysqlRegisteredAccountsStatement();
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        UUID uuid = UUID.fromString(resultSet.getString("uuid"));
                        accounts.add(new AccountBalance(uuid, resultSet.getString("player_name"), resultSet.getBigDecimal("balance")));
                    }
                }
                return accounts;
            } catch (SQLException exception) {
                return retryMysqlTopOperation(this::doGetRegisteredAccounts, exception, "Could not read registered accounts from MYSQL storage");
            }
        }
    }

    @Override
    protected int doGetRegisteredAccountCount() {
        synchronized (mysqlLock) {
            try {
                PreparedStatement statement = getMysqlRegisteredAccountCountStatement();
                try (ResultSet resultSet = statement.executeQuery()) {
                    return resultSet.next() ? resultSet.getInt(1) : 0;
                }
            } catch (SQLException exception) {
                try {
                    resetMysqlConnection();
                    PreparedStatement statement = getMysqlRegisteredAccountCountStatement();
                    try (ResultSet resultSet = statement.executeQuery()) {
                        return resultSet.next() ? resultSet.getInt(1) : 0;
                    }
                } catch (SQLException retryException) {
                    retryException.addSuppressed(exception);
                    logLookupFailure("registered account count", settings.getTableName(), retryException);
                    return 0;
                }
            }
        }
    }

    @Override
    protected void doClearAccounts() {
        synchronized (mysqlLock) {
            try (Statement statement = getMysqlConnection().createStatement()) {
                statement.executeUpdate("DELETE FROM " + settings.getTableName());
            } catch (SQLException exception) {
                resetMysqlConnection();
                throw new RuntimeException("Could not clear economy accounts from MYSQL storage", exception);
            }
        }
    }

    @Override
    protected void doReplaceAccounts(List<AccountBalance> accounts) {
        synchronized (mysqlLock) {
            Connection connection = null;
            boolean originalAutoCommit = true;
            try {
                connection = getMysqlConnection();
                originalAutoCommit = connection.getAutoCommit();
                connection.setAutoCommit(false);
                try (Statement deleteStatement = connection.createStatement()) {
                    deleteStatement.executeUpdate("DELETE FROM " + settings.getTableName());
                }
                try (PreparedStatement insertStatement = connection.prepareStatement(
                        "INSERT INTO " + settings.getTableName() + " (uuid, player_name, balance) VALUES (?, ?, ?)")) {
                    for (AccountBalance account : accounts) {
                        insertStatement.setString(1, account.getUuid().toString());
                        if (account.getPlayerName() == null || account.getPlayerName().trim().isEmpty()) {
                            insertStatement.setNull(2, java.sql.Types.VARCHAR);
                        } else {
                            insertStatement.setString(2, account.getPlayerName());
                        }
                        insertStatement.setBigDecimal(3, account.getBalance());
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
                resetMysqlConnection();
                throw new RuntimeException("Could not replace economy accounts in MYSQL storage", exception);
            } finally {
                if (connection != null) {
                    try {
                        if (!connection.isClosed()) {
                            connection.setAutoCommit(originalAutoCommit);
                        }
                    } catch (SQLException exception) {
                        resetMysqlConnection();
                    }
                }
            }
        }
    }

    @Override
    public void close() {
        synchronized (mysqlLock) {
            closeMysqlResources();
        }
    }

    public int getActiveConnectionCount() {
        synchronized (mysqlLock) {
            try {
                return mysqlConnection != null && !mysqlConnection.isClosed() ? 1 : 0;
            } catch (SQLException exception) {
                return 0;
            }
        }
    }

    public BigDecimal getBalanceFromTable(String tableName, UUID uuid) {
        String normalizedTableName = MysqlStorageSettings.forTable(plugin, tableName).getTableName();
        synchronized (mysqlLock) {
            try {
                PreparedStatement statement = getMysqlBalanceStatementForTable(normalizedTableName);
                statement.setString(1, uuid.toString());
                try (ResultSet resultSet = statement.executeQuery()) {
                    markLookupHealthy();
                    return resultSet.next() ? Money.fromStorage(resultSet.getBigDecimal("balance")) : BigDecimal.ZERO;
                }
            } catch (SQLException exception) {
                resetMysqlConnection();
                logLookupFailure("balance lookup", normalizedTableName, exception);
                return BigDecimal.ZERO;
            }
        }
    }

    public List<MysqlTopEntry> getTopBalancesFromTable(String tableName, int limit) {
        String normalizedTableName = MysqlStorageSettings.forTable(plugin, tableName).getTableName();
        synchronized (mysqlLock) {
            if (limit <= 0) {
                return new ArrayList<>();
            }

            List<MysqlTopEntry> topBalances = new ArrayList<>();
            try {
                PreparedStatement statement = getMysqlTopStatementForTable(normalizedTableName);
                statement.setInt(1, limit);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        topBalances.add(new MysqlTopEntry(
                                resultSet.getString("player_name"),
                                resultSet.getBigDecimal("balance")
                        ));
                    }
                }
                markLookupHealthy();
                return topBalances;
            } catch (SQLException exception) {
                resetMysqlConnection();
                logLookupFailure("top lookup", normalizedTableName, exception);
                return topBalances;
            }
        }
    }

    public int getRegisteredAccountCountFromTable(String tableName) {
        String normalizedTableName = MysqlStorageSettings.forTable(plugin, tableName).getTableName();
        synchronized (mysqlLock) {
            try (PreparedStatement statement = getMysqlConnection().prepareStatement(
                    "SELECT COUNT(*) FROM " + normalizedTableName
            ); ResultSet resultSet = statement.executeQuery()) {
                markLookupHealthy();
                return resultSet.next() ? resultSet.getInt(1) : 0;
            } catch (SQLException exception) {
                resetMysqlConnection();
                logLookupFailure("registered account count lookup", normalizedTableName, exception);
                return 0;
            }
        }
    }

    private void initialize() {
        String sql = "CREATE TABLE IF NOT EXISTS " + settings.getTableName() + " (" +
                "uuid CHAR(36) PRIMARY KEY," +
                "player_name VARCHAR(16) DEFAULT NULL," +
                "balance DECIMAL(16,2) NOT NULL DEFAULT 0" +
                ") ENGINE=InnoDB";

        try {
            try (Statement statement = getMysqlConnection().createStatement()) {
                statement.executeUpdate(sql);
                ensurePlayerNameColumn(statement);
                try (ResultSet table = statement.executeQuery("SELECT ENGINE FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = '" + settings.getTableName() + "'")) {
                    if (!table.next() || !"InnoDB".equalsIgnoreCase(table.getString(1))) {
                        throw new SQLException("MYSQL economy table must use InnoDB for transactions");
                    }
                }
                boolean migrate;
                try (ResultSet columns = statement.executeQuery("SELECT balance FROM " + settings.getTableName() + " WHERE 1=0")) {
                    java.sql.ResultSetMetaData meta = columns.getMetaData();
                    migrate = meta.getColumnType(1) != java.sql.Types.DECIMAL
                            || meta.getScale(1) < Money.SCALE || meta.getPrecision(1) - meta.getScale(1) < Money.MAX.precision();
                }
                if (migrate) {
                    // Preserve legacy values during conversion. Apply the cap and scale when reading.
                    statement.executeUpdate("ALTER TABLE " + settings.getTableName()
                            + " MODIFY COLUMN balance DECIMAL(49,30) NOT NULL DEFAULT 0");
                }
                ensureBalanceIndex(statement);
            }
            initializeMysqlStatements();
        } catch (Exception exception) {
            closeMysqlResources();
            throw new RuntimeException("Could not initialize MYSQL storage", exception);
        }
    }

    private void initializeMysqlStatements() {
        try {
            Connection connection = getMysqlConnection();
            String tableName = settings.getTableName();
            mysqlExistsStatement = connection.prepareStatement("SELECT 1 FROM " + tableName + " WHERE uuid = ? LIMIT 1");
            mysqlSelectBalanceStatement = connection.prepareStatement("SELECT balance FROM " + tableName + " WHERE uuid = ? LIMIT 1");
            mysqlCreateStatement = connection.prepareStatement("INSERT INTO " + tableName + " (uuid, balance) VALUES (?, 0)");
            mysqlAdjustStatement = connection.prepareStatement("UPDATE " + tableName
                    + " SET balance = LEAST(?, GREATEST(0, TRUNCATE(balance, 2))) + ?"
                    + " WHERE uuid = ? AND LEAST(?, GREATEST(0, TRUNCATE(balance, 2))) BETWEEN ? AND ?");
            mysqlInsertIfMissingStatement = connection.prepareStatement(
                    "INSERT INTO " + tableName + " (uuid, balance) VALUES (?, 0) " +
                            "ON DUPLICATE KEY UPDATE uuid = uuid"
            );
            mysqlWriteBalanceStatement = connection.prepareStatement(
                    "INSERT INTO " + tableName + " (uuid, balance) VALUES (?, ?) " +
                            "ON DUPLICATE KEY UPDATE balance = VALUES(balance)"
            );
            mysqlUpdatePlayerNameStatement = connection.prepareStatement(
                    "UPDATE " + tableName + " SET player_name = ? WHERE uuid = ?"
            );
            mysqlRegisteredAccountsStatement = connection.prepareStatement(
                    "SELECT uuid, player_name, balance FROM " + tableName
            );
            mysqlRegisteredAccountCountStatement = connection.prepareStatement(
                    "SELECT COUNT(*) FROM " + tableName
            );
            mysqlTopBalancesStatement = connection.prepareStatement(
                    "SELECT uuid, player_name, balance FROM " + tableName + " ORDER BY balance DESC, uuid ASC LIMIT ?"
            );
        } catch (SQLException exception) {
            throw new RuntimeException("Could not initialize MYSQL prepared statements", exception);
        }
    }

    private Connection getMysqlConnection() throws SQLException {
        if (mysqlConnection != null && !mysqlConnection.isClosed()) {
            return mysqlConnection;
        }

        closeMysqlResources();
        Properties credentials = new Properties();
        credentials.setProperty("user", settings.getUser());
        credentials.setProperty("password", settings.getPassword());
        mysqlConnection = new com.mysql.cj.jdbc.Driver().connect(settings.getJdbcUrl(), credentials);
        if (mysqlConnection == null) throw new SQLException("Unsupported MYSQL connection URL");
        mysqlConnection.setAutoCommit(true);
        mysqlConnection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
        return mysqlConnection;
    }

    private PreparedStatement getMysqlSelectBalanceStatement() throws SQLException {
        if (mysqlSelectBalanceStatement == null || mysqlSelectBalanceStatement.isClosed()) {
            initializeMysqlStatements();
        }
        return mysqlSelectBalanceStatement;
    }

    private PreparedStatement getMysqlExistsStatement() throws SQLException {
        if (mysqlExistsStatement == null || mysqlExistsStatement.isClosed()) {
            initializeMysqlStatements();
        }
        return mysqlExistsStatement;
    }

    private PreparedStatement getMysqlInsertIfMissingStatement() throws SQLException {
        if (mysqlInsertIfMissingStatement == null || mysqlInsertIfMissingStatement.isClosed()) {
            initializeMysqlStatements();
        }
        return mysqlInsertIfMissingStatement;
    }

    private PreparedStatement getMysqlWriteBalanceStatement() throws SQLException {
        if (mysqlWriteBalanceStatement == null || mysqlWriteBalanceStatement.isClosed()) {
            initializeMysqlStatements();
        }
        return mysqlWriteBalanceStatement;
    }

    private PreparedStatement getMysqlUpdatePlayerNameStatement() throws SQLException {
        if (mysqlUpdatePlayerNameStatement == null || mysqlUpdatePlayerNameStatement.isClosed()) {
            initializeMysqlStatements();
        }
        return mysqlUpdatePlayerNameStatement;
    }

    private PreparedStatement getMysqlRegisteredAccountsStatement() throws SQLException {
        if (mysqlRegisteredAccountsStatement == null || mysqlRegisteredAccountsStatement.isClosed()) {
            initializeMysqlStatements();
        }
        return mysqlRegisteredAccountsStatement;
    }

    private PreparedStatement getMysqlRegisteredAccountCountStatement() throws SQLException {
        if (mysqlRegisteredAccountCountStatement == null || mysqlRegisteredAccountCountStatement.isClosed()) {
            initializeMysqlStatements();
        }
        return mysqlRegisteredAccountCountStatement;
    }

    private PreparedStatement getMysqlTopBalancesStatement() throws SQLException {
        if (mysqlTopBalancesStatement == null || mysqlTopBalancesStatement.isClosed()) {
            initializeMysqlStatements();
        }
        return mysqlTopBalancesStatement;
    }

    private PreparedStatement getMysqlBalanceStatementForTable(String tableName) throws SQLException {
        PreparedStatement statement = mysqlBalanceStatementsByTable.get(tableName);
        if (statement != null && !statement.isClosed()) {
            return statement;
        }

        PreparedStatement createdStatement = getMysqlConnection().prepareStatement(
                "SELECT balance FROM " + tableName + " WHERE uuid = ? LIMIT 1"
        );
        mysqlBalanceStatementsByTable.put(tableName, createdStatement);
        return createdStatement;
    }

    private PreparedStatement getMysqlTopStatementForTable(String tableName) throws SQLException {
        PreparedStatement statement = mysqlTopStatementsByTable.get(tableName);
        if (statement != null && !statement.isClosed()) {
            return statement;
        }

        PreparedStatement createdStatement = getMysqlConnection().prepareStatement(
                "SELECT player_name, balance FROM " + tableName + " ORDER BY balance DESC, uuid ASC LIMIT ?"
        );
        mysqlTopStatementsByTable.put(tableName, createdStatement);
        return createdStatement;
    }

    private void resetMysqlConnection() {
        closeMysqlResources();
    }

    private void logLookupFailure(String operation, String tableName, SQLException exception) {
        long now = System.currentTimeMillis();
        long cooldownMillis = TimeUnit.SECONDS.toMillis(30);
        if (now - lastLookupFailureLogAt < cooldownMillis) {
            return;
        }

        lastLookupFailureLogAt = now;
        mysqlLookupUnavailable = true;
        plugin.getLogger().warning("MYSQL " + operation + " failed for table '" + tableName + "'. Returning fallback values until the connection recovers: " + exception.getMessage());
    }

    private void markLookupHealthy() {
        if (!mysqlLookupUnavailable) {
            return;
        }

        mysqlLookupUnavailable = false;
        plugin.getLogger().info("MYSQL lookups recovered successfully.");
    }

    private void ensurePlayerNameColumn(Statement statement) throws SQLException {
        try (ResultSet columns = statement.executeQuery("SHOW COLUMNS FROM " + settings.getTableName() + " LIKE 'player_name'")) {
            if (columns.next()) return;
        }
        try {
            statement.executeUpdate("ALTER TABLE " + settings.getTableName() + " ADD COLUMN player_name VARCHAR(16) DEFAULT NULL");
        } catch (SQLException exception) {
            if (exception.getErrorCode() != 1060) throw exception;
        }
    }

    private void ensureBalanceIndex(Statement statement) throws SQLException {
        try (ResultSet indexes = statement.executeQuery("SHOW INDEX FROM " + settings.getTableName() + " WHERE Key_name = 'mineconomy_balance_idx'")) {
            if (indexes.next()) return;
        }
        try {
            statement.executeUpdate("CREATE INDEX mineconomy_balance_idx ON " + settings.getTableName() + " (balance DESC, uuid ASC)");
        } catch (SQLException exception) {
            if (exception.getErrorCode() != 1061) throw exception;
        }
    }

    private BigDecimal retryMysqlDecimalOperation(SqlDecimalSupplier supplier, SQLException cause, String message) {
        beginRetry(cause, message);
        try {
            resetMysqlConnection();
            return supplier.get();
        } catch (SQLException retryException) {
            retryException.addSuppressed(cause);
            logLookupFailure(message, settings.getTableName(), retryException);
            throw new RuntimeException(message, retryException);
        } finally {
            retrying.remove();
        }
    }

    private boolean retryMysqlBooleanOperation(SqlBooleanSupplier supplier, SQLException cause, String message) {
        beginRetry(cause, message);
        try {
            resetMysqlConnection();
            return supplier.get();
        } catch (SQLException retryException) {
            retryException.addSuppressed(cause);
            logLookupFailure(message, settings.getTableName(), retryException);
            throw new RuntimeException(message, retryException);
        } finally {
            retrying.remove();
        }
    }

    private List<AccountBalance> retryMysqlTopOperation(SqlTopSupplier supplier, SQLException cause, String message) {
        beginRetry(cause, message);
        try {
            resetMysqlConnection();
            return supplier.get();
        } catch (SQLException retryException) {
            retryException.addSuppressed(cause);
            logLookupFailure(message, settings.getTableName(), retryException);
            throw new RuntimeException(message, retryException);
        } finally {
            retrying.remove();
        }
    }

    private void retryMysqlVoidOperation(SqlVoidRunnable runnable, SQLException cause, String message) {
        beginRetry(cause, message);
        try {
            resetMysqlConnection();
            runnable.run();
        } catch (SQLException retryException) {
            retryException.addSuppressed(cause);
            throw new RuntimeException(message, retryException);
        } finally {
            retrying.remove();
        }
    }

    private void beginRetry(SQLException cause, String message) {
        if (Boolean.TRUE.equals(retrying.get())) throw new RuntimeException(message, cause);
        retrying.set(true);
    }

    private void closeMysqlResources() {
        closeStatementMap(mysqlBalanceStatementsByTable);
        closeStatementMap(mysqlTopStatementsByTable);
        closeStatement(mysqlCreateStatement);
        closeStatement(mysqlAdjustStatement);
        mysqlCreateStatement = null;
        mysqlAdjustStatement = null;

        try {
            if (mysqlExistsStatement != null && !mysqlExistsStatement.isClosed()) {
                mysqlExistsStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (mysqlSelectBalanceStatement != null && !mysqlSelectBalanceStatement.isClosed()) {
                mysqlSelectBalanceStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (mysqlInsertIfMissingStatement != null && !mysqlInsertIfMissingStatement.isClosed()) {
                mysqlInsertIfMissingStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (mysqlWriteBalanceStatement != null && !mysqlWriteBalanceStatement.isClosed()) {
                mysqlWriteBalanceStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (mysqlUpdatePlayerNameStatement != null && !mysqlUpdatePlayerNameStatement.isClosed()) {
                mysqlUpdatePlayerNameStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (mysqlTopBalancesStatement != null && !mysqlTopBalancesStatement.isClosed()) {
                mysqlTopBalancesStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (mysqlRegisteredAccountsStatement != null && !mysqlRegisteredAccountsStatement.isClosed()) {
                mysqlRegisteredAccountsStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (mysqlRegisteredAccountCountStatement != null && !mysqlRegisteredAccountCountStatement.isClosed()) {
                mysqlRegisteredAccountCountStatement.close();
            }
        } catch (SQLException ignored) {
        }

        try {
            if (mysqlConnection != null && !mysqlConnection.isClosed()) {
                mysqlConnection.close();
            }
        } catch (SQLException ignored) {
        }

        mysqlExistsStatement = null;
        mysqlSelectBalanceStatement = null;
        mysqlInsertIfMissingStatement = null;
        mysqlWriteBalanceStatement = null;
        mysqlUpdatePlayerNameStatement = null;
        mysqlRegisteredAccountsStatement = null;
        mysqlRegisteredAccountCountStatement = null;
        mysqlTopBalancesStatement = null;
        mysqlBalanceStatementsByTable.clear();
        mysqlTopStatementsByTable.clear();
        mysqlConnection = null;
    }

    private void closeStatement(PreparedStatement statement) {
        try {
            if (statement != null) statement.close();
        } catch (SQLException ignored) {
        }
    }

    private void closeStatementMap(Map<String, PreparedStatement> statements) {
        for (PreparedStatement statement : statements.values()) {
            try {
                if (statement != null && !statement.isClosed()) {
                    statement.close();
                }
            } catch (SQLException ignored) {
            }
        }
    }

    public static final class MysqlTopEntry {
        private final String playerName;
        private final BigDecimal balance;

        public MysqlTopEntry(String playerName, BigDecimal balance) {
            this.playerName = playerName;
            this.balance = Money.fromStorage(balance);
        }

        public String getPlayerName() {
            return playerName;
        }

        public BigDecimal getBalance() {
            return balance;
        }
    }

    private interface SqlDecimalSupplier {
        BigDecimal get() throws SQLException;
    }

    private interface SqlBooleanSupplier {
        boolean get() throws SQLException;
    }

    private interface SqlVoidRunnable {
        void run() throws SQLException;
    }

    private interface SqlTopSupplier {
        List<AccountBalance> get() throws SQLException;
    }
}
