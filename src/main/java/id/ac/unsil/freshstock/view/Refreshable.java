package id.ac.unsil.freshstock.view;

/** Halaman dimuat ulang ketika dibuka agar tidak menampilkan saldo lama. */
public interface Refreshable {
    void refresh();
    default void onHide() { }
}
