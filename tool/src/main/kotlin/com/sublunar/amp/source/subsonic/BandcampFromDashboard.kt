package com.sublunar.amp.source.subsonic

import com.sublunar.amp.App
import com.sublunar.amp.data.SentLogin
import com.sublunar.amp.data.SourceKind
import com.sublunar.amp.data.ToolManagerFolders
import com.sublunar.amp.log.Log
import com.sublunar.amp.source.SignInOutcome

/**
 * A login sent from the Dashboard's Bandcamp Login form becomes the Bandcamp
 * source itself, with nothing to fill in on the phone: checked with Bandcamp,
 * then saved and switched to, which starts its first sync. A Bandcamp source
 * already there takes the new login instead of a second one being added.
 *
 * A login that doesn't sign in, or can't be checked just now, waits in Add
 * Bandcamp, where Save says why.
 */
internal suspend fun addBandcampFromDashboard(login: SentLogin) {
    val outcome = inspectSubsonicServer(BANDCAMP_ADDRESS, login.username, login.password, "Bandcamp")
    val checked = (outcome as? SignInOutcome.Found)?.server?.source
    if (checked == null) {
        Log.w(TAG, "the Bandcamp login from the Dashboard didn't sign in; it waits in Add Bandcamp")
        ToolManagerFolders.sentLogin.value = login
        return
    }
    val existing = App.settings.sources.value.firstOrNull {
        it.kind == SourceKind.SUBSONIC && isBandcampAddress(it.baseUrl)
    }
    if (existing != null) {
        takeCheckedLogin(existing, checked)
        Log.i(TAG, "the Bandcamp login from the Dashboard renewed the Bandcamp source")
        return
    }
    val id = App.settings.saveSource(checked)
    App.settings.setActiveSource(id)
    Log.i(TAG, "the Bandcamp login from the Dashboard added Bandcamp")
}

private const val TAG = "AmpSync"
