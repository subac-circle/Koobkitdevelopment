package com.egerony.app.core.nav

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A tapped invite link inside the app (e.g. in a chat message): the screen sets the 8-character code here,
 * KoobkitApp opens the invite route and joins at once.
 */
object InviteLinkBus {
    val code = MutableStateFlow<String?>(null)

    private val LINK = Regex("egerony://t/([A-Za-z0-9]{8})")

    /** The invite code found in a message text, or null. */
    fun codeIn(text: String?): String? = text?.let { LINK.find(it)?.groupValues?.get(1)?.uppercase() }
}
