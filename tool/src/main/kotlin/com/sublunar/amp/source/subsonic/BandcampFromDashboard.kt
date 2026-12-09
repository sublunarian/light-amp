package com.sublunar.amp.source.subsonic

import com.sublunar.amp.App
import com.sublunar.amp.data.MusicSource
import com.sublunar.amp.data.SentLogin
import com.sublunar.amp.data.SourceKind
import com.sublunar.amp.data.ToolManagerFolders
import com.sublunar.amp.data.ToolManagerFolders.BANDCAMP_ADDRESS
import com.sublunar.amp.log.Log
import com.sublunar.amp.source.SignInOutcome
import com.sublunar.amp.source.firstAnsweringSpelling

/**
 * A login sent from the Dashboard's Add Bandcamp form becomes a source, with
 * nothing to fill in on the phone: checked, then saved and switched to, which
 * starts its first sync. Name and address are Bandcamp's unless the form
 * gave others. The same account at the same address takes the new login in
 * place; another account is another source, as several may be wanted.
 *
 * A login that doesn't sign in, or can't be checked just now, waits in Add
 * Bandcamp, where Save says why.
 */
internal suspend fun addBandcampFromDashboard(login: SentLogin) {
    val address = login.address ?: BANDCAMP_ADDRESS
    val name = login.name ?: "Bandcamp"
    val outcome = firstAnsweringSpelling(SubsonicConfig.withoutRest(address)) { uri ->
        inspectSubsonicServer(uri, login.username, login.password, name)
    }
    val checked = (outcome as? SignInOutcome.Found)?.server?.source
    if (checked == null) {
        Log.w(TAG, "the login from the Dashboard didn't sign in; it waits in Add Bandcamp")
        ToolManagerFolders.sentLogin.value = login
        return
    }
    val same = App.settings.sources.value.firstOrNull { it.isAccountOf(checked) }
    if (same != null) {
        takeCheckedLogin(same, checked)
        Log.i(TAG, "the login from the Dashboard renewed a source")
        return
    }
    val id = App.settings.saveSource(checked)
    App.settings.setActiveSource(id)
    Log.i(TAG, "the login from the Dashboard added a source")
}

/** The same account on the same server, however the scheme was spelled. */
private fun MusicSource.isAccountOf(other: MusicSource): Boolean =
    kind == SourceKind.SUBSONIC &&
        username == other.username &&
        baseUrl.substringAfter("://").trimEnd('/').equals(other.baseUrl.substringAfter("://").trimEnd('/'), ignoreCase = true)

private const val TAG = "AmpSync"
