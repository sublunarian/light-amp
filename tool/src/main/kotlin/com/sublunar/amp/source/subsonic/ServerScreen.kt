package com.sublunar.amp.source.subsonic

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sublunar.amp.App
import com.sublunar.amp.data.MusicSource
import com.sublunar.amp.data.SentLogin
import com.sublunar.amp.data.ToolManagerFolders
import com.sublunar.amp.data.withoutSpaces
import com.sublunar.amp.source.SignInOutcome
import com.sublunar.amp.source.firstAnsweringSpelling
import com.sublunar.amp.ui.screens.adoptServer
import com.sublunar.amp.ui.screens.TextKind
import com.sublunar.amp.ui.screens.enterText
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.SectionLabel
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.TextRow
import com.sublunar.amp.ui.screens.AmpScreen
import com.thelightphone.sdk.SealedLightActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A Subsonic server's address and login, for adding one (Bandcamp included)
 * or editing one in place. Fields are tap-to-edit on the LP3 keyboard.
 *
 * The cache is cleared only when the address or username changes, where the
 * cached rows may belong to another server or account; a new password keeps
 * the same library.
 */
class ServerScreen(
    sealed: SealedLightActivity,
    /** Which source is being edited; null to add a new one. */
    private val sourceId: String?,
    /**
     * Adding Bandcamp: its address is always the same, so it is filled in, and
     * a line above the login fields says where its credentials come from: they
     * are made for Subsonic apps on Bandcamp's site, not the account's own
     * login, and long enough that the form offers to take them from a computer. Otherwise it is
     * an ordinary Subsonic server.
     */
    private val bandcamp: Boolean = false,
) : AmpScreen<Unit>(sealed) {

    /*
     * Form state lives on the screen, not in remember{}: the activity composes
     * only the top of the back stack, so opening the text editor for a field
     * disposes this composition, and a value typed there came back to state
     * that no longer existed. The screen object stays on the back stack.
     */
    private var nickname by mutableStateOf(if (bandcamp) "Bandcamp" else "")
    // null means "unchanged": the stored value shows until one is typed.
    private var url by mutableStateOf<String?>(if (bandcamp) BANDCAMP_ADDRESS else null)
    private var user by mutableStateOf<String?>(null)
    // The stored password is never seeded into this, so it can never be
    // rendered — the editor shows text in the clear.
    private var newPass by mutableStateOf<String?>(null)
    private var status by mutableStateOf<String?>(null)
    // Blocks Save while a check runs, and for good once a source is added:
    // each Save while adding mints a new source id, so a second would add the
    // server twice.
    private var saving by mutableStateOf(false)

    /** Bandcamp sources there when this page opened: one appearing since came from the Dashboard. */
    private val bandcampAtOpen = App.settings.sources.value.filter { isBandcampAddress(it.baseUrl) }.map { it.id }.toSet()

    /** Set once this page has been popped, so an answer arriving late can't act on another. */
    private var gone = false

    override fun onScreenDestroy() {
        gone = true
    }

    @Composable
    override fun Content() {
        val sources by App.settings.sources.state.collectAsState()
        val source = sources.firstOrNull { it.id == sourceId }
        val config = source?.toSubsonicConfig()

        val address = url ?: config?.baseUrl.orEmpty()
        val name = user ?: config?.username.orEmpty()
        val storedLength = config?.password?.length ?: 0
        val passwordSet = newPass?.isNotEmpty() ?: (storedLength > 0)
        // A saved password's dots don't give away its length.
        val dots = "•".repeat(newPass?.length?.coerceIn(0, 24) ?: 8)
        val forBandcamp = bandcamp || (source != null && isBandcampAddress(source.baseUrl))
        // A login sent from a computer fills the form, here or the next time it opens.
        val sent by ToolManagerFolders.sentLogin.collectAsState()
        LaunchedEffect(sent, forBandcamp, saving) {
            val login = sent ?: return@LaunchedEffect
            if (!forBandcamp || saving) return@LaunchedEffect
            ToolManagerFolders.sentLogin.value = null
            fillFromComputer(login)
        }
        // A login sent from the Dashboard added Bandcamp itself: nothing is left to fill in here.
        LaunchedEffect(sources) {
            val added = sources.any { isBandcampAddress(it.baseUrl) && it.id !in bandcampAtOpen }
            if (bandcamp && sourceId == null && !saving && added) goBack()
        }

        ListScreen(
            onBack = { goBack() },
            title = source?.name ?: if (bandcamp) "Add Bandcamp" else "Add Source",
        ) {
            ScrollableList {
                if (source == null) {
                    // Required, and first: with several sources the list is read
                    // by name, and "navidrome.example.com" twice tells you
                    // nothing about which is which.
                    item {
                        TextRow(
                            title = "Name",
                            value = nickname.ifBlank { "Required" },
                            onClick = { edit("Name", nickname, TextKind.NAME) { nickname = it } },
                        )
                    }
                } else {
                    item {
                        TextRow(
                            title = "Name",
                            value = source.name,
                            onClick = {
                                edit("Name", source.name, TextKind.NAME) { text ->
                                    App.scope.launch {
                                        App.settings.saveSource(source.copy(name = text.trim()))
                                    }
                                }
                            },
                        )
                    }
                }
                item {
                    TextRow(
                        title = "Address",
                        value = address.ifBlank { "Not set" },
                        onClick = { edit("Address", address, TextKind.LONG) { url = it } },
                    )
                }
                // Right above the fields it is about: the Bandcamp login is the
                // wrong answer here, and the place to say so is where someone is
                // about to type it — not at the top, where a status line replaces
                // it the moment Save is tapped.
                if (bandcamp) item { SectionLabel(BANDCAMP_HINT) }
                item {
                    TextRow(
                        title = "Username",
                        value = name.ifBlank { "Not set" },
                        onClick = { edit("Username", name, if (forBandcamp) TextKind.LONG else TextKind.EXACT) { user = it } },
                    )
                }
                item {
                    TextRow(
                        title = "Password",
                        value = when {
                            !passwordSet -> "Not set"
                            newPass != null -> "$dots · changed"
                            else -> dots
                        },
                        // A saved password is never shown again, so the keyboard
                        // always opens empty. Submitting nothing leaves it alone.
                        // Bandcamp's is typed in the clear: a long generated
                        // string copied by eye goes wrong behind dots.
                        onClick = {
                            // "New" only where there is an old one to replace;
                            // adding a server, it is simply the password.
                            val title = if (storedLength > 0) "New password" else "Password"
                            edit(title, "", if (forBandcamp) TextKind.LONG else TextKind.PASSWORD) { if (it.isNotEmpty()) newPass = it }
                        },
                    )
                }
                // Bandcamp's long generated credentials are typed on a computer
                // instead, in the Tool Manager's Bandcamp Login form, and fill in
                // here when they arrive. Only for Bandcamp: any other server's
                // login is the one you know.
                if (forBandcamp) item {
                    TextRow(
                        title = "Send Login from a Computer",
                        subtitle = "Connect the phone to a computer via USB, go to dashboard.thelightphone.com " +
                            "and open the Toolbox. Under Amp, fill in Bandcamp Login, and Amp adds Bandcamp with it.",
                        subtitleLines = Int.MAX_VALUE,
                    )
                }
                // Only how the server is reached, nothing about what it plays:
                // quality lives on Data and Offline, and choosing a library is
                // the Sources page under More — this form's job ends at the
                // connection working. What Save found is said here, by Save:
                // at the top of the page it was scrolled out of sight.
                item { SectionLabel(status ?: "Connection") }
                item {
                    TextRow(
                        title = if (saving) "Checking…" else "Save",
                        onClick = {
                            if (saving) return@TextRow
                            // Editing a source not read yet: nothing to save into.
                            if (sourceId != null && source == null) return@TextRow
                            if (source == null && nickname.isBlank()) {
                                status = "Give this source a name."
                                return@TextRow
                            }
                            if (address.isBlank() || name.isBlank()) {
                                status = "Enter an address and username."
                                return@TextRow
                            }
                            // Unchanged means keep whatever is stored.
                            val password = newPass ?: config?.password.orEmpty()
                            if (forBandcamp) {
                                save(source, address.trim(), name.withoutSpaces(), password.withoutSpaces())
                            } else {
                                save(source, address.trim(), name.trim(), password)
                            }
                        },
                    )
                }
            }
        }
    }

    /** Fills the username and password from a login sent through the Tool Manager. */
    private fun fillFromComputer(login: SentLogin) {
        user = login.username
        newPass = login.password
        status = "Username and password filled in. Tap Save."
    }

    private fun edit(title: String, initial: String, kind: TextKind = TextKind.EXACT, onResult: (String) -> Unit) {
        // Not while a check is in flight: its answer goes back from this page,
        // and with the keyboard over it, it would close the keyboard instead.
        if (saving) return
        enterText(title, initial, kind, onResult)
    }

    /**
     * Ping each spelling of the address before committing, so a typo can't
     * leave the app pointed at something unreachable with no way back; then add
     * the source, or save the edit into [editing].
     */
    private fun save(editing: MusicSource?, address: String, username: String, password: String) {
        val nickname = nickname.trim()
        saving = true
        status = "Checking…"
        App.scope.launch {
            val outcome = firstAnsweringSpelling(SubsonicConfig.withoutRest(address)) { uri ->
                inspectSubsonicServer(uri, username, password, nickname)
            }
            val said = when (outcome) {
                is SignInOutcome.Settled -> outcome.reason
                is SignInOutcome.Missed -> outcome.reason
                is SignInOutcome.Found -> when {
                    // Saved even if the user has left meanwhile: the check passed.
                    editing != null -> saveEdit(editing, outcome.server.source)
                    else -> {
                        // Back on Main, and only if this page is still up:
                        // adding navigates, which after the user has left would
                        // act on whatever is on top. Its libraries are picked
                        // after this, before its first sync — see finishAddingSource.
                        withContext(Dispatchers.Main.immediate) {
                            if (!gone) adoptServer(outcome.server) { gone }
                        }
                        return@launch
                    }
                }
            }
            status = said
            saving = false
        }
    }

    /** [editing] takes the address and login [checked] answered at; what it says on the form. */
    private suspend fun saveEdit(editing: MusicSource, checked: MusicSource): String =
        if (takeCheckedLogin(editing, checked)) "Saved — reloading library" else "Saved"
}

