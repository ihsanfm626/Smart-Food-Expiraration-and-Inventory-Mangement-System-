package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static id.ac.unsil.freshstock.service.SmartLogicFixtures.*;
import static org.junit.jupiter.api.Assertions.*;

class SmartInventoryServiceTest {
    private final SmartInventoryService service = new SmartInventoryService();
    private final SmartLogicFixtures fixture = new SmartLogicFixtures();

    @Test void prioritizeFiltersUnsellableAndDoesNotMutateInput() {
        List<InventoryBatch> input = new ArrayList<>(fixture.batches());
        input.add(batch(4, fixture.fresh, 0, StorageType.CHILLER, 2, 12000));
        input.add(batch(5, fixture.fresh, 1, StorageType.CHILLER, 0, 12000));
        assertEquals(List.of(1L, 2L), service.prioritize(input, TODAY).stream().map(InventoryBatch::getId).toList());
        assertEquals(2, input.getFirst().getId());
        assertEquals(5, input.size());
        assertThrows(UnsupportedOperationException.class, () -> service.prioritize(input, TODAY).clear());
    }

    @Test void sameExpiryUsesAscendingId() {
        var laterId = batch(12, fixture.fresh, 2, StorageType.CHILLER, 1, 1);
        var earlierId = batch(4, fixture.fresh, 2, StorageType.CHILLER, 1, 1);
        assertEquals(List.of(4L, 12L), service.prioritize(List.of(laterId, earlierId), TODAY).stream().map(InventoryBatch::getId).toList());
    }

    @Test void physicalAndSellableMatchSpecificationExample() {
        assertEquals(13, service.physicalStock(fixture.batches()));
        assertEquals(10, service.sellableStock(fixture.batches(), TODAY));
        assertEquals(0, service.recommendedRestock(fixture.fresh, fixture.batches(), TODAY));
        fixture.early.decrease(4);
        fixture.late.decrease(2);
        assertEquals(4, service.sellableStock(fixture.batches(), TODAY));
        assertEquals(16, service.recommendedRestock(fixture.fresh, fixture.batches(), TODAY));
    }

    @Test void restockBoundaryAndEmptyStock() {
        assertEquals(15, service.recommendedRestock(fixture.fresh, List.of(batch(4, fixture.fresh, 20, StorageType.CHILLER, 5, 1)), TODAY));
        assertEquals(0, service.recommendedRestock(fixture.fresh, List.of(batch(4, fixture.fresh, 20, StorageType.CHILLER, 6, 1)), TODAY));
        assertEquals(20, service.recommendedRestock(fixture.fresh, List.of(), TODAY));
    }

    @Test void inactiveProductsHaveNoRestockButStillContributeRisk() {
        fixture.fresh.setActive(false);
        assertEquals(0, service.recommendedRestock(fixture.fresh, List.of(fixture.early), TODAY));
        assertEquals(new BigDecimal("48000"), service.potentialLoss(List.of(fixture.early), TODAY));
    }

    @Test void potentialLossUsesCostAndCountsOverlapOnlyOnce() {
        assertEquals(new BigDecimal("84000"), service.potentialLoss(fixture.batches(), TODAY));
        var overlapping = batch(7, fixture.fresh, -1, StorageType.ROOM, 2, 100);
        var safe = batch(8, fixture.fresh, 8, StorageType.CHILLER, 4, 100);
        var zero = batch(9, fixture.fresh, -1, StorageType.ROOM, 0, 100);
        assertEquals(new BigDecimal("200"), service.potentialLoss(List.of(overlapping, safe, zero), TODAY));
    }

    @Test void riskBoundarySevenAndEightDays() {
        assertEquals(new BigDecimal("100"), service.potentialLoss(List.of(batch(7, fixture.fresh, 7, StorageType.CHILLER, 1, 100)), TODAY));
        assertEquals(BigDecimal.ZERO, service.potentialLoss(List.of(batch(8, fixture.fresh, 8, StorageType.CHILLER, 1, 100)), TODAY));
    }

