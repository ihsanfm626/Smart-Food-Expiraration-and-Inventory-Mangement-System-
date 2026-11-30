package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.Category;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "freshstock.integration", matches = "true")
@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("freshstock_pbo")
class CategoryServiceTest extends ServiceDatabaseTestSupport {

    private final CategoryService service = new CategoryService();

    @Test
    void createsFindsUpdatesAndDeletesUnusedCategory() {
        Category created = track(service.create(" " + prefix + "_new "));
        assertTrue(created.getId() > 0);
        assertEquals(prefix + "_new", service.findById(created.getId()).orElseThrow().getName());
        Category changed = service.update(created.getId(), prefix + "_edited");
        assertEquals(changed.getName(), service.findById(created.getId()).orElseThrow().getName());
        assertTrue(service.findAll().stream().anyMatch(value -> value.getId() == created.getId()));
        service.delete(created.getId());
        assertTrue(service.findById(created.getId()).isEmpty());
    }

    @Test
    void rejectsDuplicateUsingDatabaseCollationAndKeepsOriginal() {
        assertThrows(ValidationException.class, () -> service.create(" " + category.getName().toLowerCase(java.util.Locale.ROOT) + " "));
        Category other = track(service.create(prefix + "_other"));
        assertThrows(ValidationException.class, () -> service.update(other.getId(), category.getName()));
        assertEquals(other.getName(), service.findById(other.getId()).orElseThrow().getName());
        assertDoesNotThrow(() -> service.update(category.getId(), category.getName()));
    }

    @Test
    void rejectsDeletionOfReferencedCategory() {
        assertThrows(ValidationException.class, () -> service.delete(category.getId()));
        assertTrue(service.findById(category.getId()).isPresent());
    }

    @Test
    void rejectsInvalidAndMissingCategory() {
        for (String name : new String[]{null, "", " \t ", "x".repeat(101)}) {
            assertThrows(ValidationException.class, () -> service.create(name));
        }
        assertThrows(ValidationException.class, () -> service.update(Long.MAX_VALUE, prefix));
        assertThrows(ValidationException.class, () -> service.delete(Long.MAX_VALUE));
    }
}
