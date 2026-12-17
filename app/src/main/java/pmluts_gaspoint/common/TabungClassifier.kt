package pmluts_gaspoint.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * TensorFlow Lite: mengenali jenis tabung/galon dari foto, di perangkat (tanpa internet).
 *
 * Model (assets/model.tflite) dan label (assets/labels.txt) diekspor dari Teachable Machine
 * "Image Project -> TensorFlow Lite -> Floating point": input 1x224x224x3, piksel dinormalisasi
 * ke [-1, 1], output = probabilitas per kelas. Model int8/uint8 juga dibaca.
 */
class TabungClassifier private constructor(
    private val interpreter: Interpreter,
    private val labels: List<String>
) : AutoCloseable {

    data class Hasil(val label: String, val skor: Float)

    private val input = interpreter.getInputTensor(0)
    private val tinggi = input.shape()[1]
    private val lebar = input.shape()[2]
    private val inputFloat = input.dataType() == DataType.FLOAT32
    private val output = interpreter.getOutputTensor(0)

    /** Kelas terbaik beserta skornya (0..1), atau null bila jumlah kelas model tidak sama dengan labels.txt. */
    fun klasifikasi(bitmap: Bitmap): Hasil? {
        val n = output.shape()[1]
        if (n != labels.size) {
            Log.e(TAG, "Model punya $n kelas, labels.txt punya ${labels.size}")
            return null
        }

        val buf = siapkanInput(bitmap)
        val skor = FloatArray(n)
        if (output.dataType() == DataType.FLOAT32) {
            val out = Array(1) { FloatArray(n) }
            interpreter.run(buf, out)
            out[0].copyInto(skor)
        } else {
            val out = Array(1) { ByteArray(n) }
            interpreter.run(buf, out)
            for (i in 0 until n) skor[i] = (out[0][i].toInt() and 0xFF) / 255f
        }

        val terbaik = skor.indices.maxByOrNull { skor[it] } ?: return null
        return Hasil(labels[terbaik], skor[terbaik])
    }

    /** Potong persegi di tengah (seperti Teachable Machine), kecilkan ke ukuran input, isi buffer RGB. */
    private fun siapkanInput(sumber: Bitmap): ByteBuffer {
        val sisi = minOf(sumber.width, sumber.height)
        val persegi = Bitmap.createBitmap(
            sumber, (sumber.width - sisi) / 2, (sumber.height - sisi) / 2, sisi, sisi
        )
        val kecil = Bitmap.createScaledBitmap(persegi, lebar, tinggi, true)

        val piksel = IntArray(lebar * tinggi)
        kecil.getPixels(piksel, 0, lebar, 0, 0, lebar, tinggi)

        val byteTiapKanal = if (inputFloat) 4 else 1
        val buf = ByteBuffer.allocateDirect(lebar * tinggi * 3 * byteTiapKanal).order(ByteOrder.nativeOrder())
        for (p in piksel) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            if (inputFloat) {
                buf.putFloat(r / 127.5f - 1f)
                buf.putFloat(g / 127.5f - 1f)
                buf.putFloat(b / 127.5f - 1f)
            } else {
                buf.put(r.toByte())
                buf.put(g.toByte())
                buf.put(b.toByte())
            }
        }
        buf.rewind()
        return buf
    }

    override fun close() = interpreter.close()

    companion object {
        private const val TAG = "TabungClassifier"
        const val MODEL = "model.tflite"
        const val LABEL = "labels.txt"

        /** null bila model/label belum ada di assets atau tidak bisa dibaca. */
        fun buka(context: Context): TabungClassifier? = try {
            val model = context.assets.open(MODEL).use { it.readBytes() }
            val buf = ByteBuffer.allocateDirect(model.size).order(ByteOrder.nativeOrder())
            buf.put(model)
            buf.rewind()
            val labels = LabelTabung.parse(context.assets.open(LABEL).bufferedReader().use { it.readText() })
            TabungClassifier(Interpreter(buf), labels)
        } catch (e: Exception) {
            Log.w(TAG, "Model tabung belum dipasang atau gagal dibaca", e)
            null
        }

        /** Decode JPEG (orientasi EXIF sudah diterapkan), diperkecil 4x supaya hemat memori. */
        fun muatBitmap(context: Context, uri: Uri): Bitmap =
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize(4)
            }
    }
}
