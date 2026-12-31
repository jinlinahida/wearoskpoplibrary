package com.kpoplibrary.si

import com.kpoplibrary.data.LibraryDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Built on the watch. Names, memberships and aliases are never part of a search query or prompt. */
internal class SiNewsAudience(
    val groupType: String?,
    entries: List<Entry> = emptyList(),
) {
    internal data class Entry(
        val groupId: Long?, val type: String?, val isGroup: Boolean, val names: Set<String>,
        val artistId: Long? = null,
    ) {
        // The bundled group names include both (G)I-DLE and (여자)아이들 with an optional prefix.
        val variants = if (isGroup) names + names.filter { it.startsWith('(') }.map { it.substringAfter(')') }
            else names
    }

    private val byName = buildMap<String, MutableSet<Entry>> {
        entries.forEach { entry ->
            entry.variants.map(::normalizeNewsName).filter { it.isNotEmpty() }.forEach { key ->
                getOrPut(key) { mutableSetOf() }.add(entry)
            }
        }
    }

    private fun resolve(subjects: List<String>): List<Entry>? {
        val options = subjects.map { byName[normalizeNewsName(it)].orEmpty() }
        val groups = options.mapNotNull { it.singleOrNull()?.takeIf(Entry::isGroup)?.groupId }.toSet()
        return options.map { candidates ->
            val entry = candidates.singleOrNull()
                ?: candidates.singleOrNull { it.groupId != null && it.groupId in groups }
                ?: return null
            if (groupType != null && (entry.groupId == null || entry.type != groupType)) return null
            entry
        }
    }

    fun accepts(subjects: List<String>, headline: String): Boolean {
        if (groupType == null) return true
        if (subjects.isEmpty() || resolve(subjects) == null) return false
        // Also check explicitly named co-stars if the model omitted one from the subjects array.
        return byName.none { (name, matches) ->
            name.length >= 2 && matches.all { it.groupId == null || it.type != groupType } &&
                headline.contains(name, ignoreCase = true) &&
                (!name.first().isAsciiName() ||
                    Regex("(?i)(?<![a-z0-9])${Regex.escape(name)}(?![a-z0-9])").containsMatchIn(headline))
        }
    }

    fun supported(subjects: List<String>, sourceText: String): Boolean {
        val normalized = normalizeNewsName(sourceText)
        // Even in the all-groups feed, a source and its Chinese summary can use
        // different names. If identity is ambiguous, require the literal subject.
        val aliases = resolve(subjects)
        if (groupType != null && aliases == null) return false
        return subjects.withIndex().all { (index, name) ->
            val options = aliases?.get(index)?.variants ?: setOf(name)
            options.any {
                val key = normalizeNewsName(it)
                when {
                    key.isEmpty() || key !in normalized -> false
                    // Keep short names such as IVE distinct from words such as LIVE.
                    key.all { c -> c.isAsciiName() } -> {
                        val pattern = key.toList().joinToString("[^a-z0-9]*")
                        Regex("(?i)(?<![a-z0-9])$pattern(?![a-z0-9])").containsMatchIn(sourceText)
                    }
                    else -> true
                }
            }
        }
    }

    /** For an original release headline, only accept an unambiguous, explicitly named group. */
    fun headlineGroup(headline: String): String? {
        val normalized = normalizeNewsName(headline)
        val groups = byName.asSequence().mapNotNull { (name, entries) ->
            val entry = entries.singleOrNull() ?: return@mapNotNull null
            if (!entry.isGroup || name.length < 2 || name !in normalized) return@mapNotNull null
            entry.takeIf { supported(listOf(name), headline) }
        }.distinct().take(2).toList()
        val group = groups.singleOrNull() ?: return null
        val name = group.variants.firstOrNull { it.isNotBlank() && headline.startsWith(it, ignoreCase = true) }
            ?: return null
        return name.takeIf { accepts(listOf(it), headline) }
    }

    private fun Char.isAsciiName() = this in 'a'..'z' || this in '0'..'9'

    companion object {
        suspend fun load(dao: LibraryDao, groupType: String?): SiNewsAudience = withContext(Dispatchers.IO) {
            val groups = dao.groupNames().associateBy { it.id }
            val aliases = dao.verifiedAliasNames().groupBy { it.artistId }
            val entries = buildList {
                groups.values.forEach {
                    add(Entry(it.id, it.type.name, true, setOf(it.name, it.koreanName)))
                }
                dao.artistNames().forEach { artist ->
                    val names = buildSet {
                        add(artist.name)
                        add(artist.koreanName)
                        artist.chineseName?.let(::add)
                        aliases[artist.id].orEmpty().forEach { add(it.name) }
                    }
                    add(Entry(artist.groupId, groups[artist.groupId]?.type?.name, false, names, artist.id))
                }
            }
            SiNewsAudience(groupType, entries)
        }
    }
}
