package gov.anzong.androidnga.update

internal enum class GithubReleaseNoteKind { TEXT, HEADING, BULLET }
internal data class GithubReleaseNoteLine(val text: String, val kind: GithubReleaseNoteKind)

/** Release text stays data; parsing must never execute HTML or activate links. */
internal object GithubReleaseNotes {
    private val heading = Regex("^ {0,3}#{1,6}[ \\t]+(.+?)(?:[ \\t]+#+)?[ \\t]*$")
    private val bullet = Regex("^ {0,3}[-*+][ \\t]+(.+)$")
    private val fence = Regex("^ {0,3}(`{3,}|~{3,})(.*)$")

    fun parse(notes: String): List<GithubReleaseNoteLine> {
        var fenceCharacter: Char? = null
        var fenceLength = 0
        return notes.lines().map { line ->
            val delimiter = fence.matchEntire(line)
            when {
                fenceCharacter != null -> {
                    if (delimiter != null && delimiter.groupValues[1].first() == fenceCharacter &&
                        delimiter.groupValues[1].length >= fenceLength && delimiter.groupValues[2].isBlank()) {
                        fenceCharacter = null
                    }
                    GithubReleaseNoteLine(line, GithubReleaseNoteKind.TEXT)
                }
                delimiter != null -> {
                    fenceCharacter = delimiter.groupValues[1].first()
                    fenceLength = delimiter.groupValues[1].length
                    GithubReleaseNoteLine(line, GithubReleaseNoteKind.TEXT)
                }
                else -> heading.matchEntire(line)?.let { GithubReleaseNoteLine(it.groupValues[1], GithubReleaseNoteKind.HEADING) }
                    ?: bullet.matchEntire(line)?.let { GithubReleaseNoteLine(it.groupValues[1], GithubReleaseNoteKind.BULLET) }
                    ?: GithubReleaseNoteLine(line, GithubReleaseNoteKind.TEXT)
            }
        }
    }
}
