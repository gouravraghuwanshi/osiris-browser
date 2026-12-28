package app.ember.browser

/** One row in the address bar dropdown. url == null means "search for text". */
data class Suggestion(val text: String, val url: String?, val sub: String = "", val cmd: String? = null)

/** Main-thread state for one query. Local rows stay nearest the bottom-aligned pill. */
internal class SuggestionResults(private val publish: (List<Suggestion>) -> Unit) {
    private var matches: List<Suggestion>? = null
    private var searches = emptyList<String>()

    fun local(rows: List<Suggestion>) {
        matches = rows
        render(rows)
    }

    fun remote(terms: List<String>) {
        if (terms.isEmpty()) return
        searches = terms
        matches?.let { render(it) }
    }

    private fun render(rows: List<Suggestion>) {
        val extra = searches.asSequence()
            .filter { term -> rows.none { it.text.equals(term, ignoreCase = true) } }
            .take(5).map { Suggestion(it, null) }.toList()
        publish((rows + extra).reversed())
    }
}
