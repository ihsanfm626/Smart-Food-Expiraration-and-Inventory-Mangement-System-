package id.ac.unsil.freshstock.model;

/**
 * Status batch dalam urutan prioritas evaluasi sesuai aturan bisnis.
 * Status dihitung oleh aplikasi dan tidak disimpan sebagai kolom database.
 */
public enum BatchStatus {
    HABIS,
    KEDALUWARSA,
    KARANTINA,
    PRIORITAS,
    MENDEKATI,
    PERHATIAN,
    AMAN
}
