package id.ac.unsil.freshstock.view;

import id.ac.unsil.freshstock.controller.ControllerResult;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiContextTest {
    @Test void workRunsOffEdtAndUpdatesOnEdtWithControlsRestored() throws Exception {
        GuiFixtures fixture = new GuiFixtures(); CountDownLatch complete = new CountDownLatch(1), release = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>(); AtomicInteger calls = new AtomicInteger();
        JPanel owner = new JPanel(); JButton enabled = new JButton(), disabled = new JButton(); disabled.setEnabled(false);
        owner.add(enabled); owner.add(disabled); JLabel status = new JLabel();
        SwingUtilities.invokeAndWait(() -> {
            fixture.context.run(owner, status, () -> {
                try { assertFalse(SwingUtilities.isEventDispatchThread()); assertTrue(release.await(5, TimeUnit.SECONDS)); }
                catch (Throwable exception) { failure.set(exception); }
                calls.incrementAndGet(); return ControllerResult.success("done");
            }, value -> {
                try { assertTrue(SwingUtilities.isEventDispatchThread()); assertEquals("done", value); assertTrue(enabled.isEnabled()); assertFalse(disabled.isEnabled()); assertFalse(fixture.context.isBusy()); }
                catch (Throwable exception) { failure.set(exception); }
                finally { complete.countDown(); }
            });
            assertFalse(enabled.isEnabled()); assertTrue(fixture.context.isBusy());
            fixture.context.run(owner, status, () -> { calls.incrementAndGet(); return ControllerResult.success(0); }, value -> fail("Duplikat tidak boleh berjalan"));
        });
        release.countDown(); assertTrue(complete.await(5, TimeUnit.SECONDS)); assertNull(failure.get()); assertEquals(1, calls.get());
    }

    @Test void controllerFailureUsesSafeMessage() throws Exception {
        GuiFixtures fixture = new GuiFixtures(); CountDownLatch done = new CountDownLatch(1);
        fixture.context.setBusyChanged(() -> { if (!fixture.context.isBusy()) { SwingUtilities.invokeLater(done::countDown); } });
        SwingUtilities.invokeAndWait(() -> fixture.context.run(new JPanel(), new JLabel(),
                () -> ControllerResult.failure(ControllerResult.Code.DATA_ERROR, "Koneksi belum tersedia"), value -> fail("Tidak boleh sukses")));
        assertTrue(done.await(5, TimeUnit.SECONDS)); assertEquals(java.util.List.of("Koneksi belum tersedia"), fixture.errors);
    }

    @Test void authRequiredReturnsToLoginHandler() throws Exception {
        GuiFixtures fixture = new GuiFixtures(); CountDownLatch done = new CountDownLatch(1);
        fixture.context.setSessionExpired(() -> { fixture.auth.logout(); done.countDown(); });
        SwingUtilities.invokeAndWait(() -> fixture.context.run(new JPanel(), new JLabel(),
                () -> ControllerResult.failure(ControllerResult.Code.AUTH_REQUIRED, "Masuk kembali"), value -> fail("Tidak boleh sukses")));
        assertTrue(done.await(5, TimeUnit.SECONDS)); assertTrue(fixture.auth.currentAdmin().isEmpty()); assertTrue(fixture.errors.isEmpty());
    }

    @Test void staleWindowResultsAreIgnored() throws Exception {
        GuiFixtures fixture = new GuiFixtures(); CountDownLatch release = new CountDownLatch(1), done = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        fixture.context.setBusyChanged(() -> { if (!fixture.context.isBusy()) { done.countDown(); } });
        SwingUtilities.invokeAndWait(() -> {
            fixture.context.run(new JPanel(), new JLabel(), () -> {
                try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
                return ControllerResult.success(1);
            }, value -> successes.incrementAndGet());
            fixture.context.nextGeneration(); fixture.context.setBusyChanged(() -> { if (!fixture.context.isBusy()) { done.countDown(); } });
        });
        release.countDown(); assertTrue(done.await(5, TimeUnit.SECONDS)); SwingUtilities.invokeAndWait(() -> assertEquals(0, successes.get()));
    }

    @Test void unexpectedFailureDoesNotExposeInternalDetails() throws Exception {
        GuiFixtures fixture = new GuiFixtures(); CountDownLatch done = new CountDownLatch(1);
        fixture.context.setBusyChanged(() -> { if (!fixture.context.isBusy()) { SwingUtilities.invokeLater(done::countDown); } });
        SwingUtilities.invokeAndWait(() -> fixture.context.run(new JPanel(), new JLabel(), () -> { throw new IllegalStateException("private-details"); }, value -> fail("Tidak boleh sukses")));
        assertTrue(done.await(5, TimeUnit.SECONDS)); assertEquals(1, fixture.errors.size()); assertFalse(fixture.errors.getFirst().contains("private-details"));
    }

    @Test void callbackExceptionUpdatesStatusAndNotifiesErrorHandler() throws Exception {
        GuiFixtures fixture = new GuiFixtures(); CountDownLatch done = new CountDownLatch(1);
        JLabel status = new JLabel();
        fixture.context.setBusyChanged(() -> { if (!fixture.context.isBusy()) { SwingUtilities.invokeLater(done::countDown); } });
        SwingUtilities.invokeAndWait(() -> fixture.context.run(new JPanel(), status, () -> ControllerResult.success("ok"),
                value -> { throw new IllegalStateException("ui-render-failure"); }));
        assertTrue(done.await(5, TimeUnit.SECONDS));
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(1, fixture.errors.size());
            assertFalse(fixture.errors.getFirst().contains("ui-render-failure"));
            assertNotEquals("Data siap.", status.getText());
            assertEquals(UiSupport.DANGER, status.getForeground());
        });
    }

    @Test void scheduledRefreshRunsAfterCurrentBusyTaskCompletes() throws Exception {
        GuiFixtures fixture = new GuiFixtures(); CountDownLatch release = new CountDownLatch(1), secondDone = new CountDownLatch(1);
        JPanel owner = new JPanel(); JLabel status = new JLabel(); AtomicInteger refreshes = new AtomicInteger();
        SwingUtilities.invokeAndWait(() -> {
            fixture.context.run(owner, status, () -> {
                try { assertTrue(release.await(5, TimeUnit.SECONDS)); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                return ControllerResult.success("first");
            }, value -> { });
            fixture.context.scheduleRefresh(owner, () -> { refreshes.incrementAndGet(); secondDone.countDown(); });
        });
        release.countDown();
        assertTrue(secondDone.await(5, TimeUnit.SECONDS));
        assertEquals(1, refreshes.get());
    }

    @Test void compositeSpinnerAndComboChildrenStayEnabledAfterBackgroundRun() throws Exception {
        GuiFixtures fixture = new GuiFixtures();
        CountDownLatch done = new CountDownLatch(1);
        JPanel owner = new JPanel();
        JSpinner spinner = UiSupport.quantitySpinner();
        JComboBox<String> combo = new JComboBox<>(new String[]{"A", "B"});
        owner.add(spinner);
        owner.add(combo);
        JLabel status = new JLabel();
        fixture.context.setBusyChanged(() -> { if (!fixture.context.isBusy()) { SwingUtilities.invokeLater(done::countDown); } });
        SwingUtilities.invokeAndWait(() -> fixture.context.run(owner, status, () -> ControllerResult.success("ok"), value -> { }));
        assertTrue(done.await(5, TimeUnit.SECONDS));
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(spinner.isEnabled());
            var editorField = ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField();
            assertTrue(editorField.isEnabled(), "Text field internal JSpinner harus tetap aktif");
            for (var child : spinner.getComponents()) {
                assertTrue(child.isEnabled(), "Tombol/editor internal JSpinner harus tetap aktif");
            }
            assertTrue(combo.isEnabled());
            for (var child : combo.getComponents()) {
                assertTrue(child.isEnabled(), "Tombol panah JComboBox harus tetap aktif");
            }
        });
    }
}
