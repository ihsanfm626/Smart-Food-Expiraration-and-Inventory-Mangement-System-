package id.ac.unsil.freshstock.controller;

import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.Category;
import id.ac.unsil.freshstock.model.FoodProduct;
import id.ac.unsil.freshstock.service.CategoryService;
import id.ac.unsil.freshstock.service.ProductService;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Pengelolaan master kategori dan produk sesuai pembagian controller OOD. */
public class ProductController extends ControllerSupport {

    private final CategoryService categories;
    private final ProductService products;

    public ProductController(AdminSession session) { this(session, new CategoryService(), new ProductService()); }

    public ProductController(AdminSession session, CategoryService categories, ProductService products) {
        super(session);
        this.categories = Objects.requireNonNull(categories);
        this.products = Objects.requireNonNull(products);
    }

    public ControllerResult<List<Category>> loadCategories() { return authenticated(state -> List.copyOf(categories.findAll())); }

    public ControllerResult<Category> createCategory(String name) { return authenticated(state -> categories.create(name)); }

    public ControllerResult<Category> updateCategory(long id, String name) {
        return authenticated(state -> { requirePositive(id, "ID kategori"); return categories.update(id, name); });
    }

    public ControllerResult<Void> deleteCategory(long id) {
        return authenticated(state -> { requirePositive(id, "ID kategori"); categories.delete(id); return null; });
    }

    public ControllerResult<FoodProduct> createProduct(FoodProduct product) {
        return authenticated(state -> { requireProduct(product); return products.create(product); });
    }

    public ControllerResult<FoodProduct> updateProduct(FoodProduct product) {
        return authenticated(state -> {
            requireProduct(product); requirePositive(product.getId(), "ID produk"); return products.update(product);
        });
    }

    public ControllerResult<List<FoodProduct>> loadProducts() { return authenticated(state -> List.copyOf(products.findAll())); }

    public ControllerResult<List<FoodProduct>> searchProducts(String keyword) {
        return authenticated(state -> List.copyOf(products.search(keyword)));
    }

    public ControllerResult<Optional<FoodProduct>> findProduct(long id) {
        return authenticated(state -> { requirePositive(id, "ID produk"); return products.findById(id); });
    }

    public ControllerResult<Void> deleteProduct(long id) {
        return authenticated(state -> { requirePositive(id, "ID produk"); products.delete(id); return null; });
    }

    public ControllerResult<Void> deactivateProduct(long id) {
        return authenticated(state -> { requirePositive(id, "ID produk"); products.deactivate(id); return null; });
    }

    private static void requireProduct(FoodProduct product) {
        if (product == null) { throw new ValidationException("Produk wajib diisi."); }
    }
}
