package id.nggr.hourboost.ui.login

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.ByteMatrix
import com.google.zxing.qrcode.encoder.Encoder
import kotlin.math.floor

internal fun qrMatrix(text: String): ByteMatrix = Encoder.encode(text, ErrorCorrectionLevel.M).matrix

/** Black on white in every theme, with the empty border that cameras need to find the code. */
@Composable
internal fun QrCode(text: String, description: String) {
    val matrix = remember(text) { qrMatrix(text) }
    Canvas(Modifier.size(232.dp).semantics { contentDescription = description }) {
        drawRect(Color.White)
        // Whole pixels, so that no thin lines appear between the squares.
        val cell = floor(size.width / (matrix.width + 2 * QUIET_ZONE))
        val start = floor((size.width - cell * matrix.width) / 2)
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix.get(x, y).toInt() == 1) {
                    drawRect(Color.Black, Offset(start + x * cell, start + y * cell), Size(cell, cell))
                }
            }
        }
    }
}

private const val QUIET_ZONE = 4
