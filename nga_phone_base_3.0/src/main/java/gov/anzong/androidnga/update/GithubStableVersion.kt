package gov.anzong.androidnga.update

import java.math.BigInteger

/** Only canonical stable SemVer X.Y.Z; never normalize an untrusted tag. */
class GithubStableVersion private constructor(
    val tag: String,
    private val components: List<BigInteger>,
) : Comparable<GithubStableVersion> {
    override fun compareTo(other: GithubStableVersion): Int {
        components.indices.forEach { index ->
            val comparison = components[index].compareTo(other.components[index])
            if (comparison != 0) return comparison
        }
        return 0
    }

    override fun equals(other: Any?): Boolean = other is GithubStableVersion && tag == other.tag
    override fun hashCode(): Int = tag.hashCode()
    override fun toString(): String = tag

    companion object {
        private val STABLE = Regex("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)")
        fun parse(tag: String?): GithubStableVersion? {
            if (tag == null || tag.length > 128 || !STABLE.matches(tag)) return null
            return GithubStableVersion(tag, tag.split('.').map(::BigInteger))
        }
    }
}
