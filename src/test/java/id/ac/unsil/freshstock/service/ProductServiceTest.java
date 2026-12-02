package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "freshstock.integration", matches = "true")
@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("freshstock_pbo")
class ProductServiceTest extends ServiceDatabaseTestSupport {

    private final ProductService service = new ProductService();

    @Test
    void createsBothSubclassesAndSearchesCategory() {
        FoodProduct first = service.create(new FreshFood(prefix + "N1", "Baru segar", category, BigDecimal.TEN, 0, 5, StorageType.ROOM));
        FoodProduct second = service.create(new PackagedFood(prefix + "N2", "Baru kemasan", category, BigDecimal.TEN, 0, 5, StorageType.FREEZER));
        assertInstanceOf(FreshFood.class, first);
        assertInstanceOf(PackagedFood.class, service.findById(second.getId()).orElseThrow());
        assertEquals(category.getName(), first.getCategory().getName());
        assertEquals(4, service.search(category.getName()).size());
        assertTrue(service.findAll().stream().anyMatch(value -> value.getId() == second.getId()));
        service.delete(first.getId());
        assertTrue(service.findById(first.getId()).isEmpty());
    }

    @Test
    void validatesCategoryAndDuplicateSku() {
        assertThrows(ValidationException.class, () -> service.create(fresh));
        Category missing = new Category(Long.MAX_VALUE, "Missing");
        assertThrows(ValidationException.class, () -> service.create(new FreshFood(prefix + "M", "Missing", missing,
                BigDecimal.ONE, 0, 1, StorageType.ROOM)));
        FoodProduct duplicate = new PackagedFood(packaged.getId(), fresh.getSku(), packaged.getName(), category,
                packaged.getSellingPrice(), 0, 5, StorageType.ROOM, true);
        assertThrows(ValidationException.class, () -> service.update(duplicate));
    }

    @Test
    void permitsIdentityChangesOnlyBeforeFirstBatch() {
        FoodProduct changed = new PackagedFood(fresh.getId(), prefix + "NEW", "Diubah", category,
                BigDecimal.TEN, 0, 5, StorageType.ROOM, true);
        assertInstanceOf(PackagedFood.class, service.update(changed));
        receive(changed, "A", 3, StorageType.ROOM, 2);
        FoodProduct forbidden = new FreshFood(changed.getId(), changed.getSku(), changed.getName(), category,
                BigDecimal.TEN, 0, 5, StorageType.CHILLER, true);
        assertThrows(ValidationException.class, () -> service.update(forbidden));
        assertThrows(ValidationException.class, () -> service.delete(changed.getId()));
        assertThrows(ValidationException.class, () -> service.deactivate(changed.getId()));
    }

    @Test
    void updatesEditableFieldsAfterBatchButDoesNotChangeHistory() {
        var incoming = receive(fresh, "A", 2, StorageType.CHILLER, 2);
        fresh.setName("Nama baru");
        fresh.setSellingPrice(new BigDecimal("25000"));
        fresh.setStockLimits(1, 30);
        FoodProduct updated = service.update(fresh);
        assertEquals(new BigDecimal("25000"), updated.getSellingPrice());
        assertEquals(30, updated.getTargetStock());
        assertEquals(new BigDecimal("12000"), transactionRepository.findById(incoming.getId()).orElseThrow().getDetails().getFirst().getUnitCost());
    }

    @Test
    void deactivatesOnlyAfterAllPhysicalStockIsZero() {
        InventoryBatch quarantine = batch(receive(fresh, "Q", 2, StorageType.ROOM, 1));
        assertThrows(ValidationException.class, () -> service.deactivate(fresh.getId()));
        inventory().dispose(quarantine.getId(), 1, admin.getId());
        service.deactivate(fresh.getId());
        assertFalse(service.findById(fresh.getId()).orElseThrow().isActive());
        assertThrows(ValidationException.class, () -> service.delete(fresh.getId()));
    }

    @Test
    void rejectsMissingProductAndInvalidModelAttributes() {
        FoodProduct missing = new FreshFood(Long.MAX_VALUE, prefix + "M", "Missing", category,
                BigDecimal.ONE, 0, 1, StorageType.ROOM, true);
        assertThrows(ValidationException.class, () -> service.update(missing));
        assertThrows(ValidationException.class, () -> service.delete(Long.MAX_VALUE));
        assertThrows(ValidationException.class, () -> new FreshFood(prefix, "Name", category, BigDecimal.ZERO, 0, 1, StorageType.ROOM));
        assertThrows(ValidationException.class, () -> new FreshFood(prefix, "Name", category, BigDecimal.ONE, 2, 1, StorageType.ROOM));
    }
}
