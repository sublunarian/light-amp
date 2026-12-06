package com.sublunar.amp.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.sublunar.amp.ui.PlayerTheme
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.QrCode
import com.sublunar.amp.ui.px
import kotlin.math.floor
import com.thelightphone.sdk.SealedLightActivity

/**
 * A web [address] as a QR code across the screen, where full-screen artwork
 * goes, for another phone's camera: a tool can't open a link itself.
 */
class QrScreen(
    sealed: SealedLightActivity,
    private val title: String,
    private val address: String,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val qr = remember(address) { QrCode.encode(address) }
        PlayerTheme {
            Column(modifier = Modifier.fillMaxSize()) {
                AppHeader(onBack = { goBack() }, title = title)
                QrPicture(qr)
            }
        }
    }
}

/**
 * Light modules on black, as the LP3 draws everything, centred under the
 * header with more than the four modules of quiet space the standard asks for.
 * Each row's runs are drawn whole, at whole pixels: modules drawn one by one at
 * fractional positions left hairline seams between them.
 */
@Composable
private fun QrPicture(qr: QrCode) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(px(CODE_PX))) {
            val module = floor(size.width / qr.size)
            val origin = floor((size.width - module * qr.size) / 2)
            for (y in 0 until qr.size) {
                var x = 0
                while (x < qr.size) {
                    if (!qr[x, y]) { x++; continue }
                    val start = x
                    while (x < qr.size && qr[x, y]) x++
                    drawRect(
                        Color.White,
                        Offset(origin + start * module, origin + y * module),
                        Size((x - start) * module, module),
                    )
                }
            }
        }
    }
}

/** The code's own width, about 4.6 cm on the LP3: plenty for a phone camera at arm's length. */
private const val CODE_PX = 760
