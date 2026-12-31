package com.novera.app.util

import java.time.LocalDate

/** Tanggal Hijriah (bulan 1–12, tanggal 1–30) — dikonversi oleh [HijriDates]. */
data class HijriDate(val year: Int, val month: Int, val day: Int)

/** Ikon status bar khusus per perayaan (semua vektor monokrom). */
enum class GreetingIcon { PARTY, TREE, CRESCENT, MOSQUE, FLAG, STAR, SPARK, HEART, BOOK }

/**
 * Satu ucapan yang siap dikirim sebagai notifikasi.
 * [key] unik per perayaan/tahun (dipakai supaya tiap ucapan hanya muncul SEKALI).
 */
data class Greeting(
    val key: String,
    val title: String,
    val body: String,
    val icon: GreetingIcon,
    val colorKey: String
) {
    companion object {
        const val GOLD = "gold"; const val CYAN = "cyan"; const val GREEN = "green"
        const val RED = "red"; const val PURPLE = "purple"; const val BLUE = "blue"
    }
}

/**
 * GreetingEngine (v0.9.38) — menentukan ucapan untuk sebuah hari, MURNI JVM.
 *
 * Input tanggal Masehi + Hijriah (dikonversi pemanggil lewat [HijriDates]) + jam,
 * sehingga aturan dapat diuji deterministik tanpa kalender sistem. Teks ucapan
 * sengaja hidup di sini (bukan resources) agar variasi per tahun mudah diuji;
 * penanda tangan "Tim Novera & Gorizont" konsisten di semua ucapan.
 *
 * Prioritas bila beberapa perayaan bertabrakan di hari yang sama:
 * Idul Fitri > Idul Adha > Ramadan > Tahun Baru Hijriah > Maulid > Isra Mi'raj >
 * Tahun Baru Masehi > Natal > Kemerdekaan > Tahun Baru Imlek > hari nasional lain.
 */
object GreetingEngine {

    const val SIGNATURE = "— Tim Novera & Gorizont, pemilik Novera"

    /** Pilih variasi teks deterministik dari [seed] (tahun) supaya tiap tahun berbeda. */
    fun pick(variants: List<String>, seed: Int): String {
        if (variants.isEmpty()) return ""
        val idx = ((seed % variants.size) + variants.size) % variants.size
        return variants[idx]
    }

