package pmluts_gaspoint.common

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Enkripsi/dekripsi AES-256-GCM untuk data penting di Firestore:
 *  - master    : users.no_hp, alamat.detail
 *  - transaksi : transaksi.alamat
 *
 * Format tersimpan: "enc1:" + Base64(IV 12 byte + ciphertext + tag GCM). IV dibuat acak tiap enkripsi,
 * jadi isi yang sama menghasilkan teks berbeda, dan GCM menolak data yang diubah. Teks tanpa awalan
 * "enc1:" dianggap data lama yang belum terenkripsi dan dikembalikan apa adanya.
 *
 * shortcut: kunci diturunkan (PBKDF2) dari [PASSPHRASE], sama di semua perangkat karena pembeli menulis
 * dan kasir/kurir/admin membaca data yang sama. Artinya kunci ikut di dalam APK; untuk produksi pindahkan
 * enkripsi ke server (Cloud Functions + Secret Manager).
 */
object CryptoHelper {

    private const val AWALAN = "enc1:"
    private const val PASSPHRASE = "gaspoint-uas-pml-2026-ganti-sebelum-rilis"
    private const val IV_BYTE = 12
    private const val TAG_BIT = 128

    private val kunci: SecretKeySpec by lazy {
        val spec = PBEKeySpec(PASSPHRASE.toCharArray(), "gaspoint-aes-salt".toByteArray(), 10_000, 256)
        SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    }

    /** Teks kosong tetap kosong (dipakai untuk menghapus nilai). */
    fun enkripsi(teks: String): String {
        if (teks.isEmpty()) return teks

        val iv = ByteArray(IV_BYTE).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, kunci, GCMParameterSpec(TAG_BIT, iv))

        return AWALAN + Base64.getEncoder().encodeToString(iv + cipher.doFinal(teks.toByteArray(Charsets.UTF_8)))
    }

    fun dekripsi(teks: String): String {
        if (!teks.startsWith(AWALAN)) return teks

        return try {
            val data = Base64.getDecoder().decode(teks.removePrefix(AWALAN))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, kunci, GCMParameterSpec(TAG_BIT, data, 0, IV_BYTE))

            String(cipher.doFinal(data, IV_BYTE, data.size - IV_BYTE), Charsets.UTF_8)
        } catch (e: Exception) {
            "[data terenkripsi]" // kunci berbeda atau data rusak; jangan membuat aplikasi crash
        }
    }
}