/**
 * [editing] takes the address and login [checked] answered at. True when that
 * emptied the library to fetch again: a different address or account may mean
 * a different library, so the cached rows can't be trusted; the same server
 * with a new password can. The cache is the active source's: another source's
 * is left alone. http:// becoming https:// on the same address is the same
 * server (see securedBase).
 */
internal suspend fun takeCheckedLogin(editing: MusicSource, checked: MusicSource): Boolean {
    val sameAddress = editing.baseUrl.substringAfter("://")
        .equals(checked.baseUrl.substringAfter("://"), ignoreCase = true)
    val movedServer = !sameAddress || editing.username != checked.username
    val reload = movedServer && App.source.value.id == editing.id
    if (reload) {
        App.playback.stop()
        App.clearLibraryCache()
    }
    App.settings.saveSource(
        editing.copy(baseUrl = checked.baseUrl, username = checked.username, password = checked.password),
    )
    return reload
}

/** Bandcamp's Subsonic server — the same for every account. */
internal const val BANDCAMP_ADDRESS = "https://bandcamp.com/api/subsonic"

/** Whether a source's stored [address] is Bandcamp's, however it was typed when it was added. */
internal fun isBandcampAddress(address: String): Boolean =
    address.trim().trimEnd('/').equals(BANDCAMP_ADDRESS, ignoreCase = true)

/** Where Bandcamp's Subsonic credentials come from, shown just above the username and password. */
private const val BANDCAMP_HINT =
    "Not your usual Bandcamp login info! In a browser, log in at bandcamp.com, open Settings, " +
        "Fan, scroll to Subsonic and generate a login."