    /**
     * Ucapan untuk [date] (Masehi), [hijri] (bila tersedia) dan [hour] (0–23).
     * Mengembalikan `null` bila hari biasa. Ramadan menghasilkan ucapan harian:
     * pagi "menjalani puasa", sore (17–20) "selamat berbuka".
     */
    fun forDate(date: LocalDate, hijri: HijriDate?, hour: Int, seed: Int = date.year): Greeting? {
        val iso = date.toString()
        if (hijri != null) {
            val hy = hijri.year
            when {
                hijri.month == 10 && hijri.day == 1 -> return Greeting(
                    "eidfitr-$hy-1",
                    "Selamat Hari Raya Idul Fitri $hy H",
                    pick(listOf(
                        "Mohon maaf lahir dan batin dari kami di Tim Novera dan Gorizont, pemilik Novera. " +
                            "Setelah sebulan berpuasa, semoga hari kemenangan ini membawa hati yang lebih ringan " +
                            "dan cerita yang lebih hangat untuk ditulis.\n$SIGNATURE",
                        "Taqabbalallahu minna wa minkum. Mohon maaf lahir dan batin — dari seluruh Tim Novera " +
                            "dan Gorizont. Selamat Idul Fitri, selamat berkumpul, dan selamat menulis bab baru " +
                            "dengan hati yang bersih.\n$SIGNATURE"
                    ), seed),
                    GreetingIcon.MOSQUE, Greeting.GREEN
                )
                hijri.month == 10 && hijri.day == 2 -> return Greeting(
                    "eidfitr-$hy-2",
                    "Hari kedua Lebaran",
                    "Masih suasana Idul Fitri — jangan lupa jenguk kerabat yang belum terjangkau, " +
                        "dan simpan sedikit waktu untuk satu paragraf cerita.\n$SIGNATURE",
                    GreetingIcon.MOSQUE, Greeting.GREEN
                )
                hijri.month == 12 && hijri.day == 10 -> return Greeting(
                    "eidadha-$hy",
                    "Selamat Hari Raya Idul Adha $hy H",
                    pick(listOf(
                        "Dari kami di Tim Novera dan Gorizont: selamat Idul Adha. Semoga pengorbanan kecil " +
                            "yang kita latih hari ini — konsistensi, kesabaran, niat baik — ikut mengalir ke " +
                            "tangan yang menulis.\n$SIGNATURE",
                        "Selamat Idul Adha $hy H dari Tim Novera dan Gorizont. Hari ini tentang memberi; " +
                            "besok, tentang menuliskannya.\n$SIGNATURE"
                    ), seed),
                    GreetingIcon.MOSQUE, Greeting.GREEN
                )
                hijri.month == 9 -> {
                    if (hijri.day == 1) return Greeting(
                        "ramadan-start-$hy",
                        "Marhaban ya Ramadan $hy H",
                        pick(listOf(
                            "Ramadan tiba. Dari kami di Tim Novera dan Gorizont: semoga puasamu lancar, " +
                                "hati ikut tenang, dan mata tetap segar untuk satu bab pendek setelah sahur.\n$SIGNATURE",
                            "Selamat menempuh bulan Ramadan $hy H. Tim Novera dan Gorizont mendoakan agar " +
                                "hari-harimu penuh barokah — dan draftmu pun ikut selesai.\n$SIGNATURE"
                        ), seed),
                        GreetingIcon.CRESCENT, Greeting.GREEN
                    )
                    val berbuka = hour in 17..20
                    return Greeting(
                        "ramadan-${if (berbuka) "buka" else "puasa"}-$iso",
                        if (berbuka) "Selamat berbuka puasa" else "Selamat menjalani puasa",
                        if (berbuka) {
                            pick(listOf(
                                "Sudah waktunya berbuka. Dari Tim Novera dan Gorizont: makan dengan nikmat, " +
                                    "istirahat sejenak — kalau masih ada tenaga, satu paragraf pendek sudah cukup untuk hari ini.\n$SIGNATURE",
                                "Selamat berbuka puasa dari kami di Tim Novera dan Gorizont. Setelah ini, " +
                                    "narasi malam biasanya mengalir lebih tenang.\n$SIGNATURE"
                            ), seed + date.dayOfMonth)
                        } else {
                            pick(listOf(
                                "Selamat menjalani puasa. Semoga hari ini lapar dan hausnya jadi pengingat " +
                                    "bahwa draft yang sabar juga akan selesai.\n$SIGNATURE",
                                "Hari ke-${hijri.day} Ramadan. Dari Tim Novera dan Gorizont: tetap semangat, " +
                                    "sedikit-sedikit menulis juga berarti menulis.\n$SIGNATURE"
                            ), seed + date.dayOfMonth)
                        },
                        GreetingIcon.CRESCENT, Greeting.GREEN
                    )
                }
                hijri.month == 1 && hijri.day == 1 -> return Greeting(
                    "hijri-newyear-$hy",
                    "Selamat Tahun Baru Hijriah $hy H",
                    pick(listOf(
                        "Tahun baru penanggalan Islam dimulai. Dari Tim Novera dan Gorizont: semoga $hy H " +
                            "menjadi tahun yang lebih tertata — termasuk untuk daftar bab yang panjang.\n$SIGNATURE",
                        "Selamat Tahun Baru Islam $hy H dari kami di Tim Novera dan Gorizont. " +
                            "Satu muharram, satu niat baik: menulis lebih rutin.\n$SIGNATURE"
                    ), seed),
                    GreetingIcon.CRESCENT, Greeting.GREEN
                )
                hijri.month == 3 && hijri.day == 12 -> return Greeting(
                    "mawlid-$hy",
                    "Maulid Nabi Muhammad ﷺ $hy H",
                    "Dari Tim Novera dan Gorizont: semoga teladan beliau dalam kejujuran dan kasih " +
                        "menyertai setiap karakter yang kamu ciptakan.\n$SIGNATURE",
                    GreetingIcon.CRESCENT, Greeting.GREEN
                )
                hijri.month == 7 && hijri.day == 27 -> return Greeting(
                    "isra-miraj-$hy",
                    "Isra Mi'raj $hy H",
                    "Dari Tim Novera dan Gorizont: semoga perjalanan malam ini mengingatkan bahwa " +
                        "setiap proses — termasuk menulis — punya matahari terbitnya.\n$SIGNATURE",
                    GreetingIcon.STAR, Greeting.PURPLE
                )
            }
        }
        // ----- Hari Masehi tetap -----
        when {
            date.monthValue == 1 && date.dayOfMonth == 1 -> return Greeting(
                "newyear-${date.year}",
                "Selamat Tahun Baru ${date.year}",
                pick(listOf(
                    "Dari kami di Tim Novera dan Gorizont, pemilik Novera: selamat tahun baru ${date.year}. " +
                        "Tahun lalu mungkin belum selesai — dan tidak apa-apa. Tulis satu baris hari ini, " +
                        "biar ceritamu tahu kamu masih ada.\n$SIGNATURE",
                    "Selamat Tahun Baru ${date.year}! Tim Novera dan Gorizont menyemangatimu: " +
                        "tidak ada target yang harus sempurna, hanya bab yang menunggu untuk dimulai.\n$SIGNATURE"
                ), seed),
                GreetingIcon.PARTY, Greeting.GOLD
            )
            date.monthValue == 12 && date.dayOfMonth == 25 -> return Greeting(
                "christmas-${date.year}",
                "Selamat Natal ${date.year}",
                pick(listOf(
                    "Damai di bumi. Dari Tim Novera dan Gorizont: selamat Natal bagi yang merayakan — " +
                        "semoga malam ini hangat, tenang, dan penuh cerita yang layak ditulis.\n$SIGNATURE",
                    "Selamat Natal ${date.year} dari kami di Tim Novera dan Gorizont. " +
                        "Beri dirimu satu malam tenang; cerita akan menunggu.\n$SIGNATURE"
                ), seed),
                GreetingIcon.TREE, Greeting.RED
            )
            date.monthValue == 8 && date.dayOfMonth == 17 -> return Greeting(
                "independence-${date.year}",
                "Dirgahayu Republik Indonesia ke-${date.year - 1945}",
                pick(listOf(
                    "Merdeka! Dari Tim Novera dan Gorizont: terima kasih sudah menulis cerita Indonesia. " +
                        "Semoga karyamu ikut memerdekakan pembacanya.\n$SIGNATURE",
                    "Selamat Hari Kemerdekaan ${date.year - 1945} dari Tim Novera dan Gorizont. " +
                        "Hari ini boleh libur menulis — cerita sudah tahu jalannya sendiri.\n$SIGNATURE"
                ), seed),
                GreetingIcon.FLAG, Greeting.RED
            )
            date.monthValue == 4 && date.dayOfMonth == 21 -> return Greeting(
                "kartini-${date.year}",
                "Hari Kartini ${date.year}",
                "Dari Tim Novera dan Gorizont: semoga suara dan gagasanmu — di halaman maupun di dunia — " +
                    "selalu punya ruang.\n$SIGNATURE",
                GreetingIcon.BOOK, Greeting.PURPLE
            )
            date.monthValue == 11 && date.dayOfMonth == 10 -> return Greeting(
                "heroes-${date.year}",
                "Hari Pahlawan ${date.year}",
                "Dari Tim Novera dan Gorizont: pahlawan dalam ceritamu belum tentu berpedang — " +
                    "kadang mereka hanya konsisten menulis.\n$SIGNATURE",
                GreetingIcon.STAR, Greeting.RED
            )
            date.monthValue == 12 && date.dayOfMonth == 31 -> return Greeting(
                "nye-${date.year}",
                "Malam Tahun Baru",
                pick(listOf(
                    "Setengah jam sebelum tahun berganti. Dari Tim Novera dan Gorizont: tutup tahun ini dengan " +
                        "satu kalimat yang kamu banggakan, lalu buka halaman baru.\n$SIGNATURE",
                    "Malam silantar tahun ${date.year}. Tim Novera dan Gorizont ada di sini — " +
                        "selalu ada ruang untuk cerita berikutnya.\n$SIGNATURE"
                ), seed),
                GreetingIcon.SPARK, Greeting.GOLD
            )
        }
        return null
    }

