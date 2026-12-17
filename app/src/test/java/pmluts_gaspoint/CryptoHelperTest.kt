package pmluts_gaspoint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pmluts_gaspoint.common.CryptoHelper

class CryptoHelperTest {

    @Test
    fun enkripsi_lalu_dekripsi_menghasilkan_teks_asli() {
        val asli = "Jl. Mayor Bismo No. 27, Kediri \u2013 RT 02/RW 03"
        val terenkripsi = CryptoHelper.enkripsi(asli)

        assertTrue(terenkripsi.startsWith("enc1:"))
        assertNotEquals(asli, terenkripsi)
        assertEquals(asli, CryptoHelper.dekripsi(terenkripsi))
    }

    @Test
    fun teks_yang_sama_menghasilkan_ciphertext_berbeda_karena_iv_acak() {
        val a = CryptoHelper.enkripsi("081234567890")
        val b = CryptoHelper.enkripsi("081234567890")

        assertNotEquals(a, b)
        assertEquals("081234567890", CryptoHelper.dekripsi(a))
        assertEquals("081234567890", CryptoHelper.dekripsi(b))
    }

    @Test
    fun data_lama_tanpa_awalan_dikembalikan_apa_adanya() {
        assertEquals("Toko", CryptoHelper.dekripsi("Toko"))
    }

    @Test
    fun teks_kosong_tetap_kosong() {
        assertEquals("", CryptoHelper.enkripsi(""))
        assertEquals("", CryptoHelper.dekripsi(""))
    }

    @Test
    fun data_yang_diubah_ditolak_tanpa_crash() {
        val rusak = CryptoHelper.enkripsi("081234567890").dropLast(4) + "AAAA"

        assertEquals("[data terenkripsi]", CryptoHelper.dekripsi(rusak))
    }

    @Test
    fun nomor_hp_terenkripsi_muat_di_batas_aturan_firestore() {
        assertTrue(CryptoHelper.enkripsi("0".repeat(16)).length <= 100)
    }
}
