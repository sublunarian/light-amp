package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.sublunar.amp.source.AddEntry
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.HEADING_ROW_PX
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.MENU_INSET_PX
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.rowClickable
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp

/**
 * First run: pick where the music comes from, on a page laid out as Add
 * Source is, with nothing to go back to.
 *
 * The kinds are offered as equals, none of them the default. Each choice opens
 * the same screen Settings uses to add that kind of source, so there is one
 * setup flow per kind.
 */
@Composable
fun WelcomeContent(
    /** The ways to add a source — Providers.addEntries, the same as Add Source. */
    entries: List<AddEntry>,
    onChoose: (AddEntry) -> Unit,
) {
    SourceChoices("Where is your music?", entries, onChoose, onBack = null)
}

/**
 * The ways to add a source, for first run and Add Source: rows at the settings'
 * size and pitch, six to the page.
 */
@Composable
internal fun SourceChoices(title: String, entries: List<AddEntry>, onChoose: (AddEntry) -> Unit, onBack: (() -> Unit)?) {
    ListScreen(onBack = onBack, title = title) {
        entries.forEach { entry ->
            // The label alone is centred in its slot's height, so every label keeps the
            // same pitch; a detail hangs under it, in the gap to the next.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(px(HEADING_ROW_PX))
                    .rowClickable({ onChoose(entry) })
                    .padding(start = px(MENU_INSET_PX)),
                contentAlignment = Alignment.CenterStart,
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
