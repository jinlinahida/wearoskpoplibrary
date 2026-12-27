# 离线专辑目录

## 收录范围

发行数据于 2026-12-25 并入预置资料 v30，发行目录核对至 2026-12-24。v31 调整部分艺人活动名，发行范围不变。257 个团体和 1,629 个艺人档案都有可浏览的发行记录，其中 261 个艺人档案有直接署名的个人发行。不同团体下的同一位艺人可能有多个档案。

| 发行类型 | 数量 |
|---|---:|
| 专辑 | 1,599 |
| EP | 1,792 |
| 单曲 | 5,166 |
| 合计 | 8,557 |

37,075 条曲目按发行内的位置计数。一首歌出现在不同版本、精选集或现场专辑时会分别列出。同一发行关联多个资料页时只存一份曲目和封面。

目录优先依据发行名中的 Single、EP、Mini Album 等标记分类。缺少明确标记时参考曲目数量，两首及以内通常归入单曲。这种分类便于在手表上筛选，与唱片公司的实体版分类可能有差异。

这份目录覆盖已核对的发行。地区上架差异、下架条目、其他发行名和部分合作署名可能造成缺漏。某个地区的数字发行日期也可能与当地实体版不同。

## 浏览和归属

- 在资料页左右滑动专辑卡，点卡片查看曲目。点「全部专辑」进入目录，存在多种类型时可筛选专辑与 EP、单曲。
- 艺人页先列个人发行，再列所属团体发行并标明团名。两部分都先展示专辑与 EP，再展示单曲。各类中普通版本排在混音版前，同类按发行日期倒序。团体专辑的署名不等于每名成员都参与了整张录音。
- 有明确离团或离世日期的成员，只展示截至该日期的团体发行。个人作品按直接署名读取。
- 旧库中的名称若未匹配到专辑或曲目，在目录中点「其他」即可查看。别名、翻译名可能与已收录的曲目指向同一首歌。
- 曲目一行一首。长标题在开启动画时横向滚动，关闭动画后可手动滑动。只有一张发行且没有额外歌名时可直接点开。

内置资料随应用升级，保留仍能匹配的收藏。已经导入过自定义库的手表会继续使用原资料。手动导入整库 JSON 会替换原有资料，导入前可在「设置」的「数据库管理」中导出备份。

## 数据来源和校对

主要来源为 [Apple 公开目录](https://developer.apple.com/library/archive/documentation/AudioVideo/Conceptual/iTuneSearchAPI/)和 Apple Music 的公开专辑详情。使用发行编号关联发行名称、日期、曲序和封面缩略图。例如 [FOCUS](https://music.apple.com/us/album/1841828519) 和 [Lemon Tang](https://music.apple.com/us/album/6779521284)。部分地区版通过相同发行编号核对其他地区的曲目表。只录入歌曲条目，不把视频或电子册计为歌曲。

以下补充条目来自 Melon 的公开专辑详情，应用中的 ID 为 10,000,000,000 加 Melon 专辑编号，便于与 Apple 编号区分。

| 团体 | Melon 专辑编号 |
|---|---|
| GLAM | [2137189](https://www.melon.com/album/detail.htm?albumId=2137189)、[2171187](https://www.melon.com/album/detail.htm?albumId=2171187)、[2177657](https://www.melon.com/album/detail.htm?albumId=2177657)、[2230515](https://www.melon.com/album/detail.htm?albumId=2230515) |
| HashTag | [10274232](https://www.melon.com/album/detail.htm?albumId=10274232)、[10334200](https://www.melon.com/album/detail.htm?albumId=10334200) |
| Chocolat | [2077386](https://www.melon.com/album/detail.htm?albumId=2077386) |
| GOLDEN GIRLS | [11407098](https://www.melon.com/album/detail.htm?albumId=11407098)、[11398169](https://www.melon.com/album/detail.htm?albumId=11398169)、[11385337](https://www.melon.com/album/detail.htm?albumId=11385337) |

核对同名艺人时参考团名、发行厂牌、活动时期和曲目。相同歌单的重复上架版本会合并，有独立曲目的版本保留。组合的合作发行和按年份署名的 NCT 专辑按实际归属关联。封面版权归各权利人所有。安装包不包含音频、歌词或播放功能。

## 更新和验证

专辑和归属字段见 [数据库结构](../DB_STRUCTURE.md#55-录入专辑和曲目)。维护 JSON 时保留原 ID，按碟号、曲号写入标题。不要用逗号拆分曲名。提高资料版本号并更新日期后再构建。

内置封面位于 `app/src/main/assets/images/albums.zip`。索引 `albums.tsv` 使用制表符分隔，依次为专辑 ID、字节偏移、字节数、主题色 RGB 和专辑名。封面按 ID 和专辑名同时匹配，自定义库中没有匹配图片的条目使用文字卡片。导出 JSON 时不复制图片。

需要增补封面时，在仓库根目录执行以下命令。打包工具依赖 Python 和 Pillow 12.1 或以上版本。

```bash
python3 -m zipfile -e app/src/main/assets/images/albums.zip build/album-covers
# 在 build/album-covers 下放入以专辑 ID 命名、长边为 128 像素的 .webp 或 .jpeg 文件
python3 tools/pack_album_covers.py build/album-covers
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

工具核对缩略图和像素，从每张封面提取主题色，再生成可随机读取的 ZIP 和索引。缺图或图片损坏时会停止打包，保留上一次图库。手表端直接读取所需的图片，最多缓存 24 张缩略图。图库随应用安装，无需网络权限。
