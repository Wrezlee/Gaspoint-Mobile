package pmluts_gaspoint.common

import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

object KurirAksi {

    /** Tombol "Selesai Terkirim": setelah dikonfirmasi, pesanan Selesai di pembeli, kurir, dan web admin. */
    fun konfirmasiTerkirim(context: Context, idTransaksi: Int) {
        AlertDialog.Builder(context)
            .setTitle("Selesai Terkirim")
            .setMessage("Pesanan #$idTransaksi sudah diterima pembeli?")
            .setPositiveButton("Ya, Selesai") { _, _ ->
                val app = context.applicationContext
                FirestoreRepository.tandaiTerkirim(idTransaksi) { ok ->
                    Toast.makeText(
                        app,
                        if (ok) "Pesanan selesai" else "Gagal menyelesaikan pesanan",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }
}
