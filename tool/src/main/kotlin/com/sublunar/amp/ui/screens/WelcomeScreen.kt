package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Arrangement
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ChoiceButton
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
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
import com.sublunar.amp.ui.components.HEADING_ROW_PX
import com.sublunar.amp.ui.components.MENU_INSET_PX
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.rowClickable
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
    val leftOpening by App.settings.trialLeftOpening.state.collectAsState()
    if (listOpening || leftOpening) {
        SourceChoices("Where is your music?", entries, onChoose, onBack, centred = !leftOpening)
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

/**
 * TRIAL: the first-run page and Add Source as a settings page, the choices
 * at the settings' size and pitch: centred on the first-run page.
 */
@Composable
internal fun SourceChoices(
    title: String,
    entries: List<AddEntry>,
    onChoose: (AddEntry) -> Unit,
    onBack: (() -> Unit)?,
    /** In the page's middle, each choice centred; else from the top, at the menus' inset. */
    centred: Boolean,
) {
    val align = if (centred) Alignment.Center else Alignment.CenterStart
    ListScreen(onBack = onBack, title = title) {
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = if (centred) Arrangement.Center else Arrangement.Top,
        ) {
            (if (centred) entries else entries.subsonicFirstOfServers()).forEach { entry ->
                // The label alone is centred in its slot's height, so every label keeps the
                // same pitch; a detail hangs under it, in the gap to the next.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(px(HEADING_ROW_PX))
                        .rowClickable({ onChoose(entry) })
                        .padding(start = px(if (centred) 0 else MENU_INSET_PX)),
                    contentAlignment = align,
                ) {
                    AppText(
                        entry.label,
                        pxSp(LightType.HEADING_PX),
                        lineHeight = pxSp(LightType.HEADING_LINE_PX),
                        role = TextRole.Heading,
                        maxLines = 1,
                    )
                    entry.detail?.let {
                        AppText(
                            it,
                            pxSp(LightType.DETAIL_PX),
                            lineHeight = pxSp(LightType.DETAIL_LINE_PX),
                            role = TextRole.Detail,
                            dim = true,
                            maxLines = 1,
                            modifier = Modifier.offset(y = px((LightType.HEADING_LINE_PX + LightType.DETAIL_LINE_PX) / 2)),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Subsonic back ahead of Plex and Jellyfin: only the centred page puts it
 * last, where its detail line has the page's foot to hang into.
 */
private fun List<AddEntry>.subsonicFirstOfServers(): List<AddEntry> =
    sortedBy { if (!it.selfHosted) 0 else if (it.label == "Subsonic Server") 1 else 2 }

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
