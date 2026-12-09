package com.sublunar.amp.data

/**
 * A login typed on a computer and sent through the Tool Manager, with the
 * name and address if they were filled in (null where left for the defaults).
 * Never printed: see [toString].
 */
class SentLogin(
    val username: String,
    val password: String,
    val name: String? = null,
    val address: String? = null,
) {
    override fun toString(): String = "SentLogin(…)"
}
