package local.animeseven.ui.settings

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
import androidx.compose.ui.unit.Dp
import io.nayuki.qrcodegen.QrCode

/** QR of [text] on a white tile (dark theme still needs dark-on-light to scan). Quiet zone of 2 modules. */
@Composable
fun QrView(text: String, size: Dp, modifier: Modifier = Modifier) {
    val qr = remember(text) { QrCode.encodeText(text, QrCode.Ecc.MEDIUM) }
    Canvas(modifier.size(size).semantics { contentDescription = "QR สำหรับเปิดหน้ายืนยัน" }) {
        drawRect(Color.White)
        val quiet = 2
        val cell = this.size.width / (qr.size + quiet * 2)
        for (y in 0 until qr.size) for (x in 0 until qr.size) {
            if (qr.getModule(x, y)) drawRect(Color.Black, Offset((x + quiet) * cell, (y + quiet) * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}
