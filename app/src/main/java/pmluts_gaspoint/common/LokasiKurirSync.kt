package pmluts_gaspoint.common

import android.annotation.SuppressLint
import android.content.Context
import android.os.Looper
import android.util.Log
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.auth.FirebaseAuth
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Mengirim posisi kurir ke server web (tabel lokasi_kurir) selama status kerja aktif,
 * supaya muncul di Peta Kurir milik pengelola. Identitas = token ID Firebase.
 *
 * shortcut: hanya jalan selama proses aplikasi hidup (tanpa foreground service); tambahkan
 * foreground service bila kurir perlu terlacak saat aplikasi ditutup.
 */
object LokasiKurirSync {

    private const val TAG = "LokasiKurirSync"

    private const val URL_LOKASI = "${WebSync.BASE_URL}/kurir/lokasi/mobile"
    private const val INTERVAL_MS = 10_000L // sama dengan polling peta di web

    private val io = Executors.newSingleThreadExecutor()
    private var callback: LocationCallback? = null
    private val sudahDiterima = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>() // tiap tugas diproses sekali per sesi kerja, kecuali gagal

    /** Izin lokasi harus sudah diberikan (lihat LokasiHelper). */
    @SuppressLint("MissingPermission")
    fun mulai(context: Context, username: String) {
        if (callback != null) return

        WebSync.init(context)

        val cb = object : LocationCallback() {
            override fun onLocationResult(hasil: LocationResult) {
                val l = hasil.lastLocation ?: return
                kirim("POST", "latitude=${l.latitude}&longitude=${l.longitude}")
                // Kurir online = siap menerima tugas dari pengelola web; status yang gagal terkirim dicoba lagi.
                WebSync.ulangiStatusTertunda()
                WebSync.ambilPenugasan { ids ->
                    ids.filter { sudahDiterima.add(it) }
                        .forEach { id ->
                            // Gagal (jaringan / aturan Firestore): lepas penanda supaya dicoba lagi 10 detik kemudian.
                            FirestoreRepository.terimaPenugasanWeb(id, username) { sudahDiterima.remove(id) }
                        }
                }
            }
        }
        callback = cb

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, INTERVAL_MS).build()
        LocationServices.getFusedLocationProviderClient(context.applicationContext)
            .requestLocationUpdates(request, cb, Looper.getMainLooper())
    }

    /** Status kerja nonaktif: berhenti mengirim dan hapus posisi dari peta. */
    fun berhenti(context: Context) {
        callback?.let {
            LocationServices.getFusedLocationProviderClient(context.applicationContext)
                .removeLocationUpdates(it)
        }
        callback = null
        sudahDiterima.clear()
        kirim("DELETE", null)
    }

    private fun kirim(method: String, body: String?) {
        val user = FirebaseAuth.getInstance().currentUser ?: return

        user.getIdToken(false).addOnSuccessListener { token ->
            io.execute {
                try {
                    val conn = URL(URL_LOKASI).openConnection() as HttpURLConnection
                    conn.requestMethod = method
                    conn.connectTimeout = 5000
                    conn.readTimeout = 5000
                    conn.setRequestProperty("Authorization", "Bearer ${token.token}")
                    conn.setRequestProperty("Accept", "application/json")
                    if (body != null) {
                        conn.doOutput = true
                        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                        conn.outputStream.use { it.write(body.toByteArray()) }
                    }
                    if (conn.responseCode >= 400) Log.w(TAG, "Server menolak: ${conn.responseCode}")
                    conn.disconnect()
                } catch (e: Exception) {
                    Log.w(TAG, "Gagal mengirim lokasi", e)
                }
            }
        }
    }
}
