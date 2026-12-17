package pmluts_gaspoint.admin

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import pmluts_gaspoint.common.WebSync
import pmluts_gaspoint.databinding.FragmentAdminWebBinding

/**
 * WebView: menampilkan halaman Peta Kurir milik aplikasi web (Laravel) di dalam aplikasi admin.
 * Login memakai akun pengelola di web; sesinya disimpan oleh cookie WebView.
 */
class AdminWebFragment : Fragment() {

    private var _binding: FragmentAdminWebBinding? = null
    private val binding get() = _binding!!

    private val urlPeta = WebSync.BASE_URL + "/peta-kurir"
    private val hostWeb: String? = Uri.parse(WebSync.BASE_URL).host

    // Tombol Kembali menelusuri riwayat halaman WebView dulu; aktif hanya bila ada halaman sebelumnya.
    private val kembali = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            _binding?.webView?.goBack()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAdminWebBinding.inflate(inflater, container, false)
        return binding.root
    }

    @SuppressLint("SetJavaScriptEnabled") // JavaScript wajib: peta interaktif di halaman web memakai Leaflet
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, kembali)

        binding.webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
        }

        binding.webView.webViewClient = object : WebViewClient() {
            // Halaman milik server web tetap dibuka di sini; tautan ke situs lain dibuka di browser.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.url.host == hostWeb) return false
                startActivity(Intent(Intent.ACTION_VIEW, request.url))
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                _binding?.panelError?.visibility = View.GONE
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                kembali.isEnabled = view.canGoBack()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) _binding?.panelError?.visibility = View.VISIBLE
            }
        }

        binding.webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                _binding?.progressWeb?.apply {
                    progress = newProgress
                    visibility = if (newProgress < 100) View.VISIBLE else View.GONE
                }
            }
        }

        binding.btnCobaLagi.setOnClickListener { binding.webView.loadUrl(urlPeta) }

        binding.webView.loadUrl(urlPeta)
    }

    override fun onDestroyView() {
        // WebView harus dilepas dari tampilan dan dihancurkan agar tidak bocor memori
        binding.webView.apply {
            stopLoading()
            (parent as? ViewGroup)?.removeView(this)
            destroy()
        }
        _binding = null
        super.onDestroyView()
    }
}
