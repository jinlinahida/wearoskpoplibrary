package com.kpoplibrary.si

import com.kpoplibrary.data.Artist
import com.kpoplibrary.data.ArtistAlias
import com.kpoplibrary.data.Company
import com.kpoplibrary.data.Group
import com.kpoplibrary.data.GroupType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SiContextBuilderTest {
    private val artist = Artist(
        id = 1L,
        name = "IU",
        koreanName = "아이유",
        birthday = "1993-05-16",
        debutDate = "2008-09-18",
        groupId = 2L,
        companyId = 3L,
        representativeWorks = listOf("Palette"),
        description = "创作歌手简介",
        chineseName = "李知恩",
        nationality = "韩国",
        mbti = "INFP",
        emoji = "MIC",
        position = "主唱",
        favoriteFood = "泡菜",
        favoriteColor = "紫色",
        animalSymbol = "兔子",
        funFacts = "趣闻内容",
        memberStatus = "FORMER",
        lifeStatus = "ALIVE",
        statusDate = "2020-01-01",
        statusNote = "状态备注",
        sourceUrl = "https://example.com/iu",
    )

    private val group = Group(
        id = 2L,
        name = "TestGroup",
        koreanName = "테스트",
        type = GroupType.GIRL,
        companyId = 3L,
        debutDate = "2010-01-01",
        generation = "3",
        representativeWorks = listOf("团体代表作"),
        description = "团体简介",
        careerStatus = "DISBANDED",
    )

    private val company = Company(id = 3L, name = "TestCompany", description = "公司简介")

    @Test
    fun `context keeps identity anchors`() {
        val context = SiContextBuilder.artistContext(artist, group, company, emptyList())

        listOf(
            "IU",
            "아이유",
            "李知恩",
            "TestGroup",
            "TestCompany",
            "1993-05-16",
            "2008-09-18",
            "主唱",
            "已退团",
            "团体已解散",
        ).forEach { assertTrue("缺少字段：$it", context.contains(it)) }
    }

    @Test
    fun `context excludes profile and behaviour fields`() {
        val context = SiContextBuilder.artistContext(artist, group, company, emptyList())

        listOf(
            "Palette",
            "创作歌手简介",
            "韩国",
            "INFP",
            "MIC",
            "泡菜",
            "紫色",
            "兔子",
            "趣闻内容",
            "团体代表作",
            "团体简介",
            "公司简介",
            "2020-01-01",
            "状态备注",
            "https://example.com/iu",
        ).forEach { assertFalse("不应包含：$it", context.contains(it)) }
    }

    @Test
    fun `only verified chinese aliases are used`() {
        val aliases = listOf(
            ArtistAlias(artistId = 1L, name = "知恩", kind = "OFFICIAL_CN", language = "zh", verified = true),
            ArtistAlias(artistId = 1L, name = "未验证译名", kind = "FAN_TRANSLIT", language = "zh", verified = false),
            ArtistAlias(artistId = 1L, name = "日本語名", kind = "JAPANESE", language = "ja", verified = true),
            ArtistAlias(artistId = 1L, name = "饭圈昵称", kind = "NICKNAME", language = "zh", verified = true),
        )

        val context = SiContextBuilder.artistContext(artist, group, company, aliases)

        assertTrue(context.contains("知恩"))
        assertFalse(context.contains("未验证译名"))
        assertFalse(context.contains("日本語名"))
        assertFalse(context.contains("饭圈昵称"))
    }

    @Test
    fun `context is trimmed to the limit and keeps name and group`() {
        val longCompany = Company(id = 3L, name = "公司".repeat(500), description = "")

        val context = SiContextBuilder.artistContext(artist, group, longCompany, emptyList())

        assertTrue(context.length <= SiContextBuilder.MAX_CONTEXT_LENGTH)
        assertTrue(context.startsWith("艺人：IU"))
        assertTrue(context.contains("所属团体：TestGroup"))
    }

    @Test
    fun `deceased artist status is included`() {
        val deceased = artist.copy(lifeStatus = "DECEASED", memberStatus = "CURRENT")

        val context = SiContextBuilder.artistContext(deceased, null, null, emptyList())

        assertTrue(context.contains("已故"))
        assertFalse(context.contains("已退团"))
        assertFalse(context.contains("所属团体"))
    }
}
