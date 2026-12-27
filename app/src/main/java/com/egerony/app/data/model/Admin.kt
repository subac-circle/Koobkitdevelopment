package com.egerony.app.data.model

import com.egerony.app.data.profile.AppRole

data class AdminUser(
    val id: String,
    val name: String,
    val email: String?,
    val role: AppRole,
    /** Set when the owner banned this account (ISO time), null otherwise. */
    val bannedAt: String? = null,
    val banReason: String? = null
)

/** A Sport team as the owner sees it in Admin > Koox Sports. */
data class AdminTeam(
    val id: String,
    val name: String,
    val coachName: String,
    val coachPhone: String
)
