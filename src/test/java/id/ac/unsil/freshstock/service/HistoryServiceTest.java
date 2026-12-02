package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.*;
import id.ac.unsil.freshstock.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static id.ac.unsil.freshstock.service.SmartLogicFixtures.TODAY;
import static org.junit.jupiter.api.Assertions.*;

class HistoryServiceTest {
    private final SmartLogicFixtures fixture = new SmartLogicFixtures();

    @Test void describesSnapshotsWithoutExposingPasswordHash() {
        var view = new HistoryService().describe(fixture.sale());
        assertEquals(new BigDecimal("76000"), view.totalSale());
        assertEquals(new BigDecimal("72000"), view.totalCost());
        assertEquals(6, view.quantity());
        assertEquals(new BigDecimal("40000"), view.details().getFirst().subtotal());
        assertFalse(view.toString().contains("HASH_FOR_MEMORY_TEST_ONLY"));
        assertThrows(UnsupportedOperationException.class, () -> view.details().clear());
    }

    @Test void masterPriceAndCurrentBalanceCannotChangeHistoryNominals() {
        StockTransaction sale = fixture.sale();
        HistoryService service = new HistoryService();
        var before = service.describe(sale);
        fixture.fresh.setSellingPrice(BigDecimal.ONE); fixture.early.decrease(4);
        assertEquals(before.totalSale(), service.describe(sale).totalSale());
        assertEquals(4, before.details().getFirst().quantity());
        assertEquals(new BigDecimal("10000"), before.details().getFirst().unitSalePrice());
    }

    @Test void summarizesSaleAndDisposalSeparately() {
        StockTransaction disposal = new StockTransaction(2, TransactionType.DISPOSAL, fixture.fresh,
                fixture.sale().getAdmin(), TODAY.atTime(11, 0));
        disposal.addDetail(new TransactionDetail(fixture.quarantine, 2, new BigDecimal("12000"), BigDecimal.ZERO, 0));
        HistoryService service = new HistoryService();
        var summary = service.summarize(service.describeAll(List.of(fixture.sale(), disposal)));
        assertEquals(2, summary.transactionCount()); assertEquals(8, summary.quantity());
        assertEquals(new BigDecimal("76000"), summary.totalSale());
        assertEquals(new BigDecimal("24000"), summary.disposalCost());
    }

    @Test void forwardsFiltersAndLoadsTransactionDetails() {
        StockTransaction sale = fixture.sale();
        LocalDateTime from = TODAY.atStartOfDay(), to = from.plusDays(1);
        HistoryService service = new HistoryService(new TransactionRepository() {
            @Override public List<StockTransaction> findByFilter(TransactionType type, Long productId, LocalDateTime start, LocalDateTime end) {
                assertEquals(TransactionType.SALE, type); assertEquals(1L, productId);
                assertEquals(from, start); assertEquals(to, end); return List.of(sale);
            }
            @Override public Optional<StockTransaction> findById(long id) { return id == 1 ? Optional.of(sale) : Optional.empty(); }
        });
        assertEquals(1, service.findByFilter(TransactionType.SALE, 1L, from, to).size());
        assertEquals(2, service.findById(1).orElseThrow().details().size());
        assertTrue(service.findById(2).isEmpty());
    }

    @Test void emptyHistoryAndValidation() {
        HistoryService service = new HistoryService(new TransactionRepository() {
            @Override public List<StockTransaction> findAll() { return List.of(); }
        });
        assertTrue(service.findAll().isEmpty());
        assertEquals(BigDecimal.ZERO, service.summarize(List.of()).totalSale());
        assertThrows(ValidationException.class, () -> service.findById(0));
        assertThrows(ValidationException.class, () -> service.findByFilter(null, 0L, null, null));
        assertThrows(ValidationException.class, () -> service.findByFilter(null, null, TODAY.atStartOfDay(), TODAY.atStartOfDay()));
        assertThrows(ValidationException.class, () -> service.describe(StockTransaction.preview(fixture.fresh, TODAY.atStartOfDay())));
    }

    @Test void databaseFailureIsPropagatedRatherThanReplacedWithEmptyHistory() {
        DataAccessException original = new DataAccessException("Simulasi kegagalan baca.");
        HistoryService service = new HistoryService(new TransactionRepository() {
            @Override public List<StockTransaction> findAll() { throw original; }
        });
        assertSame(original, assertThrows(DataAccessException.class, service::findAll));
    }
}
