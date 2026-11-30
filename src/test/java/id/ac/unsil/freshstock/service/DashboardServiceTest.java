package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.model.*;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import static id.ac.unsil.freshstock.service.SmartLogicFixtures.TODAY;
import static org.junit.jupiter.api.Assertions.*;

class DashboardServiceTest {
    private final DashboardService service = new DashboardService();
    private final SmartLogicFixtures fixture = new SmartLogicFixtures();

    @Test void calculatesActualDatasetSummary() {
        var view = service.summarize(List.of(fixture.fresh, fixture.packaged), List.of(fixture.category), fixture.batches(), List.of(fixture.sale()), TODAY);
        assertEquals(2, view.productCount()); assertEquals(2, view.activeProductCount()); assertEquals(1, view.categoryCount());
        assertEquals(13, view.physicalStock()); assertEquals(10, view.sellableStock());
        assertEquals(new BigDecimal("84000"), view.potentialLoss());
        assertEquals(1L, view.batchStatusCounts().get(BatchStatus.PRIORITAS));
        assertEquals(1L, view.batchStatusCounts().get(BatchStatus.KARANTINA));
        assertEquals(1L, view.batchStatusCounts().get(BatchStatus.PERHATIAN));
        assertEquals(1, view.nearExpiryProducts().size());
        assertEquals(2, view.prioritized().size());
        assertEquals(15, view.restock().getFirst().recommendedQuantity());
        assertEquals(new BigDecimal("76000"), view.transactionSummary().totalSale());
    }

    @Test void emptyDatabaseDatasetHasZeroCountsAndEmptyLists() {
        var view = service.summarize(List.of(), List.of(), List.of(), List.of(), TODAY);
        assertEquals(0, view.productCount()); assertEquals(0, view.categoryCount());
        assertEquals(0, view.physicalStock()); assertEquals(0, view.sellableStock());
        assertEquals(BigDecimal.ZERO, view.potentialLoss());
        assertTrue(view.batchStatusCounts().values().stream().allMatch(value -> value == 0));
        assertTrue(view.transactions().isEmpty()); assertTrue(view.restock().isEmpty());
    }

    @Test void includesInactiveStockRiskButNotInactiveRestock() {
        fixture.fresh.setActive(false);
        var view = service.summarize(List.of(fixture.fresh), List.of(fixture.category), List.of(fixture.early), List.of(), TODAY);
        assertEquals(0, view.activeProductCount());
        assertEquals(new BigDecimal("48000"), view.potentialLoss());
        assertTrue(view.restock().isEmpty());
    }

    @Test void summaryCollectionsCannotBeModified() {
        var view = service.summarize(List.of(fixture.fresh), List.of(fixture.category), fixture.batches(), List.of(fixture.sale()), TODAY);
        assertThrows(UnsupportedOperationException.class, () -> view.batchStatusCounts().clear());
        assertThrows(UnsupportedOperationException.class, () -> view.prioritized().clear());
        assertThrows(UnsupportedOperationException.class, () -> view.transactions().clear());
    }
}
