package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.exception.ValidationException;
import java.math.BigDecimal;
import java.time.LocalDate;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiSupportTest {
    @Test void parsesStrictLeapDate() { assertEquals(LocalDate.of(2028, 2, 29), UiSupport.date("29-02-2028", "Tanggal", false)); }
    @Test void rejectsImpossibleDate() { assertThrows(ValidationException.class, () -> UiSupport.date("31-02-2026", "Tanggal", false)); }
    @Test void optionalDateCanBeEmpty() { assertNull(UiSupport.date(" ", "Tanggal", true)); }
    @Test void requiredDateCannotBeEmpty() { assertThrows(ValidationException.class, () -> UiSupport.date("", "Tanggal", false)); }
    @Test void parsesWholeRupiah() { assertEquals(new BigDecimal("20000"), UiSupport.amount(" 20000 ", "Harga")); }
    @Test void rejectsAmbiguousMoneyAndNegatives() {
        for (String value : new String[]{"20.000", "20,000", "1.5", "-10", "", "abc"}) {
            assertThrows(ValidationException.class, () -> UiSupport.amount(value, "Harga"));
        }
    }
    @Test void formatsConsistentRupiah() { String result = UiSupport.money(new BigDecimal("20000")); assertTrue(result.contains("Rp")); assertTrue(result.contains("20.000")); }
    @Test void productSelectionCannotBeEmpty() throws Exception {
        SwingUtilities.invokeAndWait(() -> assertThrows(ValidationException.class, () -> UiSupport.product(new javax.swing.JComboBox<>())));
    }
    @Test void spinnerRejectsDecimalCommaTextAndOutOfBoundsInput() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var spinner = UiSupport.quantitySpinner();
            var editor = ((javax.swing.JSpinner.DefaultEditor) spinner.getEditor()).getTextField();
            for (String invalid : new String[]{"1.5", "1,5", "1abc", "", "-2", "0", "2147483648"}) {
                editor.setText(invalid);
                assertThrows(ValidationException.class, () -> UiSupport.quantity(spinner), "Harus menolak: " + invalid);
            }
            editor.setText(" 25 ");
            assertEquals(25, UiSupport.quantity(spinner));
            var stock = UiSupport.stockSpinner(0);
            ((javax.swing.JSpinner.DefaultEditor) stock.getEditor()).getTextField().setText("0");
            assertEquals(0, UiSupport.quantity(stock));
        });
    }
}
