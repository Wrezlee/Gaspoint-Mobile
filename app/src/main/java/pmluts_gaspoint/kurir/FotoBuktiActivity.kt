package pmluts_gaspoint.kurir

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContract
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.load
import com.permissionx.guolindev.PermissionX
import pmluts_gaspoint.databinding.ActivityFotoBuktiBinding
import java.io.File

/**
 * CameraX: layar kamera dalam aplikasi untuk memotret bukti pengantaran.
 * Alur: izin kamera -> Preview langsung -> ImageCapture menyimpan JPEG -> tinjau (Gunakan / Ulangi).
 * Hasilnya (content Uri dari FileProvider) dikembalikan ke pemanggil lewat [AmbilFotoCameraX].
 */
class FotoBuktiActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFotoBuktiBinding
    private var imageCapture: ImageCapture? = null
    private var hasilFile: File? = null
    private var flashAktif = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFotoBuktiBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBatal.setOnClickListener {
            hasilFile?.delete()
            finish() // RESULT_CANCELED
        }
        binding.btnFlash.setOnClickListener { ubahFlash() }
        binding.btnAmbil.setOnClickListener { ambilFoto() }
        binding.btnUlangi.setOnClickListener { tampilkanPratinjau(false) }
        binding.btnGunakan.setOnClickListener { gunakanFoto() }

        PermissionX.init(this)
            .permissions(Manifest.permission.CAMERA)
            .request { semuaDiberi, _, _ ->
                if (semuaDiberi) {
                    mulaiKamera()
                } else {
                    Toast.makeText(this, "Izin kamera diperlukan untuk foto bukti", Toast.LENGTH_LONG).show()
                    finish()
                }
            }
    }

    private fun mulaiKamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)

        providerFuture.addListener({
            val preview = Preview.Builder().build()
                .also { it.setSurfaceProvider(binding.previewView.surfaceProvider) }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()

            try {
                val provider = providerFuture.get()
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                imageCapture = capture
            } catch (e: Exception) {
                Log.e(TAG, "Kamera tidak dapat dibuka", e)
                Toast.makeText(this, "Kamera tidak dapat dibuka", Toast.LENGTH_LONG).show()
                finish()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun ubahFlash() {
        flashAktif = !flashAktif
        imageCapture?.flashMode = if (flashAktif) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        binding.btnFlash.text = if (flashAktif) "Flash: nyala" else "Flash: mati"
    }

    private fun ambilFoto() {
        val capture = imageCapture ?: return
        binding.btnAmbil.isEnabled = false

        val folder = File(filesDir, "bukti_pengantaran").apply { mkdirs() }
        val file = File(folder, "pengantaran_${System.currentTimeMillis()}.jpg")

        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    hasilFile = file
                    binding.ivPratinjau.load(file)
                    tampilkanPratinjau(true)
                }

                override fun onError(e: ImageCaptureException) {
                    Log.e(TAG, "Gagal mengambil foto", e)
                    Toast.makeText(this@FotoBuktiActivity, "Gagal mengambil foto", Toast.LENGTH_SHORT).show()
                    binding.btnAmbil.isEnabled = true
                }
            }
        )
    }

    /** true: tampilkan hasil foto untuk ditinjau; false: buang foto dan kembali ke kamera. */
    private fun tampilkanPratinjau(tampil: Boolean) {
        binding.ivPratinjau.visibility = if (tampil) View.VISIBLE else View.GONE
        binding.barPratinjau.visibility = if (tampil) View.VISIBLE else View.GONE
        binding.barKamera.visibility = if (tampil) View.GONE else View.VISIBLE

        if (!tampil) {
            hasilFile?.delete()
            hasilFile = null
            binding.btnAmbil.isEnabled = true
        }
    }

    private fun gunakanFoto() {
        val file = hasilFile ?: return
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)

        setResult(Activity.RESULT_OK, Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        finish()
    }

    private companion object {
        const val TAG = "FotoBukti"
    }
}

/** Kontrak untuk registerForActivityResult: membuka [FotoBuktiActivity], mengembalikan Uri foto atau null bila dibatalkan. */
class AmbilFotoCameraX : ActivityResultContract<Unit, Uri?>() {

    override fun createIntent(context: Context, input: Unit): Intent =
        Intent(context, FotoBuktiActivity::class.java)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}
