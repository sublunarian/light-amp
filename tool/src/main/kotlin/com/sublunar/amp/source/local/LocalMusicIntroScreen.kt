package com.sublunar.amp.source.local

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.sublunar.amp.ui.screens.AmpScreen
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar

/**
 * Shown once Music on Phone is added: the library starts empty, and the only
 * way music gets in is from a computer, so that is said straight away rather
 * than left for an empty list to explain.
 */
class LocalMusicIntroScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        ListScreen(onBack = { goBack() }, title = "Music on Phone") {
            // Laid out as the welcome screen is: centred, Light's type, nothing else on the page.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = px(80), vertical = px(40)),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AppText("Upload from a Computer", pxSp(LightType.COPY_PX), role = TextRole.Copy, align = TextAlign.Center)
                Spacer(Modifier.height(px(26)))
                Paragraph(
                    "Open the phone's Settings, open Tool Manager and connect a computer via USB. " +
                        "On the computer, choose Amp, then Music, and upload your music.",
                )
                Spacer(Modifier.height(px(60)))
                Paragraph(
                    "Music added on the Light Dashboard goes to Light's own Music tool, " +
                        "where Amp can't see it.",
                )
            }
            LightBottomBar(items = listOf(LightBarButton.Text(text = "DONE", onClick = { goBack() })))
        }
    }
}

@Composable
private fun Paragraph(text: String) {
    AppText(
        text,
        pxSp(LightType.DETAIL_PX),
        lineHeight = pxSp(LightType.DETAIL_LINE_PX),
        dim = true,
        align = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}
