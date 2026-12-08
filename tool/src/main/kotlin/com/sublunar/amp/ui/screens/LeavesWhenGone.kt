package com.sublunar.amp.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import com.sublunar.amp.App

/**
 * Goes back once what a page shows has left the phone's own music (its folder
 * deleted through the Tool Manager), rather than holding on to leftovers.
 *
 * Only for Local Music, whose library is its files: a server's narrows while it
 * can't be reached, and a page shouldn't close for that. Held by the screen,
 * which outlives its composition, so a page returned to after the deletion goes
 * too. Never for what wasn't there to begin with, such as an album opened from
 * a playlist whose file is gone.
 */
internal class LeavesWhenGone {
    private var seen = false

    @Composable
    fun Watch(present: Boolean, goBack: () -> Unit) {
        val phone = App.source.collectAsState().value.phoneLibrary != null
        LaunchedEffect(present, phone) {
            if (present) seen = true else if (seen && phone) goBack()
        }
    }
}
