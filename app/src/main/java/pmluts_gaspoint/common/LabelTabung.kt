package pmluts_gaspoint.common

/** Logika murni (tanpa Android) untuk label hasil model TFLite dan pencocokannya ke daftar produk. */
object LabelTabung {

    /** labels.txt: satu label per baris. Format ekspor Teachable Machine ("0 Gas 3kg") juga diterima. */
    fun parse(teks: String): List<String> =
        teks.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { it.replace(Regex("^\\d+\\s+"), "") }

    /**
     * Indeks produk yang cocok dengan label, atau null. Urutan: nama produk memuat label utuh,
     * lalu semua kata label ada di nama produk (spasi diabaikan, jadi "3kg" cocok dengan "3 kg").
     */
    fun cocokkan(label: String, namaProduk: List<String>): Int? {
        val utuh = normal(label)
        if (utuh.isEmpty()) return null

        namaProduk.indexOfFirst { normal(it).contains(utuh) }.takeIf { it >= 0 }?.let { return it }

        val kata = label.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return namaProduk.indexOfFirst { n -> normal(n).let { nn -> kata.all { nn.contains(it) } } }
            .takeIf { it >= 0 }
    }

    private fun normal(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
}