    /** Ucapan Tahun Baru Imlek (bulan pertama kalender Cina, tanggal 1) — dipanggil pemanggil setelah cek [HijriDates]. */
    fun imlek(date: LocalDate): Greeting? {
        if (!HijriDates.isChineseNewYear(date)) return null
        return Greeting(
            "imlek-${date.year}",
            "Selamat Tahun Baru Imlek ${date.year}",
            "Dari Tim Novera dan Gorizont: semoga tahun baru ini membawa rejeki, kesehatan, dan " +
                "banyak ide cerita yang berani.\n$SIGNATURE",
            GreetingIcon.PARTY, Greeting.RED
        )
    }

    /**
     * Notifikasi kerinduan bila pengguna tidak membuka aplikasi [daysInactive] hari.
     * Bucket: 3, 7, 14, 30 hari → masing-masing SEKALI (kunci `miss-<hari>`), variasi teks per seed.
     */
    fun nudgeFor(daysInactive: Long, seed: Int): Greeting? {
        val bucket = when {
            daysInactive >= 30 -> 30
            daysInactive >= 14 -> 14
            daysInactive >= 7 -> 7
            daysInactive >= 3 -> 3
            else -> return null
        }
        val g = when (bucket) {
            3 -> Greeting(
                "miss-3", "Novera merindukanmu",
                pick(listOf(
                    "Sudah tiga hari kamu tidak muncul. Series terakhirmu masih di tempat yang sama — " +
                        "dia tidak marah, hanya menunggu satu kalimat.\n$SIGNATURE",
                    "Hai, sudah 3 hari. Tulis satu baris saja hari ini; itu sudah cukup untuk memulai lagi.\n$SIGNATURE"
                ), seed),
                GreetingIcon.HEART, Greeting.RED
            )
            7 -> Greeting(
                "miss-7", "Seminggu tanpa Novera",
                pick(listOf(
                    "Seminggu berlalu. Dari Tim Novera dan Gorizont: kerinduan terhadap cerita adalah tanda " +
                        "dia masih hidup — datang dan sapa dia sebentar.\n$SIGNATURE",
                    "Seminggu sudah. Kalau buntu, buka bab lama dan baca ulang satu paragraf yang kamu suka.\n$SIGNATURE"
                ), seed),
                GreetingIcon.HEART, Greeting.PURPLE
            )
            14 -> Greeting(
                "miss-14", "Dua minggu, ceritamu masih menunggu",
                pick(listOf(
                    "Dua minggu bukan akhir. Banyak penulis besar pun pernah berhenti sebentar — " +
                        "yang penting mereka kembali. Selamat kembali, kalau kamu membaca ini.\n$SIGNATURE",
                    "Ceritamu sudah dua minggu menunggu. Tidak perlu menulis banyak; cukup buka dan lihat " +
                        "sejauh mana kamu sudah sampai.\n$SIGNATURE"
                ), seed),
                GreetingIcon.BOOK, Greeting.BLUE
            )
            else -> Greeting(
                "miss-30", "Novera masih menyimpan tulisanmu",
                pick(listOf(
                    "Sebulan sudah. Tenang — semua naskahmu tersimpan aman di perangkat. Kalau mau mulai " +
                        "lagi, kami dari Tim Novera dan Gorizont menyambutmu tanpa pertanyaan.\n$SIGNATURE",
                    "Sudah sebulan. Naskahmu tidak ke mana-mana, dan tidak ada tenggat di sini. " +
                        "Satu paragraf hari ini sudah kemenangan.\n$SIGNATURE"
                ), seed),
                GreetingIcon.BOOK, Greeting.BLUE
            )
        }
        return g
    }

