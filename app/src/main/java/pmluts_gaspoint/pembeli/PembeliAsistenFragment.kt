package pmluts_gaspoint.pembeli

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Firebase
import com.google.firebase.ai.Chat
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import pmluts_gaspoint.common.FirestoreRepository
import pmluts_gaspoint.databinding.FragmentPembeliAsistenBinding

/** Chatbot "Asisten GasPoint" (Gemini lewat Firebase AI Logic). Katalog produk asli dimasukkan ke instruksi sistem. */
class PembeliAsistenFragment : Fragment() {

    private var _binding: FragmentPembeliAsistenBinding? = null
    private val binding get() = _binding!!
    private var chat: Chat? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPembeliAsistenBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        tambahPesan("Asisten", "Halo! Saya Asisten GasPoint. Tanya rekomendasi produk atau perkiraan kebutuhan gas Anda.")
        binding.btnKirim.isEnabled = false
        binding.btnKirim.setOnClickListener { kirim() }

        viewLifecycleOwner.lifecycleScope.launch {
            val katalog = muatKatalog()
            if (_binding == null) return@launch

            Firebase.appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
            chat = Firebase.ai(backend = GenerativeBackend.googleAI())
                .generativeModel(
                    modelName = "gemini-3.5-flash",
                    systemInstruction = content { text(instruksi(katalog)) }
                )
                .startChat()
            binding.btnKirim.isEnabled = true
        }
    }

    private fun kirim() {
        val tanya = binding.etPesan.text.toString().trim()
        val sesi = chat ?: return
        if (tanya.isEmpty()) return

        binding.etPesan.text.clear()
        tambahPesan("Anda", tanya)
        binding.btnKirim.isEnabled = false

        viewLifecycleOwner.lifecycleScope.launch {
            val jawaban = try {
                sesi.sendMessage(tanya).text ?: "Maaf, saya tidak punya jawaban untuk itu."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PembeliAsisten", "Gemini gagal dihubungi", e)
                "Maaf, asisten sedang tidak bisa dihubungi. Coba lagi nanti."
            }
            if (_binding == null) return@launch

            tambahPesan("Asisten", jawaban)
            binding.btnKirim.isEnabled = true
        }
    }

    private fun tambahPesan(siapa: String, teks: String) {
        binding.tvChat.append("$siapa: $teks\n\n")
        binding.scrollChat.post { binding.scrollChat.fullScroll(View.FOCUS_DOWN) }
    }

    private suspend fun muatKatalog(): String =
        FirestoreRepository.getAllProduk().use { c ->
            buildString {
                if (c.moveToFirst()) do {
                    val stok = c.getInt(c.getColumnIndexOrThrow("stok"))
                    append("- ${c.getString(c.getColumnIndexOrThrow("nama"))}: Rp ")
                    append(c.getDouble(c.getColumnIndexOrThrow("harga")).toLong())
                    appendLine(if (stok > 0) ", stok $stok" else ", stok habis")
                } while (c.moveToNext())
            }
        }

    private fun instruksi(katalog: String) = """
        Kamu "Asisten GasPoint", asisten toko gas LPG dan galon. Jawab singkat dalam Bahasa Indonesia.
        Rekomendasikan hanya produk dari katalog di bawah. Jangan mengarang produk, harga, atau stok.
        Untuk perkiraan kebutuhan gas, tanyakan jumlah orang di rumah bila belum disebut, dan sebut bahwa hasilnya perkiraan kasar.
        Untuk memesan, arahkan pembeli ke menu "Pesan Sekarang". Tolak sopan pertanyaan di luar urusan gas, galon, dan pesanan.

        Katalog:
        ${katalog.ifBlank { "(katalog tidak tersedia)" }}
    """.trimIndent()

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
