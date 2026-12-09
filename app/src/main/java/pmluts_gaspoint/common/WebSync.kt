package pmluts_gaspoint.common

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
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
    const val BASE_URL = "http://10.66.63.139:8000"

    private val io = Executors.newSingleThreadExecutor()

    /** Pesanan pembeli yang baru dibuat di Firestore -> daftar pesanan web (menunggu persetujuan). */
    fun kirimPesanan(
        firestoreId: Int,
        pembeli: String,
        noHp: String,
        alamat: String,
        metode: String,
        total: Double,
        ringkasan: String
    ) {
        val body = JSONObject()
            .put("firestore_id", firestoreId)
            .put("pembeli", pembeli)
            .put("no_hp", noHp.ifBlank { "-" })
            .put("alamat", alamat)
            .put("metode_pembayaran", metode)
            .put("total_harga", total)
            .put("ringkasan_item", ringkasan)
            .toString()

        panggil("POST", "/pesanan/mobile", body) { code, _ ->
            if (code !in 200..299) Log.w(TAG, "Web menolak pesanan $firestoreId: $code")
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
                }
            }
        }
    }
}
