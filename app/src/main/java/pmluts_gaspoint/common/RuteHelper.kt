package pmluts_gaspoint.common

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

/**
 * Routing OpenStreetMap: rute jalan antara dua titik dari layanan OSRM (data jalan OSM).
 * Dipakai peta pengantaran kurir untuk menggambar garis rute, jarak, dan perkiraan waktu.
 *
 * shortcut: memakai server demo publik OSRM (cukup untuk demo, tanpa jaminan ketersediaan);
 * untuk produksi jalankan OSRM/Valhalla sendiri atau pakai layanan routing berbayar.
 */
object RuteHelper {

    private const val TAG = "RuteHelper"
    private const val URL_OSRM = "https://router.project-osrm.org/route/v1/driving"

    class Rute(val titik: List<GeoPoint>, val jarakMeter: Double, val durasiDetik: Double)

    /** Rute mengemudi dari [dari] ke [ke]; null bila gagal (tanpa internet, tidak ada jalan, server menolak). */
    suspend fun ambil(dari: GeoPoint, ke: GeoPoint): Rute? = withContext(Dispatchers.IO) {
        try {
            val alamat = "$URL_OSRM/${dari.longitude},${dari.latitude};${ke.longitude},${ke.latitude}" +
                "?overview=full&geometries=geojson"
            val koneksi = URL(alamat).openConnection() as HttpURLConnection

            try {
                koneksi.connectTimeout = 8000
                koneksi.readTimeout = 8000
                koneksi.setRequestProperty("User-Agent", "GasPoint-Android")

                if (koneksi.responseCode != 200) return@withContext null
                urai(koneksi.inputStream.bufferedReader().use { it.readText() })
            } finally {
                koneksi.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Gagal mengambil rute", e)
            null
        }
    }

    /** Membaca respons OSRM (geometri GeoJSON: koordinat berurutan [lng, lat]). */
    private fun urai(json: String): Rute? {
        val akar = JSONObject(json)
        if (akar.optString("code") != "Ok") return null

        val rute = akar.getJSONArray("routes").getJSONObject(0)
        val koordinat = rute.getJSONObject("geometry").getJSONArray("coordinates")
        val titik = List(koordinat.length()) { i ->
            val c = koordinat.getJSONArray(i)
            GeoPoint(c.getDouble(1), c.getDouble(0))
        }

        return Rute(titik, rute.getDouble("distance"), rute.getDouble("duration"))
    }

    /** Contoh: "3,2 km • ± 9 menit". */
    fun ringkas(rute: Rute): String {
        val menit = (rute.durasiDetik / 60).roundToInt().coerceAtLeast(1)
        return "%.1f km • ± %d menit".format(rute.jarakMeter / 1000, menit)
    }
}
