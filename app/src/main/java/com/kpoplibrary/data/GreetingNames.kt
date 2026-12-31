package com.kpoplibrary.data

/** Projection only. No extra table, IDs or artist fandoms in the greeting pool. */
data class GreetingFavorite(
    val isBias: Boolean,
    val groupName: String?,
    val fandomName1: String?,
    val fandomName2: String?,
    val fandomName3: String?,
    val fandomName4: String?,
    val artistName: String?,
    val chineseName: String?
)

internal data class GreetingNames(
    val fandoms: List<String> = emptyList(),
    val artists: List<String> = emptyList(),
    val biasFandoms: List<String> = emptyList(),
    val biasArtists: List<String> = emptyList()
)

private val missing = setOf(
    "null", "undefined", "none", "n/a", "n.a.", "unknown", "tba", "tbd",
    "无", "暂无", "未知", "未定", "未公开", "未公布", "暂无粉丝名"
)

// A decorated import must not supply a second emoji or bypass the emoji preference.
// Keep typographic symbols in official names, including ST☆RLIGHT and WIZ*ONE.
private val pictogram = Regex("[\\x{1F000}-\\x{1FAFF}\\uFE0F\\u20E3]")

private fun String?.validName(): String? {
    val trimmed = this?.trim() ?: return null
    // Numeric names such as TWS's "42" and punctuation such as WIZ*ONE are meaningful.
    return trimmed.takeIf {
        it.length in 1..48 && it.lowercase() !in missing && it.any(Char::isLetterOrDigit) &&
            it.none { c -> c.isISOControl() || c in "{}[]<>#" } && "://" !in it &&
            !pictogram.containsMatchIn(it)
    }
}

internal fun List<GreetingFavorite>.greetingNames(): GreetingNames {
    val fans = linkedMapOf<String, String>()
    val artists = linkedMapOf<String, String>()
    val favoriteFans = mutableSetOf<String>()
    val favoriteArtists = mutableSetOf<String>()
    for (row in this) {
        if (row.groupName != null) {
            val slots = listOf(row.fandomName1, row.fandomName2, row.fandomName3, row.fandomName4)
            val names = slots.mapNotNull { it.validName() }
                .flatMap { it.split('/', '／', '、', '|', '；', ';', '，', ',') }
                .mapNotNull { it.validName() }.toMutableList()
            // Older imports sometimes have only the official slot. The bundled seed has both.
            if (row.groupName.equals("Hearts2Hearts", true) &&
                names.any { it.equals("S2U", true) } && "哈啾" !in names
            ) names.add("哈啾")
            for (name in names) {
                val key = name.lowercase()
                val display = fans.getOrPut(key) { name }
                if (row.isBias) favoriteFans.add(display)
            }
        } else {
            val name = row.artistName.validName() ?: row.chineseName.validName() ?: continue
            val display = artists.getOrPut(name.lowercase()) { name }
            if (row.isBias) favoriteArtists.add(display)
        }
    }
    return GreetingNames(fans.values.toList(), artists.values.toList(),
        favoriteFans.toList(), favoriteArtists.toList())
}
