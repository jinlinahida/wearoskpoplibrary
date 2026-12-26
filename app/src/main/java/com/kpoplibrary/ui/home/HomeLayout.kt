package com.kpoplibrary.ui.home

import androidx.annotation.StringRes
import com.kpoplibrary.R

/** 首页的设置入口、资料更新提示和更新时间不参与排序，隐藏所有入口时仍能恢复。 */
internal enum class HomeFeature(val id: String, @StringRes val title: Int, @StringRes val subtitle: Int) {
    SEARCH("home-search", R.string.home_search, R.string.home_search_caption),
    NEWS("home-si-news", R.string.si_news_title, R.string.si_news_entry_subtitle),
    ASK("home-si-ask", R.string.si_ask_title, R.string.si_ask_entry_subtitle),
    DATES("home-daysmatter", R.string.home_days, R.string.home_days_caption),
    FAVORITES("home-favorites", R.string.home_favorites, R.string.home_favorites_caption),
}

internal data class HomeLayout(
    val order: List<HomeFeature> = HomeFeature.entries,
    val hidden: Set<HomeFeature> = emptySet(),
) {
    val visible get() = order.filterNot { it in hidden }

    fun toggle(feature: HomeFeature) =
        copy(hidden = if (feature in hidden) hidden - feature else hidden + feature)

    fun move(from: HomeFeature, to: HomeFeature): HomeLayout {
        val target = order.indexOf(to)
        if (from == to || target < 0 || from !in order) return this
        return copy(order = order.toMutableList().apply {
            remove(from)
            add(target, from)
        })
    }

    companion object {
        fun restore(order: String?, hidden: Set<String>): HomeLayout {
            val entries = HomeFeature.entries
            val byId = entries.associateBy { it.id }
            // 只存稳定的 ID，旧版本中不存在的新功能会补在末尾。
            return HomeLayout(
                order = (order.orEmpty().split(',').mapNotNull(byId::get) + entries).distinct(),
                hidden = hidden.mapNotNullTo(mutableSetOf(), byId::get),
            )
        }
    }
}
