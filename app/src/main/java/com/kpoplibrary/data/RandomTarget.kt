package com.kpoplibrary.data

sealed interface RandomTarget {
    data class GroupTarget(val item: Group) : RandomTarget
    data class ArtistTarget(val item: Artist) : RandomTarget
    data class CompanyTarget(val item: Company) : RandomTarget
}
