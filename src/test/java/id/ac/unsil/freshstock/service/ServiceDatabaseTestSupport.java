package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.config.ConnectionFactory;
import id.ac.unsil.freshstock.config.JdbcTransaction;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.repository.*;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import static org.junit.jupiter.api.Assertions.*;

/** Fixture terisolasi untuk menguji service yang benar-benar melakukan commit. */
abstract class ServiceDatabaseTestSupport {

    protected static final ZoneId ZONE = ZoneId.of("Asia/Jakarta");
    protected static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-30T05:00:00Z"), ZONE);
    protected static final LocalDate TODAY = LocalDate.now(CLOCK);
    protected final CategoryRepository categoryRepository = new CategoryRepository();
    protected final ProductRepository productRepository = new ProductRepository();
    protected final BatchRepository batchRepository = new BatchRepository();
    protected final TransactionRepository transactionRepository = new TransactionRepository();
    protected final JdbcTransaction jdbc = new JdbcTransaction();
    protected final String prefix = "SV_TEST_" + UUID.randomUUID().toString().replace("-", "");
    protected final List<Long> categoryIds = new ArrayList<>();
    protected Category category;
    protected FoodProduct fresh;
    protected FoodProduct packaged;
    protected Admin admin;
    private Map<String, String> before;

    @BeforeEach
    void createCommittedFixture() throws Exception {
        try (Connection connection = ConnectionFactory.open()) {
            assertEquals("freshstock_pbo", connection.getCatalog());
            before = snapshot(connection);
        }
        char[] secret = UUID.randomUUID().toString().toCharArray();
        String hash;
        try { hash = new PasswordHasher().hash(secret); }
        finally { Arrays.fill(secret, '\0'); }
        jdbc.execute(connection -> {
            AdminRepository admins = new AdminRepository();
            long adminId = admins.insert(connection, new Admin(prefix, hash));
            admin = admins.findById(connection, adminId).orElseThrow();
            long categoryId = categoryRepository.insert(connection, new Category(prefix));
            categoryIds.add(categoryId);
            category = categoryRepository.findById(connection, categoryId).orElseThrow();
            long freshId = productRepository.insert(connection, new FreshFood(prefix + "F", "Susu", category,
                    new BigDecimal("20000"), 5, 20, StorageType.CHILLER));
            long packagedId = productRepository.insert(connection, new PackagedFood(prefix + "P", "Biskuit", category,
                    new BigDecimal("9999"), 4, 15, StorageType.ROOM));
            fresh = productRepository.findById(connection, freshId).orElseThrow();
            packaged = productRepository.findById(connection, packagedId).orElseThrow();
            return null;
        });
    }

    @AfterEach
    void cleanOnlyFixtureAndVerifySixTables() throws Exception {
        try {
            jdbc.execute(connection -> {
                Set<Long> ownedCategories = new HashSet<>(categoryIds);
                // Pulihkan juga ID fixture bila tes gagal tepat setelah create/commit.
                for (Category value : categoryRepository.findAll(connection)) {
                    if (value.getName().startsWith(prefix)) { ownedCategories.add(value.getId()); }
                }
                for (FoodProduct product : productRepository.findAll(connection)) {
                    if (!ownedCategories.contains(product.getCategory().getId())) { continue; }
                    executeDelete(connection, "DELETE FROM transaction_details WHERE transaction_id IN "
                            + "(SELECT id FROM stock_transactions WHERE product_id = ?)", product.getId());
                    executeDelete(connection, "DELETE FROM stock_transactions WHERE product_id = ?", product.getId());
                    executeDelete(connection, "DELETE FROM inventory_batches WHERE product_id = ?", product.getId());
                    executeDelete(connection, "DELETE FROM products WHERE id = ?", product.getId());
                }
                for (long id : ownedCategories) {
                    executeDelete(connection, "DELETE FROM categories WHERE id = ?", id);
                }
                AdminRepository admins = new AdminRepository();
                admins.findByUsername(connection, prefix).ifPresent(value ->
                        executeDelete(connection, "DELETE FROM admins WHERE id = ?", value.getId()));
                return null;
            });
        } finally {
            if (before != null) {
                try (Connection connection = ConnectionFactory.open()) {
                    assertTrue(before.equals(snapshot(connection)), "Isi keenam tabel harus kembali identik setelah cleanup.");
                }
            }
        }
    }

    protected Category track(Category value) {
        categoryIds.add(value.getId());
        return value;
    }

    protected InventoryService inventory() {
        return new InventoryService(CLOCK);
    }

    protected StockTransaction receive(FoodProduct product, String code, int days, StorageType storage, int qty) {
        return inventory().receiveStock(product.getId(), code, TODAY.plusDays(days), storage,
                qty, new BigDecimal("12000"), admin.getId());
    }

    protected InventoryBatch batch(StockTransaction transaction) {
        return transaction.getDetails().getFirst().getBatch();
    }

    protected Map<String, String> currentSnapshot() throws Exception {
        try (Connection connection = ConnectionFactory.open()) { return snapshot(connection); }
    }

    protected long historyCount() {
        return transactionRepository.findByFilter(null, fresh.getId(), null, null).size();
    }

    private static void executeDelete(Connection connection, String sql, long id) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            statement.executeUpdate();
        } catch (java.sql.SQLException exception) {
            throw new id.ac.unsil.freshstock.exception.DataAccessException("Cleanup fixture gagal.", exception);
        }
    }

    /** Snapshot isi baris, tidak membandingkan penghitung AUTO_INCREMENT MySQL. */
    private static Map<String, String> snapshot(Connection connection) throws Exception {
        Map<String, String> snapshots = new TreeMap<>();
        for (String table : List.of("admins", "categories", "products", "inventory_batches",
                "stock_transactions", "transaction_details")) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM " + table + " ORDER BY id");
                    ResultSet result = statement.executeQuery()) {
                int columns = result.getMetaData().getColumnCount();
                while (result.next()) {
                    for (int column = 1; column <= columns; column++) {
                        byte[] value = result.getBytes(column);
                        digest.update(ByteBuffer.allocate(4).putInt(value == null ? -1 : value.length).array());
                        if (value != null) { digest.update(value); }
                    }
                }
            }
            snapshots.put(table, HexFormat.of().formatHex(digest.digest()));
        }
        return snapshots;
    }
}
