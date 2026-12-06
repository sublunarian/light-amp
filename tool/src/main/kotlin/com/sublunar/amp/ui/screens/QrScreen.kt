package com.sublunar.amp.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.sublunar.amp.ui.PlayerTheme
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.QrCode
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
 * Light modules on black, as the LP3 draws everything, with the four-module
 * quiet zone the standard asks for. Modules are whole pixels, so edges stay sharp.
 */
@Composable
private fun QrPicture(qr: QrCode) {
    Canvas(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
        drawRect(Color.Black)
        val modules = qr.size + 2 * QUIET_ZONE
        val module = (size.minDimension / modules).toInt().toFloat()
        val origin = (size.minDimension - module * modules) / 2 + module * QUIET_ZONE
        for (y in 0 until qr.size) for (x in 0 until qr.size) {
            if (!qr[x, y]) continue
            drawRect(Color.White, Offset(origin + x * module, origin + y * module), Size(module, module))
        }
    }
}

private const val QUIET_ZONE = 4
