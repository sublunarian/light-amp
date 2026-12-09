package com.sublunar.amp.source.subsonic

import com.sublunar.amp.App
import com.sublunar.amp.data.SentLogin
import com.sublunar.amp.data.ToolManagerFolders
import com.sublunar.amp.log.Log
import com.sublunar.amp.source.SignInOutcome

/**
 * A login sent from the Dashboard's Add Bandcamp form becomes a Bandcamp
 * source, with nothing to fill in on the phone: checked, then saved and
 * switched to, which starts its first sync. Each login sent is a source of its
 * own; it can be renamed or removed in Sources.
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
    App.settings.setActiveSource(App.settings.saveSource(checked))
    Log.i(TAG, "the Bandcamp login from the Dashboard added Bandcamp")
}

private const val TAG = "AmpSync"
