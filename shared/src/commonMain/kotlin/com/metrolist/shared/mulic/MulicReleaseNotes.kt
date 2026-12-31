package com.metrolist.shared.mulic

/**
 * Filters a structured Mulic GitHub Release body so each platform only displays
 * changes relevant to it (shared/both + current platform) and omits raw download/SHA-256 footers.
 * Older releases without platform headings are returned intact (minus the downloads table).
 */
fun filterMulicReleaseNotes(
    markdown: String,
    isDesktop: Boolean,
): String {
    if (markdown.isBlank()) return markdown
    val lines = markdown.replace("\r\n", "\n").lines()
    val intro = mutableListOf<String>()
    val sections = mutableListOf<Pair<String, MutableList<String>>>()
    var current: Pair<String, MutableList<String>>? = null

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("### ")) {
            val heading = trimmed.removePrefix("### ").trim()
            current = heading to mutableListOf(line)
            sections.add(current)
        } else if (current == null) {
            intro.add(line)
        } else {
            current.second.add(line)
        }
    }

    val hasPlatformSections = sections.any { (heading, _) -> classifySection(heading) in setOf(SectionKind.ANDROID, SectionKind.DESKTOP, SectionKind.BOTH) }
    val keptSections =
        sections.filter { (heading, _) ->
            when (classifySection(heading)) {
                SectionKind.DOWNLOADS -> false
                SectionKind.ANDROID -> !isDesktop
                SectionKind.DESKTOP -> isDesktop
                SectionKind.BOTH -> true
                SectionKind.OTHER -> !hasPlatformSections
            }
        }

    val result =
        buildList {
            addAll(intro)
            keptSections.forEach { (_, sectionLines) -> addAll(sectionLines) }
        }.joinToString("\n").trim()

    return result.ifBlank { markdown.trim() }
}

private enum class SectionKind { BOTH, ANDROID, DESKTOP, DOWNLOADS, OTHER }

private fun classifySection(heading: String): SectionKind {
    val lower = heading.lowercase()
    return when {
        "download" in lower && ("verification" in lower || "sha" in lower || lower == "downloads") -> SectionKind.DOWNLOADS
        "android" in lower && "windows" !in lower && "desktop" !in lower -> SectionKind.ANDROID
        ("windows" in lower || "desktop" in lower) && "android" !in lower -> SectionKind.DESKTOP
        lower in setOf("both", "shared", "all platforms", "general", "android & windows", "android and windows") -> SectionKind.BOTH
        else -> SectionKind.OTHER
    }
}
