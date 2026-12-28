package app.ember.browser

/** Bookmarks are shared. A null history filter means all Spaces, never private mode. */
internal data class SuggestionScope(val spaceId: String, val incognito: Boolean, val allSpaces: Boolean = false) {
    val allowHistory get() = !incognito
    val historyFilter get() = spaceId.takeUnless { allSpaces && allowHistory }
    fun allowRemote(enabled: Boolean) = enabled && !incognito

    fun historyMatch(): String {
        check(allowHistory)
        val match = "(url LIKE ?1 ESCAPE '\\' OR title LIKE ?1 ESCAPE '\\')"
        return if (historyFilter == null) match else "space_id=?2 AND $match"
    }
}
