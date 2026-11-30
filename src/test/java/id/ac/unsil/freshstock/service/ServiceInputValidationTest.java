package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.*;
import java.math.BigDecimal;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Input yang ditolak sebelum koneksi database dibuka. */
class ServiceInputValidationTest {

    @Test
    void categoryInvalidInputNeedsNoDatabase() {
        CategoryService service = new CategoryService();
        for (String name : new String[]{null, "", " ", "x".repeat(101)}) {
            assertThrows(ValidationException.class, () -> service.create(name));
        }
        assertThrows(ValidationException.class, () -> service.delete(0));
        assertThrows(ValidationException.class, () -> service.update(-1, "Name"));
        assertThrows(ValidationException.class, () -> service.findById(0));
    }

    @Test
    void productInvalidInputNeedsNoDatabase() {
        ProductService service = new ProductService();
        assertThrows(ValidationException.class, () -> service.create(null));
        assertThrows(ValidationException.class, () -> service.update(null));
        assertThrows(ValidationException.class, () -> service.create(new FreshFood("A", "Name", new Category("Unsaved"),
                BigDecimal.ONE, 0, 1, StorageType.ROOM)));
        assertThrows(ValidationException.class, () -> service.findById(0));
        assertThrows(ValidationException.class, () -> service.deactivate(-1));
        assertThrows(ValidationException.class, () -> service.delete(0));
        assertThrows(ValidationException.class, () -> service.search(null));
    }

    @Test
    void inventoryInvalidQuantityAndMissingPreviewNeedNoDatabase() {
        InventoryService service = new InventoryService(Clock.systemUTC());
        for (int qty : new int[]{0, -1}) {
            assertThrows(ValidationException.class, () -> service.previewSale(1, qty));
            assertThrows(ValidationException.class, () -> service.receiveStock(1, "A", null, null, qty, null, 1));
            assertThrows(ValidationException.class, () -> service.sell(1, qty, null, 1));
            assertThrows(ValidationException.class, () -> service.dispose(1, qty, 1));
        }
        assertThrows(ValidationException.class, () -> service.sell(1, 1, null, 1));
    }

    @Test
    void previewCannotBePersistedAndNormalTransactionStillRequiresAdmin() {
        FoodProduct product = new FreshFood("A", "Name", new Category(1, "Food"), BigDecimal.TEN, 0, 1, StorageType.ROOM);
        var now = java.time.LocalDateTime.of(2026, 11, 30, 10, 0);
        StockTransaction preview = StockTransaction.preview(product, now);
        assertNull(preview.getAdmin());
        assertThrows(ValidationException.class, preview::validate);
        assertThrows(ValidationException.class, () -> new StockTransaction(TransactionType.SALE, product, null, now));
    }
}
