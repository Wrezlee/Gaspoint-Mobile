package pmluts_gaspoint.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LabelTabungTest {

    private val produk = listOf("Gas LPG 3kg", "Gas LPG 12kg", "Galon Aqua 15L")

    @Test
    fun parse_membuangNomorUrutTeachableMachine() {
        assertEquals(
            listOf("Gas 3kg", "Gas 12kg", "Galon"),
            LabelTabung.parse("0 Gas 3kg\n1 Gas 12kg\r\n2 Galon\n")
        )
    }

    @Test
    fun parse_labelTanpaNomorDanBarisKosong() {
        assertEquals(listOf("Gas 3kg", "Galon"), LabelTabung.parse("Gas 3kg\n\n  Galon  \n"))
    }

    @Test
    fun cocokkan_katakataLabelAdaDiNamaProduk() {
        assertEquals(0, LabelTabung.cocokkan("Gas 3kg", produk))
        assertEquals(1, LabelTabung.cocokkan("Gas 12kg", produk))
    }

    @Test
    fun cocokkan_namaMemuatLabelUtuh() {
        assertEquals(2, LabelTabung.cocokkan("Galon", produk))
    }

    @Test
    fun cocokkan_spasiDiabaikan() {
        assertEquals(1, LabelTabung.cocokkan("Gas 12 kg", produk))
    }

    @Test
    fun cocokkan_tidakAdaYangCocok() {
        assertNull(LabelTabung.cocokkan("Tabung 50kg", produk))
        assertNull(LabelTabung.cocokkan("   ", produk))
    }
}
