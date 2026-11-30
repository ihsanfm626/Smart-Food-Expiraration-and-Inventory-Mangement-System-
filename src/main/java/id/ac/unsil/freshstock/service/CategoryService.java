package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.config.JdbcTransaction;
import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.Category;
import id.ac.unsil.freshstock.repository.CategoryRepository;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Validasi dan manajemen kategori tanpa SQL pada lapisan service. */
public class CategoryService {

    private final CategoryRepository repository = new CategoryRepository();
    private final JdbcTransaction transaction = new JdbcTransaction();

    public Category create(String name) {
        Category candidate = new Category(name);
        return write(connection -> {
            rejectDuplicate(connection, candidate);
            return new Category(repository.insert(connection, candidate), candidate.getName());
        });
    }

    public Category update(long id, String name) {
        requireId(id);
        Category candidate = new Category(id, name);
        return write(connection -> {
            repository.findById(connection, id)
                    .orElseThrow(() -> new ValidationException("Kategori tidak ditemukan."));
            rejectDuplicate(connection, candidate);
            if (!repository.update(connection, candidate)) {
                throw new ValidationException("Kategori tidak berhasil diubah.");
            }
            return candidate;
        });
    }

    public Optional<Category> findById(long id) {
        requireId(id);
        return repository.findById(id);
    }

    public List<Category> findAll() {
        return repository.findAll();
    }

    public void delete(long id) {
        requireId(id);
        write(connection -> {
            if (!repository.deleteUnused(connection, id)) {
                throw new ValidationException("Kategori tidak ditemukan atau masih dipakai produk.");
            }
            return null;
        });
    }

    private void rejectDuplicate(Connection connection, Category candidate) {
        Optional<Category> existing = repository.findByName(connection, candidate.getName());
        if (existing.isPresent() && existing.get().getId() != candidate.getId()) {
            throw new ValidationException("Nama kategori sudah digunakan.");
        }
    }

    private <T> T write(JdbcTransaction.Work<T> work) {
        try {
            return transaction.execute(work);
        } catch (DataAccessException exception) {
            if (exception.getCause() instanceof SQLException sql) {
                if (sql.getErrorCode() == 1062) {
                    throw new ValidationException("Nama kategori sudah digunakan.", exception);
                }
                if (sql.getErrorCode() == 1451) {
                    throw new ValidationException("Kategori masih dipakai produk.", exception);
                }
            }
            throw exception;
        }
    }

    private static void requireId(long id) {
        if (id <= 0) { throw new ValidationException("ID kategori harus positif."); }
    }
}
