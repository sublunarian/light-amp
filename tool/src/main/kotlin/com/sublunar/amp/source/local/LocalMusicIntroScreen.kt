package com.sublunar.amp.source.local

import androidx.compose.runtime.Composable
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.SectionLabel
import com.sublunar.amp.ui.components.TextRow
import com.sublunar.amp.ui.screens.AmpScreen
import com.thelightphone.sdk.SealedLightActivity

/**
 * Shown once Music on Phone is added: the library starts empty, and the only
 * way music gets in is from a computer, so that is said straight away rather
 * than left for an empty list to explain.
 */
class LocalMusicIntroScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        ListScreen(onBack = { goBack() }, title = "Music on Phone") {
            ScrollableList {
                item { SectionLabel("Music on this phone comes from a computer.") }
                item {
                    TextRow(
                        title = "Upload from a Computer",
                        subtitle = "Connect a computer to LightOS's Tool Manager. " +
                            "Under Amp, open Music and upload your albums, a folder each. " +
                            "They appear in Amp as they arrive.",
                        subtitleLines = Int.MAX_VALUE,
                    )
                }
                item { TextRow(title = "Done", onClick = { goBack() }) }
            }
        }
    }
}
