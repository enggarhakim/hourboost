package id.nggr.hourboost

import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.Decoder
import id.nggr.hourboost.ui.login.qrMatrix
import org.junit.Assert.assertEquals
import org.junit.Test

class QrCodeTest {
    @Test fun `the drawn code leads to the address from Steam`() {
        val url = "https://s.team/q/1/12345678901234567890"
        val matrix = qrMatrix(url)
        val bits = BitMatrix(matrix.width)
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) if (matrix.get(x, y).toInt() == 1) bits.set(x, y)
        assertEquals(url, Decoder().decode(bits).text)
    }
}
