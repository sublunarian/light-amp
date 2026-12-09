package com.sublunar.amp.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import com.sublunar.amp.App
import com.sublunar.amp.source.AccessAnswer
import com.sublunar.amp.source.AccessOffer
import com.thelightphone.sdk.rememberPermissionRequestLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Asks LightOS for [offer]'s permission, on its own screen. The SDK says
 * nothing of the answer, and offers no "resumed" to wait for, so the return
 * is read from the window having focus again: then the music is looked at,
 * and read in at once if it can be. Never a conditional call: the launcher is
 * made whatever [offer] is.
 */
@Composable
internal fun rememberAccessAsk(offer: AccessOffer?, onAnswered: (AccessAnswer) -> Unit = {}): () -> Unit {
    val launcher = rememberPermissionRequestLauncher(offer?.permission.orEmpty())
    val focused = LocalWindowInfo.current.isWindowFocused
    var asking by remember { mutableStateOf(false) }
    var away by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (!asking || offer == null) return@LaunchedEffect
        if (!focused) {
            away = true
        } else if (away) {
            asking = false
            away = false
            App.scope.launch(Dispatchers.IO) {
                val answer = offer.answered()
                if (answer == AccessAnswer.DENIED) hideDenied(offer.libraryId)
                withContext(Dispatchers.Main) {
                    if (answer == AccessAnswer.READABLE) App.librarySync.syncInBackground(force = true)
                    onAnswered(answer)
                }
            }
        }
    }
    return {
        if (offer != null && launcher != null) {
            asking = true
            launcher.launch()
        }
    }
}

/**
 * One ask per offer ([rememberAccessAsk]), by the library it lets in, for
 * [offers] that stay the same from one composition to the next. Each asks
 * only while the music can't be read yet.
 */
@Composable
internal fun rememberAccessAsks(offers: List<AccessOffer>): Map<String, () -> Unit> =
    offers.associate { offer ->
        val ask = key(offer.libraryId) { rememberAccessAsk(offer) }
        offer.libraryId to { askIfWanted(offer, ask) }
    }

private fun askIfWanted(offer: AccessOffer, ask: () -> Unit) {
    App.scope.launch {
        if (withContext(Dispatchers.IO) { offer.wanted() }) withContext(Dispatchers.Main) { ask() }
    }
}

/**
 * The active source's hidden library that an empty list offers, with the
 * tap that shows it and asks for its music, or null where there is none.
 */
@Composable
internal fun rememberHiddenLibraryOffer(): Pair<String, () -> Unit>? {
    val source = App.source.collectAsState().value
    val offers = source.phoneLibrary?.accessOffers.orEmpty()
    val asks = rememberAccessAsks(offers)
    val offer = offers.firstOrNull { it.libraryId in source.hiddenLibraries } ?: return null
    return offer.invitation to {
        App.scope.launch {
            App.settings.setLibraryVisible(source.id, offer.libraryId, true)
            withContext(Dispatchers.Main) {
                App.librarySync.syncInBackground(force = true)
                asks[offer.libraryId]?.invoke()
            }
        }
    }
}

/**
 * A "no" leaves [libraryId] unticked, so its tick says what the lists hold and
 * ticking it again asks again. Not when it is all the source shows: a source
 * shows at least one library, and what then is the caller's to decide.
 */
private suspend fun hideDenied(libraryId: String) {
    val source = App.source.value
    val visible = source.visibleLibraries.map { it.id }
    if (libraryId in visible && visible != listOf(libraryId)) App.settings.setLibraryVisible(source.id, libraryId, false)
}
