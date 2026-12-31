package com.kpoplibrary.data

/**
 * 预置资料 v13–v30 中使用中文姓名的档案，在 v31 起改为对应的活动名。
 * 此表只用于已知内置库升级，不能据此推断自定义库中相同 ID 的身份。
 */
internal data class BundledArtistNameCorrection(
    val id: Long,
    val oldName: String,
    val newName: String,
    val groupId: Long,
    val companyId: Long,
    val debutDate: String,
    val oldKoreanName: String = "",
    val newKoreanName: String = oldKoreanName,
    val birthday: String = "",
)

internal val bundledArtistNameCorrections = listOf(
    BundledArtistNameCorrection(805, "柳沇秀", "Yeonsu", 135, 71, "2023-05-09", newKoreanName = "연수"),
    BundledArtistNameCorrection(806, "郑曙元", "Seowon", 135, 71, "2023-05-09", newKoreanName = "서원"),
    BundledArtistNameCorrection(807, "林汭拏", "Sena", 135, 71, "2023-05-09", newKoreanName = "세나"),
    BundledArtistNameCorrection(808, "尹彩银", "Chaeeun", 135, 71, "2023-05-09", newKoreanName = "채은"),
    BundledArtistNameCorrection(809, "赵升彩", "Seungchae", 135, 71, "2023-05-09", newKoreanName = "승채"),
    BundledArtistNameCorrection(822, "仁顺伊", "Insooni", 138, 3, "2023-12-01", oldKoreanName = "인순이"),
    BundledArtistNameCorrection(823, "朴美京", "Park Mi-kyung", 138, 3, "2023-12-01", oldKoreanName = "박미경"),
    BundledArtistNameCorrection(824, "愼孝范", "Shin Hyo-beom", 138, 3, "2023-12-01", oldKoreanName = "신효범"),
    BundledArtistNameCorrection(825, "李银美", "Lee Eun-mi", 138, 3, "2023-12-01", oldKoreanName = "이은미"),
    BundledArtistNameCorrection(838, "曾雪瑶", "XUEYAO", 140, 74, "2024-04-06"),
    BundledArtistNameCorrection(839, "欧阳娣娣", "DIDI", 140, 74, "2024-04-06"),
    BundledArtistNameCorrection(840, "朱奕萌", "EMMA", 140, 74, "2024-04-06"),
    BundledArtistNameCorrection(841, "笠原桃奈", "MOMONA", 141, 75, "2024-04-17"),
    BundledArtistNameCorrection(842, "村上璃杏", "RINON", 141, 75, "2024-04-17"),
    BundledArtistNameCorrection(843, "高见文宁", "AYANE", 141, 75, "2024-04-17", birthday = "2005-05-15"),
    BundledArtistNameCorrection(844, "樱井美羽", "MIU", 141, 75, "2024-04-17"),
    BundledArtistNameCorrection(845, "山本铃", "SUZU", 141, 75, "2024-04-17", birthday = "2006-12-16"),
    BundledArtistNameCorrection(846, "佐佐木心菜", "KOKONA", 141, 75, "2024-04-17", birthday = "2006-01-30"),
    BundledArtistNameCorrection(847, "饭田栞月", "SHIZUKU", 141, 75, "2024-04-17"),
    BundledArtistNameCorrection(848, "清水惠子", "KEIKO", 141, 75, "2024-04-17", birthday = "2005-11-27"),
    BundledArtistNameCorrection(849, "石井兰", "RAN", 141, 75, "2024-04-17"),
    BundledArtistNameCorrection(850, "海老原鼓", "TSUZUMI", 141, 75, "2024-04-17"),
    BundledArtistNameCorrection(851, "加藤心", "COCORO", 141, 75, "2024-04-17"),
)

private val correctionOwners = mapOf(
    135L to ("ADYA" to "Starting House Entertainment"),
    138L to ("GOLDEN GIRLS" to "JYP Entertainment"),
    140L to ("Gen1es" to "RYCE Entertainment"),
    141L to ("ME:I" to "LAPONE Entertainment"),
)

/** 仅匹配两端均符合已核对记录的内置库更新。 */
internal fun trustedBundledArtistNameCorrections(
    old: DatabaseSnapshot?,
    target: DatabaseSnapshot,
    oldSource: LibrarySource?,
    targetIsCustom: Boolean,
): Map<Long, Long> {
    if (old == null || oldSource?.custom != false || targetIsCustom ||
        old.databaseInfo.databaseVersion < 13 || target.databaseInfo.databaseVersion < 31 ||
        old.databaseInfo.databaseVersion >= target.databaseInfo.databaseVersion
    ) return emptyMap()

    val previous = old.artists.associateBy(Artist::id)
    val updated = target.artists.associateBy(Artist::id)
    val oldGroups = old.groups.associateBy(Group::id)
    val targetGroups = target.groups.associateBy(Group::id)
    val oldCompanies = old.companies.associateBy(Company::id)
    val targetCompanies = target.companies.associateBy(Company::id)
    return bundledArtistNameCorrections.mapNotNull { correction ->
        val before = previous[correction.id] ?: return@mapNotNull null
        val after = updated[correction.id] ?: return@mapNotNull null
        val (groupName, companyName) = correctionOwners[correction.groupId] ?: return@mapNotNull null
        val oldGroup = oldGroups[correction.groupId] ?: return@mapNotNull null
        val targetGroup = targetGroups[correction.groupId] ?: return@mapNotNull null
        if (oldGroup.name != groupName || targetGroup.name != groupName ||
            oldGroup.companyId != correction.companyId || targetGroup.companyId != correction.companyId ||
            oldCompanies[correction.companyId]?.name != companyName ||
            targetCompanies[correction.companyId]?.name != companyName
        ) return@mapNotNull null
        fun Artist.matchesCommonFields() =
            groupId == correction.groupId && companyId == correction.companyId &&
                debutDate == correction.debutDate && birthday == correction.birthday
        val previousMatches = if (old.databaseInfo.databaseVersion <= 30) {
            before.name == correction.oldName && before.koreanName == correction.oldKoreanName &&
                before.chineseName.isNullOrBlank()
        } else {
            before.name == correction.newName && before.koreanName == correction.newKoreanName &&
                before.chineseName == correction.oldName
        }
        val targetMatches = after.name == correction.newName && after.koreanName == correction.newKoreanName &&
            after.chineseName == correction.oldName
        if (previousMatches && targetMatches && before.matchesCommonFields() && after.matchesCommonFields()) {
            correction.id to correction.id
        } else null
    }.toMap()
}
