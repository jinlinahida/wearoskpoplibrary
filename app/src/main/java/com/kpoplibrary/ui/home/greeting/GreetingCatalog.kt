package com.kpoplibrary.ui.home.greeting

import com.kpoplibrary.ui.home.greeting.DayPart.*
import com.kpoplibrary.ui.home.greeting.Occasion.*

internal enum class Category(val weight: Int) {
    TIME(30), FANDOM(25), KPOP(20), ARTIST(10), GENERAL(10), OCCASION(5)
}

internal enum class Format(val weight: Int) { SINGLE(35), PAIR(45), QUESTION(20) }

internal data class GreetingTemplate(
    val category: Category,
    val main: String,
    val supporting: String?,
    val emoji: String?,
    val part: DayPart? = null,
    val occasion: Occasion? = null
) {
    // Stable across reordering, substitutions and emoji preferences. Never store a person's name.
    val id = "$main\n${supporting.orEmpty()}".hashCode().toString()
    val format = when {
        supporting != null -> Format.PAIR
        main.endsWith('？') -> Format.QUESTION
        else -> Format.SINGLE
    }
}

/** Each entry is a complete thought. Optional emoji belong to that entry only. */
internal val greetingCatalog: List<GreetingTemplate> = buildList {
    fun time(part: DayPart, main: String, sub: String? = null, emoji: String? = null) {
        add(GreetingTemplate(Category.TIME, main, sub, emoji, part))
    }
    time(LATE, "嗨，夜猫子", "还在看直拍吗？", "🥱")
    time(LATE, "还没睡呀？", "又在补物料吗？", "🌙")
    time(LATE, "这么晚啦", "今天也辛苦了", "🌙")
    time(LATE, "夜深了", emoji = "🌙")
    time(LATE, "睡意来了吗？", emoji = "🥱")
    time(LATE, "轻轻说声晚安", emoji = "🌙")

    time(DAWN, "早安", "昨晚睡得好吗？", "☀️")
    time(DAWN, "醒啦？", "先伸个懒腰吧", "☀️")
    time(DAWN, "今天起得真早", emoji = "🌤️")
    time(DAWN, "早呀", "第一首听什么？", "🎧")
    time(DAWN, "新的一天开始啦", emoji = "☀️")
    time(DAWN, "早餐想吃什么？", emoji = "🍞")

    time(MORNING, "上午好", "今天想看看谁？", "☀️")
    time(MORNING, "早上好呀", emoji = "🌤️")
    time(MORNING, "早安", "今天有期待的事吗？", "✨")
    time(MORNING, "忙里偷个闲？", emoji = "☕")
    time(MORNING, "今天也要开心", emoji = "☀️")
    time(MORNING, "上午好呀", "耳机里在放什么？", "🎧")

    time(NOON, "午安", "吃过午饭了吗？", "🍚")
    time(NOON, "中午好", "休息一下吧", "☀️")
    time(NOON, "午休时间到", emoji = "🥱")
    time(NOON, "午饭配什么看？", emoji = "🍜")
    time(NOON, "午安呀", "下午有什么安排？", "🌤️")
    time(NOON, "上午辛苦啦")

    time(AFTERNOON, "下午好", "今天过得怎么样？", "🌤️")
    time(AFTERNOON, "有点困了吗？", "来点有节奏的？", "🎧")
    time(AFTERNOON, "喝杯茶吧", emoji = "🍵")
    time(AFTERNOON, "下午好呀", "想认识一个新团吗？", "✨")
    time(AFTERNOON, "歇一小会儿吧", emoji = "☕")
    time(AFTERNOON, "下午茶选好了吗？", emoji = "🍰")

    time(DUSK, "傍晚好", "今天也辛苦了", "🌆")
    time(DUSK, "到傍晚啦", "今天顺利吗？", "🌇")
    time(DUSK, "晚饭有着落吗？", emoji = "🍜")
    time(DUSK, "傍晚好呀", "回家路上听什么？", "🎧")
    time(DUSK, "今天看到晚霞了吗？", emoji = "🌇")
    time(DUSK, "先松口气吧")

    time(EVENING, "晚上好", "今天过得顺心吗？", "🌙")
    time(EVENING, "忙完了吗？", "留点时间给自己", "🌙")
    time(EVENING, "今晚想看哪场？", emoji = "🎤")
    time(EVENING, "享受今晚吧", emoji = "✨")
    time(EVENING, "晚上好呀", "今天有好消息吗？", "🌙")
    time(EVENING, "今天也辛苦啦")

    time(NIGHT, "夜深啦", "今天过得怎么样？", "🌙")
    time(NIGHT, "还醒着呀", "在想谁呢？", "🥱")
    time(NIGHT, "晚安", "祝你做个好梦", "🌙")
    time(NIGHT, "睡前听哪首？", emoji = "🎧")
    time(NIGHT, "今晚早点休息", emoji = "🌙")
    time(NIGHT, "嗨，夜猫子", "最后再看一场？", "🌙")

    fun general(main: String, sub: String? = null, emoji: String? = null) {
        add(GreetingTemplate(Category.GENERAL, main, sub, emoji))
    }
    general("嗨", "今天有什么计划？", "👋")
    general("见到你真好", emoji = "✨")
    general("最近还好吗？")
    general("来啦", "从哪里开始呢？", "👋")
    general("今天想见谁？", emoji = "✨")
    general("有空逛逛吗？")
    general("好巧", "我也刚好有空")
    general("今天心情如何？", emoji = "🌤️")
    general("给自己几分钟", emoji = "☕")
    general("慢慢来", "今天不赶时间")
    general("有想念的人吗？", emoji = "💭")
    general("你好呀", "最近在忙什么？", "👋")
    general("随便逛逛吧")
    general("最近有什么惊喜？", emoji = "✨")
    general("今天是{weekday}", "有什么小期待？", "✨")
    general("{weekday}好呀", emoji = "👋")

    fun pop(main: String, sub: String? = null, emoji: String? = null) {
        add(GreetingTemplate(Category.KPOP, main, sub, emoji))
    }
    pop("今天想了解哪个团？", emoji = "🎤")
    pop("最近有新墙头吗？", emoji = "✨")
    pop("谁让你入坑的？", emoji = "💭")
    pop("今天也心动了吗？", emoji = "💗")
    pop("要翻翻收藏吗？", emoji = "⭐")
    pop("最近在循环哪首？", emoji = "🎧")
    pop("还记得入坑曲吗？", emoji = "🎵")
    pop("哪段副歌最上头？", emoji = "🎶")
    pop("在等谁回归？", emoji = "✨")
    pop("今天谁过生日？", emoji = "🎂")
    pop("要去随机逛逛吗？", emoji = "🎲")
    pop("想补哪一代？", emoji = "🎤")
    pop("最喜欢哪次造型？", emoji = "✨")
    pop("这次想认谁？", "从名字开始吧", "👋")
    pop("来考考记性", "还记得出道日吗？")
    pop("说到神仙舞台", "你最先想到谁？", "🎤")
    pop("突然好奇", "谁是你的初本命？", "💭")
    pop("今天来补课？", "从哪个团开始？", "📚")
    pop("好久没听的歌", "想起哪一首了？", "🎧")
    pop("要是能去现场", "最想听哪首？", "🎤")
    pop("安可时间到", "想再听哪首？", "🎤")
    pop("留首歌给自己", emoji = "🎵")

    fun fan(main: String, sub: String? = null, emoji: String? = null, part: DayPart? = null,
            occasion: Occasion? = null) {
        add(GreetingTemplate(Category.FANDOM, main, sub, emoji, part, occasion))
    }
    fan("嗨，{fandom}", "还在刷舞台吗？", "🌙", LATE)
    fan("早安，{fandom}", emoji = "☀️", part = DAWN)
    fan("早呀，{fandom}", "睡得好吗？", "☀️", DAWN)
    fan("上午好，{fandom}", "今天有精神吗？", "🌤️", MORNING)
    fan("午安，{fandom}", "午饭吃了什么？", "🍚", NOON)
    fan("下午好，{fandom}", "要看看本命吗？", "✨", AFTERNOON)
    fan("傍晚好，{fandom}", emoji = "🌇", part = DUSK)
    fan("晚上好，{fandom}", "今天想见谁？", "🌙", EVENING)
    fan("晚安，{fandom}", "做个甜甜的梦", "🌙", NIGHT)
    fan("嗨，{fandom}", emoji = "👋")
    fan("{weekday}愉快，{fandom}", emoji = "✨")
    fan("{fandom}，来啦", "谁又让你心动了？", "💗")
    fan("{fandom}，最近好吗？", emoji = "👋")
    fan("你好，{fandom}", "应援词还记得吗？", "🎤")
    fan("欢迎回来，{fandom}", occasion = AGAIN)
    fan("好久不见，{fandom}", "最近在追谁？", "👋", occasion = AWAY)
    fan("周末愉快，{fandom}", "今天有安排吗？", "✨", occasion = WEEKEND)

    fun artist(main: String, sub: String? = null, emoji: String? = null, part: DayPart? = null) {
        add(GreetingTemplate(Category.ARTIST, main, sub, emoji, part))
    }
    artist("又想{artist}了吗？", emoji = "💭")
    artist("想看看{artist}吗？", emoji = "✨")
    artist("想起{artist}了？", "是哪首歌呢？", "🎧")
    artist("说起{artist}", "最爱哪场舞台？", "🎤")
    artist("还记得吗？", "初见{artist}的那天", "💭")
    artist("今天来认人？", "从{artist}开始吧", "👋")
    artist("提到{artist}", "会想到什么颜色？", "🎨")
    artist("猜一猜", "{artist}几月生日？", "🎂")
    artist("要听首歌吗？", "选一首{artist}的？", "🎵")
    artist("晚上好", "今天也在想{artist}吗？", "🌙", EVENING)
    artist("还没睡呀", "在看{artist}的直拍？", "🥱", LATE)
    artist("早安", "梦到{artist}了吗？", "☀️", DAWN)

    fun event(occasion: Occasion, main: String, sub: String? = null, emoji: String? = null) {
        add(GreetingTemplate(Category.OCCASION, main, sub, emoji, occasion = occasion))
    }
    event(FIRST, "初次见面", "今天想认识谁？", "👋")
    event(FIRST, "你好呀", "先去哪个团看看？", "✨")
    event(TODAY, "今天第一次见", "过得还好吗？", "👋")
    event(TODAY, "嗨，{weekday}好", "今天听歌了吗？", "🎧")
    event(AGAIN, "又见面啦", "这次想找谁？", "👋")
    event(AGAIN, "回来啦", "接着逛逛？")
    event(AWAY, "好久不见", "最近过得怎么样？", "👋")
    event(AWAY, "欢迎回来", "攒了好多物料吧？", "✨")
    event(MONDAY, "周一好", "这周有什么期待？", "✨")
    event(MONDAY, "新的一周", "用哪首歌开场？", "🎵")
    event(FRIDAY, "周五快乐", "快到周末啦", "✨")
    event(FRIDAY, "周五啦", "周末打算怎么过？")
    event(SATURDAY, "周六愉快", "今天适合补舞台", "🎤")
    event(SUNDAY, "周日愉快", emoji = "✨")
    event(SUNDAY, "这周的最后一天", "最喜欢哪个瞬间？", "✨")
    event(WEEKEND, "周末好", "有空听张专辑吗？", "🎧")
    event(WEEKEND, "周末慢慢过", emoji = "☕")
    event(NEW_YEAR, "新年快乐", "今年也要开心", "🧨")
    event(NEW_YEAR, "新年第一首歌", "你选了哪首？", "🎵")
    event(CHRISTMAS_EVE, "平安夜快乐", emoji = "🎄")
    event(CHRISTMAS, "圣诞快乐", "想听哪首冬日曲？", "🎄")
    event(CHRISTMAS, "Merry & Happy", emoji = "🎄")
    event(YEAR_END, "明年见", "许好新年愿望了吗？", "✨")
    event(YEAR_END, "今年的最后一天", "年度爱曲是哪首？", "🎧")
}
