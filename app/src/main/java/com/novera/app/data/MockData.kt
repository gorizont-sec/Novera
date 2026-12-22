package com.novera.app.data

import com.novera.app.data.ChKind

/**
 * MOCK DATA — satu proyek contoh "The Infinite Chronicle" agar seluruh layar konsisten.
 * Data contoh hanya untuk menunjukkan tampilan; bukan data akun sungguhan.
 * Integrasi nyata (database offline-first, sinkronisasi) ditangani tahap engineering.
 */
class World {
    val user = User("Penulis Novera", "penulis@novera.app", "PN")
    data class User(val name: String, val email: String, val initials: String)

    val series = mutableListOf(
        Series("s1", "The Infinite Chronicle",
            listOf("Fantasi", "Petualangan", "Sci-Fi"),
            listOf("epik", "multiverse", "kartografi"),
            "Arka, kartografer muda dari kota pelabuhan langit, menemukan peta hidup yang dapat menggambar ulang dunia. Bersama kru kapal Amaryllis, ia menyeberangi langit yang terbelah untuk menyatukan kembali semesta — satu peta pada satu waktu.",
            "ditulis", "Indonesia", "12 Mei 2026", "6 Des 2026",
            mutableListOf("v1", "v2"), 0)
    )
    val volumes = mutableListOf(
        Volume("v1", "s1", 1, "The Beginning",
            "Langit terbelah menjadi lima benua. Arka menemukan Peta Pertama dan memulai perjalanan bersama Amaryllis.",
            "draft", true, mutableListOf("sn1"), 0, "12 Mei 2026", "6 Des 2026"),
        Volume("v2", "s1", 2, "Beyond the Horizon", "", "ide", false,
            mutableListOf(), 1, "28 Okt 2026", "28 Okt 2026")
    )
    val seasons = mutableListOf(
        Season("sn1", "v1", 1, "First Journey",
            "Pelayaran pertama kapal Amaryllis: dari dermaga Auralin menuju celah langit yang pertama.",
            "draft", mutableListOf("a1", "a2"))
    )
    val arcs = mutableListOf(
        Arc("a1", "sn1", 1, "A New Beginning",
            "Arka meninggalkan Kota Auralin bersama Lira dan menemukan Peta Pertama di menara percetakan.",
            "Arka menemukan alasan untuk berlayar: peta ayahnya mulai \u201chidup\u201d.",
            "Tahun 102 — awal musim hujan", "ditulis",
            listOf("k1", "k2"), listOf("Kota Auralin", "Dermaga Langit"),
            "Perhatikan transisi suasana dari kota yang hening ke pelabuhan yang ramai."),
        Arc("a2", "sn1", 2, "The Hidden Path",
            "Kru Amaryllis menembus Hutan Suara mengikuti petunjuk peta yang terus berubah.",
            "Menguji kepercayaan kru: apakah peta bisa dipercaya, atau peta yang mempermainkan mereka?",
            "Tahun 102 — akhir musim hujan", "direncanakan",
            listOf("k1", "k4"), listOf("Hutan Suara"), "")
    )
    val chapters = mutableListOf(
        Chapter("p1", "v1", "sn1", null, ChKind.PROLOG, null, "Prolog — Lagu Langit Belah",
            "Malam ketika langit terbelah, dilihat dari mata pembuat peta tua di Auralin.",
            "selesai", 890, "14 Mei 2026", "20 Mei 2026", "",
            "Ada lagu yang hanya bisa didengar sekali seumur hidup, dan malam itu pembuat peta tua mendengarnya.\n\nLangit di atas Kota Auralin terbelah tanpa suara — seolah dunia sedang membuka buku yang sangat tua. Ia mencatat satu kalimat di halaman terakhir bukunya: \u201cPeta akan menemukan tangan yang layak.\u201d"),
        Chapter("c1", "v1", "sn1", "a1", ChKind.BAB, 1, "Hari Pertama",
            "Arka menyadari peta warisan ayahnya mulai bergerak.",
            "draft", 2148, "22 Mei 2026", "6 Des 2026", "Jangan lupa: jam saku Arka berhenti pukul 06.00.",
            "Langit di atas Kota Auralin pecah tepat saat jarum jam menunjuk pukul enam pagi. Tidak ada guntur, tidak ada cahaya aneh. Hanya sebuah suara rendah, seperti petikan senar raksasa yang diputar terbalik — lalu segalanya menjadi hening.\n\nArka berdiri di atap menara percetakan peta, menggenggam tabung kulit yang ditinggalkan ayahnya sepuluh tahun lalu. Di dalamnya, gulungan peta yang selama ini dianggap kosong mulai menunjukkan garis-garis tipis berwarna emas — garis yang bergerak pelan, seperti bernapas.\n\n\u201cKamu juga melihatnya, kan?\u201d Lira muncul dari pintu tangga, rambutnya masih basah oleh kabut pagi. \u201cPeta itu menunggumu, bukan menunggu siapa pun.\u201d\n\nArka tidak menjawab. Ia menyentuh garis emas pertama itu, dan untuk pertama kalinya dalam hidupnya, ia tahu ke mana ia harus pergi."),
        Chapter("c2", "v1", "sn1", "a1", ChKind.BAB, 2, "Pertemuan Tak Terduga",
            "Di dermaga langit, Arka bertemu kapten yang paling tidak ia percayai.",
            "revisi", 1372, "1 Jun 2026", "6 Des 2026", "Dialog Lira: peta yang berubah = bahasa, bukan kutukan.",
            "Kabar tentang Amaryllis datang lebih cepat daripada kata Sekar. \u201cKapal itu,\u201d ucapnya sambil menunjuk dermaga paling ujung, \u201csudah tiga kali ditolak izin berlayar, dan tetap saja tidak pernah tinggal lebih dari seminggu di pelabuhan mana pun.\u201d\n\nKapten Ilyas Veran menunggu di kaki tangga kapal, lengan menyilang, seperti orang yang sudah hafal semua pertanyaan yang akan dilontarkan. \u201cKartografer muda,\u201d sapanya, \u201cpeta di punggungmu baru saja bangun, ya? Aku bisa lihat dari sini.\u201d\n\nArka menepis keinginan untuk menarik tabung itu lebih dekat.\n\n\u201cPeta tidak memilih pemilik,\u201d jawab Arka. \u201cPeta memilih arah.\u201d\n\n\u201cBagus,\u201d kata sang kapten akhirnya. \u201cKarena arah yang kutawarkan belum pernah ada di peta mana pun.\u201d"),
        Chapter("c3", "v1", "sn1", null, ChKind.BAB, 3, "Rahasia yang Tersembunyi",
            "", "ide", 0, "2 Des 2026", "2 Des 2026", "", ""),
        Chapter("e1", "v1", "sn1", null, ChKind.EPILOG, null, "Epilog — Peta yang Menunggu",
            "", "ide", 214, "3 Jun 2026", "5 Jun 2026", "",
            "(Konsep) Di halaman terakhir buku pembuat peta tua, satu kalimat baru muncul dengan tinta emas: \u201cIa memilih arah.\u201d")
    )
    val characters = mutableListOf(
        Character("k1", "s1", "Arka Wibisana", "Arka", "Protagonis", "aktif", 19,
            "Kota Auralin", "Kartografer Kapal Amaryllis",
            "Rambut hitam ikal, mata cokelat keemasan, selalu membawa tabung peta di punggung. Memakai mantel pendek biru tua dengan jahitan emas milik guild.",
            "Rasa ingin tahu besar; pemikir; enggan mempercayai legenda sebelum melihat bukti. Cenderung menahan diri, tetapi tegas saat peta \u201cbicara\u201d.",
            "Yatim sejak 10 tahun. Dibesarkan oleh pembuat peta tua di percetakan menara Auralin. Warisan: tabung peta yang dianggap kosong.",
            "Menyatukan langit yang terbelah dan menemukan jejak orang tuanya yang hilang saat Peristiwa Langit Belah.",
            "Membaca Peta Hidup; ingatan spasial luar biasa; gambar peta tangan yang sangat presisi.",
            listOf("Lira Sanjaya" to "Sahabat pertama; satu-satunya orang yang percaya pada petanya.",
                "Vayra Daelim" to "Pemburu peta yang mengincar warisannya.",
                "Sekar Alamanda" to "Juru mesin kapal; kakak perempuan yang ia tak punya."),
            "Rahasia: ia bisa merasakan \u201cdenyut\u201d peta di jari. Konflik: takut peta mengubah dunia lebih cepat dari kemampuannya memahami.",
            0, mutableListOf(
                CharVersion("ver1", "Volume 01 — The Beginning", 19, "Mantel percetakan tua, tabung peta penyok di sudut.", "Awal cerita; belum percaya diri."),
                CharVersion("ver2", "Volume 02 — Beyond the Horizon", 20, "Jubah kartografer penuh; bekas luka tipis di tangan kanan.", "Mulai menyimpan rahasia dari kru."))),
        Character("k2", "s1", "Lira Sanjaya", "Lira", "Deuteragonis", "aktif", 20,
            "Menara Kailas", "Navigator Amaryllis",
            "Rambut kelabu terikat tinggi, mata abu-biru, goni navigator berpatch banyak dan almari alat ukur kecil di pinggang.",
            "Praktis, cepat berhitung, humor kering. Sebagai navigator, ia mempercayai angka lebih dahulu — sampai peta Arka membuktikan sebaliknya.",
            "Alumni terbaik Guild Kartograf Terang; keluar setelah berselisih soal \u201cpeta yang boleh disembunyikan\u201d.",
            "Memetakan celah langit yang belum pernah dicatat siapa pun.",
            "Navigasi bintang, triangulasi, aritmetika cepat.",
            listOf("Arka Wibisana" to "Sahabat; satu-satunya yang memanggilnya \u201cpeta hidup\u201d tanpa nada mengejek."),
            "", 2, mutableListOf(
                CharVersion("ver3", "Volume 01 — The Beginning", 20, "Goni navigator bekas guild, patch peta di lengan kiri.", ""))),
        Character("k3", "s1", "Vayra Daelim", "\u201cPemburu Peta\u201d", "Antagonis", "aktif", 34,
            "Tidak diketahui", "Pemimpin geng pemburu artefak",
            "Tinggi, berambut perak disanggul ketat, sarung tangan logam di tangan kiri yang tak pernah dilepas.",
            "Tenang seperti es; membayar mahal, menyimpan dendam lebih mahal lagi. Percaya peta milik raja, bukan milik tangan petani.",
            "Bekas kurir resmi guild; dipecat karena menyimpan salinan peta terlarang.",
            "Mengumpulkan seluruh Peta Hidup sebelum langit menyatu kembali.",
            "Menelusuri jejak peta; jaringan mata-mata di seluruh dermaga.",
            listOf("Arka Wibisana" to "Menganggap Arka \u201ckurir yang belum tahu nilai barangnya\u201d."),
            "Rahasia: tangan kirinya terbakar oleh peta yang menolak dibaca.",
            3, mutableListOf()),
        Character("k4", "s1", "Sekar Alamanda", "Sekar", "Pendukung", "aktif", 23,
            "Pelabuhan Bawah — Rantau Mas", "Juru mesin Amaryllis",
            "Rambut merah tembaga dikuncup sarung tangan kulit, pipi dengan bekas jelaga permanen.",
            "Ceria, bersuara besar, percaya semua mesin punya \u201cmood\u201d. Menyayangi Amaryllis lebih dari siapa pun di kapal.",
            "Anak tukang besi pelabuhan; membangun ulang mesin Amaryllis dari tiga kapal rusak.",
            "Membuat Amaryllis terbang lebih tinggi dari kapal mana pun yang pernah ada.",
            "Mesin uap langit, improvisasi suku cadang.",
            listOf("Arka Wibisana" to "Melindungi Arka seperti adik sendiri."),
            "", 4, mutableListOf()),
        Character("k5", "s1", "Ilyas Veran", "Kapten Ilyas", "Pendukung", "aktif", 47,
            "Dermaga Langit", "Kapten Amaryllis",
            "Cokelat kulit karena angin langit, janggut putih di dagu, mantel kapten dengan empat lapis lipatan.",
            "Sangat sedikit bicara; ketika bicara, semua orang mendengar. Menyimpan kontrak rahasia dengan guild.",
            "Legenda pelayaran celah pertama dua puluh tahun lalu; sejak itu tak pernah menceritakan apa pun.",
            "Menyelesaikan satu pelayaran terakhir yang mengikat namanya.",
            "Membaca cuaca langit; negosiasi dermaga.",
            listOf(), "", 1, mutableListOf())
    )
    val volChars = mutableListOf(
        VolumeChar("v1", "k1", "Protagonis", "ver1"),
        VolumeChar("v1", "k2", "Deuteragonis", "ver3"),
        VolumeChar("v1", "k3", "Antagonis", null),
        VolumeChar("v1", "k4", "Pendukung", null)
    )
    val world = mutableListOf(
        WorldEntry("w1", "Lokasi", "Kota Auralin",
            "Kota pelabuhan yang mengapung di lapisan awan rendah, dikenal sebagai percetakan peta tertua di Semesta Teratai. Menara percetakannya menjulang di pusat kota; semua jalur langit utama mendaftar di sana.",
            listOf("Dermaga Langit", "Guild Kartograf Terang"), "Papan nama kota ditulis dalam aksara kartografi lama."),
        WorldEntry("w2", "Lokasi", "Dermaga Langit",
            "Pelabuhan raksasa di tepi Kota Auralin; tempat kapal-kapal langit mengisi udara panas dan mendaftar izin pelayaran antar benua.",
            listOf("Kota Auralin", "Ilyas Veran"), ""),
        WorldEntry("w3", "Lokasi", "Hutan Suara",
            "Hutan di benua timur tempat semua suara berbalik arah. Penjelajah yang berbicara terlalu keras akan \u201cdidengar\u201d oleh hutan — dan hutan menjawab.",
            listOf("Arc 02 — The Hidden Path"), "Aturan: kru berbicara lewat papan tulis di dalam hutan."),
        WorldEntry("w4", "Organisasi", "Guild Kartograf Terang",
            "Guild navigator dan pembuat peta resmi. Memegang monopoli pencatatan jalur antar benua sejak Peristiwa Langit Belah.",
            listOf("Kota Auralin", "Lira Sanjaya"), "Konflik internal: guild menyembunyikan peta tertentu dari publik."),
        WorldEntry("w5", "Dunia / Realm", "Semesta Teratai",
            "Dunia tempat cerita berlangsung: lima benua langit yang terpisah sejak Peristiwa Langit Belah, mengapung di atas laut awan tak berdasar.",
            listOf("Peristiwa Langit Belah"), "Angka benua: Aural, Kaila, Vantis, Niro, dan Lumbra."),
        WorldEntry("w6", "Sistem Kekuatan / Teknologi", "Peta Hidup (Kartomansi)",
            "Sistem kekuatan dunia: peta tua tertentu dapat \u201chidup\u201d dan menggambar ulang realitas geografis sesuai kehendak pembacanya. Makin lengkap peta digabung, makin besar kuasanya.",
            listOf("Arka Wibisana", "Kompas Kailas"), "Biaya: pembaca peta kehilangan salah satu kenangan setiap kali peta digambar ulang besar."),
        WorldEntry("w7", "Item & Artefak", "Kompas Kailas",
            "Kompas pusaka yang selalu menunjuk ke \u201cpusat langit\u201d. Berhenti berputar di titik-titik tertentu — diduga bekas celah langit lama.",
            listOf("Semesta Teratai"), "Mengapa berhenti? (pertanyaan dunia — lihat Notes)"),
        WorldEntry("w8", "Budaya & Masyarakat", "Tradisi Penyeberangan",
            "Perayaan saat kapal pertama melintasi celah langit baru: seluruh kru menggantung peta kosong di tiang, ditandatangani semua penumpang.",
            listOf("Dermaga Langit"), ""),
        WorldEntry("w9", "Sejarah & Lore", "Peristiwa Langit Belah",
            "Tahun 098: langit terbelah menjadi lima benua tanpa peringatan. Peradaban lama terpisah; guild resmi berdiri untuk memetakan ulang dunia.",
            listOf("Semesta Teratai", "Prolog — Lagu Langit Belah"), ""),
        WorldEntry("w10", "Glosarium", "Pelaut Langit",
            "Sebutan bagi navigator dan kru yang memetakan serta melintasi jalur antar benua langit.",
            listOf(), "")
    )
    val timeline = mutableListOf(
        TimelineEvent("t1", "Tahun 098", "Peristiwa Langit Belah",
            "Langit terbelah menjadi lima benua. Dunia lama berakhir; era kartografi dimulai.",
            listOf("Prolog — Lagu Langit Belah", "Semesta Teratai")),
        TimelineEvent("t2", "Tahun 102 — awal musim hujan", "Arka menemukan Peta Pertama",
            "Garis emas pertama muncul di peta warisan ayahnya, tepat saat perayaan pagi di Auralin.",
            listOf("Bab 01 — Hari Pertama", "Arc 01 — A New Beginning", "Arka Wibisana")),
        TimelineEvent("t3", "Tahun 102 — musim hujan", "Amaryllis berlayar dari Dermaga Langit",
            "Izin pelayaran pertama diberikan dengan syarat rahasia dari guild. Kapal keluar saat kabut pagi masih rendah.",
            listOf("Bab 02 — Pertemuan Tak Terduga", "Arc 01 — A New Beginning", "Lira Sanjaya")),
        TimelineEvent("t4", "Tahun 102 — akhir musim hujan", "Sinyal aneh dari Hutan Suara",
            "Peta Arka menggambar jalur yang tidak ada — menunjuk ke tengah Hutan Suara. (Direncanakan untuk Arc 02.)",
            listOf("Arc 02 — The Hidden Path", "Hutan Suara"))
    )
    val notes = mutableListOf(
        Note("n1", "Checklist kontinuitas — jam saku Arka",
            "- Jam saku berhenti 06.00 saat Langit Belah\n- Bab 01: masih berhenti\n- Bab 02: mulai berdetak mundur\n- Catat di Bab 03: berdetak normal lagi?",
            listOf("Kontinuitas"), true,
            listOf("Karakter · Arka Wibisana", "Bab 02 — Pertemuan Tak Terduga"), "5 Des 2026"),
        Note("n2", "Ide pembuka alternatif Bab 01",
            "Mulai dari suara hening pagi hari, lalu potong ke atap menara — tanpa menjelaskan Langit Belah dulu. Simpan prolog sebagai bayangan.",
            listOf("Ide"), false, listOf("Bab 01 — Hari Pertama"), "4 Des 2026"),
        Note("n3", "Potongan dialog: Lira tentang peta yang berubah",
            "\u201cPeta yang berubah bukan kutukan. Itu bahasa. Dunia sedang mencoba bicara — cuma kita yang belum hafal tata bahasanya.\u201d",
            listOf("Dialog"), false,
            listOf("Bab 02 — Pertemuan Tak Terduga", "Karakter · Lira Sanjaya"), "2 Des 2026"),
        Note("n4", "Referensi nama kapal",
            "Amaryllis, Kelana, Bintang Utara, Seirama, Nyx Kecil. Hindari nama dengan awalan \u201cSS\u201d — terlalu modern untuk dunia ini.",
            listOf("Referensi"), false, listOf(), "30 Nov 2026"),
        Note("n5", "Pertanyaan dunia: mengapa Kompas Kailas berhenti?",
            "Kompas berhenti di titik-titik bekas celah. Teori: celah lama adalah \u201cluka\u201d pada Semesta Teratai. Kaitkan dengan biaya Peta Hidup.",
            listOf("Ide"), true, listOf("World · Kompas Kailas"), "1 Des 2026")
    )
    val activity = mutableListOf(
        ActivityItem("cloud", "Backup manual berhasil — 4,2 MB", "4 Des · 21.10", true),
        ActivityItem("pen", "Bab 02 — Pertemuan Tak Terduga diperbarui", "6 Des · 08.42", true),
        ActivityItem("users", "Karakter \u201cSekar Alamanda\u201d ditambahkan ke Volume 01", "1 Des · 19.03", false),
        ActivityItem("file", "Bab 03 — Rahasia yang Tersembunyi dibuat", "2 Des · 07.15", false)
    )

