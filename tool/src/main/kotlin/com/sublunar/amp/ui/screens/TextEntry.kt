package com.sublunar.amp.ui.screens

import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.textentry.LightTextEditResult

/** How a field is typed: which the keyboard capitalises, and which it hides. */
enum class TextKind {
    /** A name people read: playlists, sources. Sentences start with a capital. */
    NAME,

    /** Typed exactly as it is: usernames, searches. */
    EXACT,

    /**
     * Typed exactly, and wrapped over as many lines as it needs, so a long
     * address or token can be read whole. LightOS's one-line field shows only
     * its end. Line breaks typed into it are dropped.
     */
    LONG,

    /** Shown as dots, never capitalised. */
    PASSWORD,
}

/**
 * Lets the user type [title] full screen in LightOS's keyboard app (the SDK's
 * own editor on a phone without one), and hands [onResult] what was
 * submitted. Backing out hands back nothing.
 */
fun SimpleLightScreen<*>.enterText(
    title: String,
    initial: String,
    kind: TextKind,
    onResult: (String) -> Unit,
) {
    val wraps = kind == TextKind.LONG
    editText(
        title = title,
        text = initial,
        singleLine = !wraps,
        autoCapitalize = kind == TextKind.NAME,
        password = kind == TextKind.PASSWORD,
    ) { result ->
        if (result !is LightTextEditResult.Submitted) return@editText
        onResult(if (wraps) result.text.lines().joinToString("") else result.text)
    }
}
