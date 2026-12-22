package org.vorkinn.devi.releases

private val VERSION = Regex("""(v?)(\d{1,9})\.(\d{1,9})\.(\d{1,9})(-beta(?:\.(\d{1,9}))?)?""")

/** The version which a [tag] such as `v1.2.3` names, or `v1.2.3-beta` or `v1.2.3-beta.2` for a beta of it. */
class Version private constructor(val tag: String, private val prefix: String, private val numbers: List<Int>) :
    Comparable<Version> {

    val isBeta
        get() = numbers.last() != STABLE

    /** The version a beta is one of, and itself otherwise. */
    val stable
        get() = of(prefix, numbers.take(PARTS))

    fun next(bump: VersionBump, beta: Boolean): Version {
        val (major, minor, patch) = numbers
        val next =
            when (bump) {
                VersionBump.PATCH -> listOf(major, minor, patch + 1)
                VersionBump.MINOR -> listOf(major, minor + 1, 0)
                VersionBump.MAJOR -> listOf(major + 1, 0, 0)
            }
        return of(prefix, next, beta)
    }

    override fun compareTo(other: Version): Int = compareValuesBy(this, other, *BY_NUMBER)

    companion object {
        /** Major, minor and patch. */
        private const val PARTS = 3
        /** Where a beta has its number, so that it comes before its stable version. */
        private const val STABLE = Int.MAX_VALUE
        private val BY_NUMBER = Array<(Version) -> Int>(PARTS + 1) { part -> { it.numbers[part] } }

        /** What the first version follows. */
        val NONE = of("v", listOf(0, 0, 0))

        /** Null if [tag] is something else, such as one which moves along with a channel. */
        fun parse(tag: String): Version? {
            val groups = VERSION.matchEntire(tag)?.groupValues?.drop(1) ?: return null
            val (beta, number) = groups.drop(1 + PARTS)
            val last = if (beta.isEmpty()) STABLE else number.ifEmpty { "1" }.toInt()
            return Version(tag, prefix = groups[0], groups.drop(1).take(PARTS).map { it.toInt() } + last)
        }

        private fun of(prefix: String, numbers: List<Int>, beta: Boolean = false): Version {
            val tag = prefix + numbers.joinToString(".") + if (beta) "-beta" else ""
            return Version(tag, prefix, numbers + if (beta) 1 else STABLE)
        }
    }
}

/** The highest version among [tags], which may have others among them. */
fun latestVersion(tags: List<String>): Version? = tags.mapNotNull(Version::parse).maxOrNull()

/** What can follow the highest version among [tags]. With [beta], a beta of each. */
fun nextVersions(tags: List<String>, beta: Boolean): List<NextVersion> {
    val latest = latestVersion(tags) ?: Version.NONE
    return VersionBump.entries.map { NextVersion(it, latest.next(it, beta).tag) }
}
