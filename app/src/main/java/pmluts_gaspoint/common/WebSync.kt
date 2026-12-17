package pmluts_gaspoint.common

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Jembatan ke server web (Laravel): pesanan pembeli dikirim ke web admin, dan kurir mengambil tugas
 * yang diberikan pengelola. Identitas = token ID Firebase. Firestore tetap sumber data utama aplikasi
 * mobile; kegagalan menghubungi web hanya dicatat di log dan tidak membatalkan pesanan.
 *
 * shortcut: tanpa antrean ulang; bila web tidak terjangkau saat checkout, pesanan itu tidak muncul di web.
 */
object WebSync {

    private const val TAG = "WebSync"

    // Emulator: 10.0.2.2 = localhost komputer. Perangkat asli: pakai domain HTTPS server web.
    const val BASE_URL = "http://10.48.142.139:8000"

    private val io = Executors.newSingleThreadExecutor()

    // Status yang belum sampai ke web ("id:status") disimpan agar dikirim ulang nanti. Diisi lewat init();
    // tanpa init, kirim ulang hanya berlaku selama aplikasi hidup.
    private var prefs: SharedPreferences? = null
    private val tertundaMemori = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences("WebSync", Context.MODE_PRIVATE)
    }

    private fun tertunda(): Set<String> =
        prefs?.getStringSet("status_tertunda", emptySet())?.toSet() ?: tertundaMemori.toSet()

    private fun ubahTertunda(entri: String, tambah: Boolean) {
        val p = prefs
        if (p == null) {
            if (tambah) tertundaMemori.add(entri) else tertundaMemori.remove(entri)
            return
        }
        val set = p.getStringSet("status_tertunda", emptySet())!!.toMutableSet()
        if (if (tambah) set.add(entri) else set.remove(entri)) {
            p.edit().putStringSet("status_tertunda", set).apply()
        }
    }

    /** Pesanan pembeli yang baru dibuat di Firestore -> daftar pesanan web (menunggu persetujuan). */
    fun kirimPesanan(
        firestoreId: Int,
        pembeli: String,
        noHp: String,
        alamat: String,
        metode: String,
        total: Double,
        ringkasan: String,
        items: List<Triple<Int, String, Int>> = emptyList() // (ID produk, nama, jumlah) untuk stok web
    ) {
        val body = JSONObject()
            .put("firestore_id", firestoreId)
            .put("pembeli", pembeli)
            .put("no_hp", noHp.ifBlank { "-" })
            .put("alamat", alamat)
            .put("metode_pembayaran", metode)
            .put("total_harga", total)
            .put("ringkasan_item", ringkasan)
            .put(
                "items",
                JSONArray(items.map { (id, nama, jumlah) ->
                    JSONObject().put("produk_id", id).put("nama", nama).put("jumlah", jumlah)
                })
            )
            .toString()

        panggil("POST", "/pesanan/mobile", body) { code, _ ->
            if (code !in 200..299) Log.w(TAG, "Web menolak pesanan $firestoreId: $code")
        }
    }

    /**
     * Status pesanan yang diubah di Firestore (kurir menekan Dikirim / Selesai) -> status pesanan di web.
     * Hanya Ditugaskan (kurir menerima tugas, web menampilkan "Bertugas"), Dikirim, Selesai, dan Dibatalkan (oleh pembeli, stok web ikut kembali) yang dikirim; status lain tidak punya padanan di web. Gangguan jaringan atau
     * server (5xx) disimpan dan dicoba lagi lewat ulangiStatusTertunda; penolakan 4xx dibuang karena
     * percuma diulang. Web hanya memajukan status, jadi mengirim dua kali tidak berbahaya.
     */
    fun kirimStatus(firestoreId: Int, status: String) {
        if (status != "Ditugaskan" && status != "Dikirim" && status != "Selesai" && status != "Dibatalkan") return

        val entri = "$firestoreId:$status"
        val body = JSONObject().put("status", status).toString()

        panggil("POST", "/pesanan/mobile/$firestoreId/status", body) { code, _ ->
            when {
                code in 200..299 -> ubahTertunda(entri, false)
                code == -1 || code >= 500 -> ubahTertunda(entri, true)
                else -> {
                    Log.w(TAG, "Web menolak status $status untuk pesanan $firestoreId: HTTP $code")
                    ubahTertunda(entri, false)
                }
            }
        }
    }

    /** Kirim ulang status yang tertunda. Dipanggil berkala selagi kurir online dan saat dashboard kurir dibuka. */
    fun ulangiStatusTertunda() {
        tertunda().forEach { entri ->
            val (id, status) = entri.split(":", limit = 2).let { it[0].toIntOrNull() to it.getOrNull(1) }
            if (id != null && status != null) kirimStatus(id, status)
        }
    }

    /** ID transaksi Firestore yang ditugaskan pengelola web ke kurir yang sedang login. */
    fun ambilPenugasan(onResult: (List<Int>) -> Unit) {
        panggil("GET", "/kurir/penugasan/mobile", null) { code, hasil ->
            if (code != 200 || hasil == null) {
                Log.w(TAG, "Web menolak ambil penugasan: $code")
                return@panggil
            }
            val larik = JSONObject(hasil).optJSONArray("penugasan") ?: return@panggil
            onResult((0 until larik.length()).map { larik.getInt(it) })
        }
    }

    private fun panggil(method: String, path: String, json: String?, onDone: (Int, String?) -> Unit) {
        val user = FirebaseAuth.getInstance().currentUser ?: return

        user.getIdToken(false).addOnSuccessListener { token ->
            io.execute {
                try {
                    val conn = URL(BASE_URL + path).openConnection() as HttpURLConnection
                    conn.requestMethod = method
                    conn.connectTimeout = 5000
                    conn.readTimeout = 5000
                    conn.setRequestProperty("Authorization", "Bearer ${token.token}")
                    conn.setRequestProperty("Accept", "application/json")
                    FcmHelper.token?.let { conn.setRequestProperty("X-FCM-Token", it) }
                    if (json != null) {
                        conn.doOutput = true
                        conn.setRequestProperty("Content-Type", "application/json")
                        conn.outputStream.use { it.write(json.toByteArray()) }
                    }
                    val code = conn.responseCode
                    val hasil = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
                    conn.disconnect()
                    onDone(code, hasil)
                } catch (e: Exception) {
                    Log.w(TAG, "Gagal menghubungi web: $path", e)
                    onDone(-1, null)
                }
            }
        }
    }
}