    @Test void discountsUseBothPolymorphicProductsAndBoundaries() {
        long[] days = {1, 3, 4, 7, 8, 14, 15};
        int[] freshDiscounts = {50, 50, 25, 25, 10, 10, 0};
        int[] packagedDiscounts = {30, 30, 15, 15, 5, 5, 0};
        for (int index = 0; index < days.length; index++) {
            var fresh = service.describe(List.of(batch(1, fixture.fresh, days[index], StorageType.CHILLER, 1, 1)), TODAY).getFirst();
            var packaged = service.describe(List.of(batch(2, fixture.packaged, days[index], StorageType.ROOM, 1, 1)), TODAY).getFirst();
            assertEquals(freshDiscounts[index], fresh.discountPercent());
            assertEquals(packagedDiscounts[index], packaged.discountPercent());
        }
        var packaged = service.describe(List.of(batch(2, fixture.packaged, 5, StorageType.ROOM, 1, 1)), TODAY).getFirst();
        assertEquals(new BigDecimal("8499"), packaged.discountedPrice().orElseThrow());
    }

    @Test void unsellableBatchHasNoSalePriceInsteadOfZeroPrice() {
        for (InventoryBatch batch : List.of(fixture.quarantine,
                batch(4, fixture.fresh, 0, StorageType.CHILLER, 1, 1), batch(5, fixture.fresh, 2, StorageType.CHILLER, 0, 1))) {
            var view = service.describe(List.of(batch), TODAY).getFirst();
            assertFalse(view.sellable());
            assertTrue(view.discountedPrice().isEmpty());
        }
    }

    @Test void filtersAndNearExpiryRespectModelStatus() {
        assertEquals(List.of(fixture.early, fixture.quarantine), service.nearExpiry(fixture.batches(), TODAY));
        assertEquals(List.of(fixture.quarantine), service.filter(fixture.batches(), 1L, BatchStatus.KARANTINA, TODAY));
        assertTrue(service.filter(fixture.batches(), 2L, null, TODAY).isEmpty());
        var expired = batch(4, fixture.fresh, -1, StorageType.ROOM, 1, 1);
        assertEquals(List.of(expired), service.filter(List.of(expired), null, BatchStatus.KEDALUWARSA, TODAY));
    }

    @Test void dtoRetainsValuesAfterSourceObjectsChange() {
        var view = service.describe(List.of(fixture.early), TODAY).getFirst();
        fixture.early.decrease(4);
        fixture.fresh.setSellingPrice(BigDecimal.ONE);
        assertEquals(4, view.quantity());
        assertEquals(new BigDecimal("10000"), view.discountedPrice().orElseThrow());
    }

    @Test void handlesLargeAggregateWithoutRestockOverflow() {
        List<InventoryBatch> huge = List.of(batch(1, fixture.fresh, 20, StorageType.CHILLER, Integer.MAX_VALUE, 1),
                batch(2, fixture.fresh, 20, StorageType.CHILLER, Integer.MAX_VALUE, 1));
        assertEquals(4294967294L, service.physicalStock(huge));
        assertEquals(4294967294L, service.sellableStockTotal(huge, TODAY));
        assertEquals(0, service.recommendedRestock(fixture.fresh, huge, TODAY));
        assertThrows(ValidationException.class, () -> service.sellableStock(huge, TODAY));
    }

    @Test void emptyDataAndInvalidArguments() {
        var empty = service.summarize(List.of(), List.of(), TODAY);
        assertEquals(0, empty.physicalStock()); assertEquals(BigDecimal.ZERO, empty.potentialLoss());
        assertTrue(empty.restock().isEmpty());
        assertThrows(ValidationException.class, () -> service.prioritize(null, TODAY));
        assertThrows(ValidationException.class, () -> service.prioritize(List.of(), null));
        assertThrows(ValidationException.class, () -> service.recommendedRestock(fixture.packaged, List.of(fixture.early), TODAY));
        assertThrows(ValidationException.class, () -> service.filter(List.of(), 0L, null, TODAY));
    }
}
