package com.novera.app.util

/**
 * FaqCatalog (v0.9.22) — isi tab FAQs di layar Pengaturan.
 *
 * Murni Kotlin (tanpa Android) supaya pencariannya bisa diuji di JVM lewat
 * `FaqCatalogTest`. Urutan kategori mengikuti urutan kemunculan pertama, dan
 * urutan pertanyaan di dalam kategori mengikuti urutan daftar di bawah.
 */
object FaqCatalog {

    data class Item(val category: String, val question: String, val answer: String)

    fun items(): List<Item> = listOf(
        Item(
            "Dasar",
            "Apakah naskahku aman tanpa internet?",
            "Ya. Novera bekerja offline-first: menulis tetap berjalan dan naskah tersimpan di perangkat."
        ),
        Item(
            "Dasar",
            "Di mana naskah Novera disimpan?",
            "Naskah utama tersimpan di dalam aplikasi. Folder pilihanmu hanya dipakai untuk cadangan ZIP dan impor ZIP."
        ),
        Item(
            "Naskah & Struktur",
            "Apa bedanya Arc dan Bab?",
            "Arc adalah pengelompokan alur yang memuat beberapa Bab. Isi naskah selalu ada di Bab, tidak digandakan di Arc."
        ),
        Item(
            "Naskah & Struktur",
            "Apakah Season wajib?",
            "Tidak. Kamu bisa menulis langsung dengan Bab di bawah Volume, atau memakai Season bila strukturnya kompleks."
        ),
        Item(
            "Naskah & Struktur",
            "Bisakah karakter dipakai di banyak Volume?",
            "Bisa. Character Library tingkat Series menyimpan profil utama; setiap Volume cukup memilih karakternya."
        ),
        Item(
            "Hitungan Kata",
            "Apa arti empat mode hitung kata?",
            "Literal menghitung karakter, CJK menghitung karakter Asia Timur, Kata-kata menghitung kata, dan Semua menggabungkan kata dengan karakter CJK."
        ),
        Item(
            "Hitungan Kata",
            "Bisakah mode awal diubah?",
            "Bisa. Buka Pengaturan → Opsi, pilih mode hitung kata awal, lalu buka Statistik & Kata. Mode itu langsung terpilih."
        ),
        Item(
            "Berkas & Cadangan",
            "Bagaimana cara mencadangkan naskah?",
            "Buka Manajemen Berkas, pilih folder penyimpanan, lalu ketuk Cadangkan ZIP. Satu berkas ZIP berisi file .txt sesuai hierarki Series, Volume, Season, Arc, dan Bab."
        ),
        Item(
            "Berkas & Cadangan",
            "Bagaimana cara mengimpor naskah dari ZIP?",
            "Siapkan ZIP dengan struktur folder Novera, lalu buka Manajemen Berkas dan ketuk Impor ZIP. Setiap berkas .txt menjadi satu bab."
        ),
        Item(
            "Berkas & Cadangan",
            "Bolehkah melewati langkah memilih folder?",
            "Boleh. Tekan Lewati untuk sekarang. Kamu bisa memilih folder kapan saja dari Manajemen Berkas."
        ),
        Item(
            "Berkas & Cadangan",
            "Mengapa cadangan gagal?",
            "Biasanya karena izin folder dicabut. Pilih ulang folder penyimpanan di Manajemen Berkas, lalu coba lagi."
        ),
        Item(
            "Privasi",
            "Apakah Novera mengirim data ke internet?",
            "Tidak. Prototype ini tidak mengunggah naskah. Pemeriksaan pembaruan hanya menghubungi GitHub Releases."
        ),
        Item(
            "Privasi",
            "Apakah tema gelap bisa diganti?",
            "Bisa. Buka Pengaturan → Opsi → Tampilan. Pilihan Gelap, Terang, dan Ikuti Sistem tersimpan permanen."
        ),
        Item(
            "Privasi",
            "Bagaimana mengurangi animasi?",
            "Aktifkan Kurangi gerakan di Pengaturan → Opsi. Novera juga selalu mengikuti pengaturan animasi sistem."
        )
    )

    /** Saring pertanyaan berdasarkan kata kunci; kueri kosong mengembalikan semua. */
    fun search(query: String, all: List<Item> = items()): List<Item> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return all
        return all.filter {
            it.question.lowercase().contains(needle) ||
                it.answer.lowercase().contains(needle) ||
                it.category.lowercase().contains(needle)
        }
    }

    /** Kelompokkan hasil per kategori, urutan kategori mengikuti kemunculan pertama. */
    fun grouped(found: List<Item>): List<Pair<String, List<Item>>> =
        found.groupBy { it.category }.map { (category, list) -> category to list }
}
