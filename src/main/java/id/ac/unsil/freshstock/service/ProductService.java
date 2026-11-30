package id.ac.unsil.freshstock.service;

import id.ac.unsil.freshstock.config.JdbcTransaction;
import id.ac.unsil.freshstock.exception.DataAccessException;
import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.Category;
import id.ac.unsil.freshstock.model.FoodProduct;
import id.ac.unsil.freshstock.model.FreshFood;
import id.ac.unsil.freshstock.model.PackagedFood;
import id.ac.unsil.freshstock.repository.CategoryRepository;
import id.ac.unsil.freshstock.repository.ProductRepository;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Manajemen produk dengan validasi model, kategori, keunikan SKU, dan BR11. */
public class ProductService {

    private final ProductRepository repository = new ProductRepository();
    private final CategoryRepository categories = new CategoryRepository();
    private final JdbcTransaction transaction = new JdbcTransaction();

    public FoodProduct create(FoodProduct product) {
        FoodProduct candidate = validatedCopy(product, 0);
        return write(connection -> {
            Category category = requireCategory(connection, candidate.getCategory().getId());
            rejectDuplicate(connection, candidate);
            long id = repository.insert(connection, candidate);
            return copy(candidate, id, category);
        });
    }

    public FoodProduct update(FoodProduct product) {
        if (product == null) { throw new ValidationException("Produk wajib diisi."); }
        requireId(product.getId());
        FoodProduct candidate = validatedCopy(product, product.getId());
        return write(connection -> {
            requireLockedProduct(connection, candidate.getId());
            Category category = requireCategory(connection, candidate.getCategory().getId());
            rejectDuplicate(connection, candidate);
            // Repository menerapkan guard BR11 secara atomic dalam query UPDATE.
            if (!repository.update(connection, candidate)) {
                throw new ValidationException("Perubahan ditolak: SKU/tipe/syarat simpan terkunci setelah batch pertama, "
                        + "dan penonaktifan memerlukan seluruh saldo batch nol.");
            }
            return copy(candidate, candidate.getId(), category);
        });
    }

    public Optional<FoodProduct> findById(long id) {
        requireId(id);
        return repository.findById(id);
    }

    public List<FoodProduct> findAll() {
        return repository.findAll();
    }

    public List<FoodProduct> search(String keyword) {
        if (keyword == null) { throw new ValidationException("Kata kunci pencarian tidak boleh null."); }
        return repository.search(keyword);
    }

    public void delete(long id) {
        requireId(id);
        write(connection -> {
            requireLockedProduct(connection, id);
            if (!repository.deleteUnused(connection, id)) {
                throw new ValidationException("Produk sudah mempunyai batch atau transaksi; gunakan penonaktifan saat stok nol.");
            }
            return null;
        });
    }

    public void deactivate(long id) {
        requireId(id);
        write(connection -> {
            requireLockedProduct(connection, id);
            if (!repository.deactivate(connection, id)) {
                throw new ValidationException("Produk tidak dapat dinonaktifkan selama masih memiliki stok fisik.");
            }
            return null;
        });
    }

    private FoodProduct requireLockedProduct(Connection connection, long id) {
        return repository.findByIdForUpdate(connection, id)
                .orElseThrow(() -> new ValidationException("Produk tidak ditemukan."));
    }

    private Category requireCategory(Connection connection, long id) {
        return categories.findById(connection, id)
                .orElseThrow(() -> new ValidationException("Kategori produk tidak ditemukan."));
    }

    private void rejectDuplicate(Connection connection, FoodProduct candidate) {
        Optional<FoodProduct> existing = repository.findBySku(connection, candidate.getSku());
        if (existing.isPresent() && existing.get().getId() != candidate.getId()) {
            throw new ValidationException("SKU produk sudah digunakan.");
        }
    }

    private static FoodProduct validatedCopy(FoodProduct product, long id) {
        if (product == null || product.getCategory() == null || product.getCategory().getId() <= 0) {
            throw new ValidationException("Produk dan kategori yang sudah tersimpan wajib diisi.");
        }
        if (product.getType() == null) { throw new ValidationException("Tipe produk wajib diisi."); }
        return copy(product, id, product.getCategory());
    }

    private static FoodProduct copy(FoodProduct product, long id, Category category) {
        return switch (product.getType()) {
            case FRESH -> new FreshFood(id, product.getSku(), product.getName(), category,
                    product.getSellingPrice(), product.getMinStock(), product.getTargetStock(),
                    product.getRequiredStorage(), product.isActive());
            case PACKAGED -> new PackagedFood(id, product.getSku(), product.getName(), category,
                    product.getSellingPrice(), product.getMinStock(), product.getTargetStock(),
                    product.getRequiredStorage(), product.isActive());
        };
    }

    private <T> T write(JdbcTransaction.Work<T> work) {
        try {
            return transaction.execute(work);
        } catch (DataAccessException exception) {
            if (exception.getCause() instanceof SQLException sql && sql.getErrorCode() == 1062) {
                throw new ValidationException("SKU produk sudah digunakan.", exception);
            }
            throw exception;
        }
    }

    private static void requireId(long id) {
        if (id <= 0) { throw new ValidationException("ID produk harus positif."); }
    }
}