    /** Sambutan pertama yang lebih hangat (dipakai [NoveraNotifications.welcomeOnce]). */
    fun welcome(): Greeting = Greeting(
        key = "welcome",
        title = "Selamat datang di Novera, Penulis",
        body = "Naskahmu kini punya rumah yang aman di perangkat ini — tanpa server, tanpa akun.\n\n" +
            "Tiga langkah kecil untuk mulai:\n" +
            "1. Buat Series pertamamu dari tombol + di Beranda.\n" +
            "2. Tulis satu bab, lalu ketuk ✓ di editor agar semuanya tersimpan.\n" +
            "3. Aktifkan Auto-backup ZIP di Cadangan & Cloud supaya tulisanmu selalu bisa dipulihkan.\n\n" +
            "Kami dari Tim Novera dan Gorizont menyemangatimu. Selamat menulis!",
        icon = GreetingIcon.SPARK,
        colorKey = Greeting.GOLD
    )

    // ------------------------------------------------ v0.9.39: tips & update

    /** Tips menulis singkat (rotasi deterministik per hari). */
    val TIPS: List<String> = listOf(
        "Tulis satu kalimat pembuka yang bisa kamu baca ulang besok tanpa malu. Itu saja untuk hari ini.",
        "Kalau buntu, pindahkan adegan ke tempat lain. Ruang baru sering membawa dialog baru.",
        "Beri tokohmu satu kebiasaan kecil yang aneh — pembaca mengingatnya lebih lama daripada namanya.",
        "Simpan kalimat favoritmu di Catatan. Suatu saat ia menjadi pembuka bab.",
        "Sebelum menulis, baca ulang paragraf terakhir dengan suara keras. Telinga menemukan apa yang mata lewatkan.",
        "Target harian boleh cuma 150 kata. Konsisten mengalahkan besar.",
        "Hapus satu kata dari kalimat terakhirmu. Hampir selalu jadi lebih kuat."
    )

    /** Tips saat tidak ada hari spesial (sekali per hari, kunci `tip-<tanggal>`). */
    fun tipFor(date: LocalDate): Greeting? {
        if (date.monthValue == 1 && date.dayOfMonth == 1) return null   // hari besar: jangan bertabrakan
        val tip = pick(TIPS, date.dayOfYear)
        return Greeting(
            "tip-$date",
            "Tips menulis dari Novera",
            "$tip\n$SIGNATURE",
            GreetingIcon.BOOK, Greeting.CYAN
        )
    }

    /** Notifikasi "Update tersedia" (dedupe per versi; dibangun dispatcher). */
    fun updateAvailable(version: String, summary: String): Greeting = Greeting(
        key = "update-$version",
        title = "Novera $version tersedia",
        body = if (summary.isBlank()) "Rilis baru siap diunduh — buka Novera, lalu ketuk Lihat Update.\n$SIGNATURE"
            else "Rilis baru siap diunduh: $summary\n$SIGNATURE",
        icon = GreetingIcon.SPARK,
        colorKey = Greeting.GOLD
    )
}