    // ---------- helpers ----------
    fun visibleSeries(): List<Series> = if (Flags.freshMode) emptyList() else series
    fun volOf(sid: String) = volumes.filter { it.seriesId == sid }
    fun volume(id: String) = volumes.find { it.id == id }
    fun seriesById(id: String) = series.find { it.id == id }
    fun season(id: String) = seasons.find { it.id == id }
    fun arc(id: String) = arcs.find { it.id == id }
    fun chapter(id: String) = chapters.find { it.id == id }
    fun character(id: String) = characters.find { it.id == id }
    fun seasonsOf(vid: String) = seasons.filter { it.volId == vid }
    fun arcsOf(seid: String) = arcOrder(seid).mapNotNull { arc(it) }
    fun arcOrder(seid: String): MutableList<String> = season(seid)?.arcOrder ?: mutableListOf()
    fun chaptersOfVol(vid: String) = chapters.filter { it.volId == vid }
    fun chaptersOfArc(aid: String) = chapters.filter { it.arcId == aid && it.kind == ChKind.BAB }.sortedBy { it.no ?: 0 }
    fun looseChapters(vid: String) = chapters.filter { it.volId == vid && it.arcId == null && it.kind == ChKind.BAB }.sortedBy { it.no ?: 0 }
    fun prologOf(seid: String) = chapters.find { it.seasonId == seid && it.kind == ChKind.PROLOG }
    fun epilogOf(seid: String) = chapters.find { it.seasonId == seid && it.kind == ChKind.EPILOG }
    /** Roster hanya milik Volume yang diminta (bukan seluruh world). */
    fun rosterOf(vid: String) = volChars.filter { it.volId == vid }
    fun docsOf(sid: String) = chapters.filter { volume(it.volId)?.seriesId == sid }
    fun wordsOf(sid: String) = docsOf(sid).sumOf { it.words }
    fun doneOf(sid: String) = docsOf(sid).count { it.status == "selesai" }
    fun orderedDocs(vid: String): List<Chapter> = chaptersOfVol(vid).sortedBy {
        when (it.kind) { ChKind.PROLOG -> -1; ChKind.EPILOG -> 9_999_999; else -> it.no ?: 0 }
    }
    fun nextNo(vid: String): Int = (chaptersOfVol(vid).filter { it.kind == ChKind.BAB }.maxOfOrNull { it.no ?: 0 } ?: 0) + 1
    fun recentChapters(sid: String): List<Chapter> = docsOf(sid).filter { it.words > 0 && it.kind == ChKind.BAB }
        .sortedByDescending { it.updated }.take(3)

    /**
     * Bab untuk kartu "Lanjutkan menulis" milik Series ini saja.
     * Null bila Series belum punya Bab — pemanggil wajib menampilkan empty state, bukan memaksa `first()`.
     */
    fun continueChapter(sid: String): Chapter? {
        recentChapters(sid).firstOrNull()?.let { return it }
        return docsOf(sid)
            .filter { it.kind == ChKind.BAB }
            .minWithOrNull(compareBy<Chapter> { it.no ?: Int.MAX_VALUE }.thenBy { it.created })
    }
    fun wordSummary(sid: String): String {
        val w = wordsOf(sid); return if (w >= 1000) String.format(java.util.Locale.ROOT, "%.1f ribu", w / 1000.0) else w.toString()
    }
}

/** Sumber data tunggal prototype (in-memory, tidak persisten — integrasi DB offline-first di tahap engineering). */
object MockData { val world = World() }
