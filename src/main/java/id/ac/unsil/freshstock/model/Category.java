package id.ac.unsil.freshstock.model;

import id.ac.unsil.freshstock.exception.ValidationException;

/**
 * Kategori pengelompokan produk makanan.
 */
public class Category {

    private final long id;
    private String name;

    public Category(String name) {
        this(0, name);
    }

    /**
     * Nilai id 0 menandakan kategori belum tersimpan.
     */
    public Category(long id, String name) {
        if (id < 0) {
            throw new ValidationException("ID kategori tidak boleh negatif.");
        }
        this.id = id;
        this.name = validateName(name);
    }

    public long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = validateName(name);
    }

    private static String validateName(String name) {
        if (name == null || name.isBlank()) {
            throw new ValidationException("Nama kategori wajib diisi.");
        }
        String normalizedName = name.strip();
        if (normalizedName.length() > 100) {
            throw new ValidationException("Nama kategori maksimal 100 karakter.");
        }
        return normalizedName;
    }
}
