package io.nekohasekai.sagernet.ui

internal object ReleaseUpdate {
    private val releaseTag = Regex("""v(\d+\.\d+\.\d+-(?:beta\.\d+|preview|stable))\.(\d+)""")

    data class Candidate(val code: Long, val apkName: String)

    fun candidate(
        tag: String,
        draft: Boolean,
        prerelease: Boolean,
        includeBeta: Boolean,
        currentBest: Long,
        uploadedNames: () -> List<String>
    ): Candidate? {
        if (draft || (!includeBeta && prerelease)) return null
        val match = releaseTag.matchEntire(tag) ?: return null
        val code = match.groupValues[2].toLongOrNull() ?: return null
        if (code <= currentBest) return null
        val releaseVersion = match.groupValues[1]
        val apkName = "atoll-$releaseVersion-arm64-v8a.apk"
        if (apkName !in uploadedNames()) return null
        return Candidate(code, apkName)
    }

    fun isUpgrade(available: Long, installed: Long): Boolean = available > installed
}
