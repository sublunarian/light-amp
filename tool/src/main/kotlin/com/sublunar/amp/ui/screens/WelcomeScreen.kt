package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Arrangement
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ChoiceButton
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.sublunar.amp.ui.PlayerTheme
import com.sublunar.amp.source.AddEntry
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.sublunar.amp.App
import com.sublunar.amp.source.Providers
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.TextRow
import com.thelightphone.sdk.SealedLightActivity

/**
 * First run: pick where the music comes from.
 *
 * The kinds are offered as equals, none of them the default. Each choice opens
 * the same screen Settings uses to add that kind of source, so there is one
 * setup flow per kind.
 */
@Composable
fun WelcomeContent(
    /** The ways to add a source — Providers.addEntries, the same as Add Source. */
    entries: List<AddEntry>,
    /** What the kinds cover, under the choices. */
    notes: List<String>,
    onChoose: (AddEntry) -> Unit,
    /** Only for the preview from Settings: the real first-run page has nowhere to go back to. */
    onBack: (() -> Unit)? = null,
) {
    val listOpening by App.settings.trialListOpening.state.collectAsState()
    if (listOpening) {
        ListOpening(entries, onChoose, onBack)
        return
    }
    PlayerTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = px(80)),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppText("amp", pxSp(LightType.HEADING_PX))
            AppText(
                "Where is your music?",
                pxSp(LightType.DETAIL_PX),
                dim = true,
                align = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = px(80)),
            )

            entries.forEach { entry -> ChoiceButton(entry.label.uppercase()) { onChoose(entry) } }

            Spacer(Modifier.height(px(60)))

            notes.forEach { note ->
                AppText(
                    "$note.",
                    pxSp(LightType.DETAIL_PX),
                    dim = true,
                    align = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** TRIAL: the first-run page as a settings page, the choices its rows. */
@Composable
private fun ListOpening(entries: List<AddEntry>, onChoose: (AddEntry) -> Unit, onBack: (() -> Unit)?) {
    ListScreen(onBack = onBack, title = "Where is your music?", headingRows = true) {
        ScrollableList {
            entries.forEach { entry ->
                item { TextRow(title = entry.label, subtitle = entry.detail, onClick = { onChoose(entry) }) }
            }
        }
    }
}

/**
 * TRIAL: the first-run page from Settings, which is otherwise never seen once
 * there is a source. A choice adds a source as Add Source would, so one that
 * can only be added once does nothing when it is already there.
 */
class WelcomePreviewScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val sources by App.settings.sources.state.collectAsState()
        val addable = Providers.addEntries(sources)
        WelcomeContent(
            entries = Providers.addEntries(emptyList()),
            notes = Providers.addNotes,
            onChoose = { entry -> if (addable.any { it.label == entry.label }) begin(entry, thenBack = true) },
            onBack = { goBack() },
        )
    }
}
