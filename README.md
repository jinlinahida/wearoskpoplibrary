# K-POP Library

完全离线的 Wear OS K-pop 信息查询库工程骨架，目标设备为 Galaxy Watch5。

## 技术结构

- Kotlin + Jetpack Compose for Wear OS Material 3
- MVVM + Repository
- Room/SQLite 本地数据库
- `assets/kpop_data.json` 作为预置数据契约与测试内容，首次创建数据库时由 Room DAO 批量导入
- SharedPreferences 持久化显示、屏幕、筛选和动画设置

数据库实体位于 `app/src/main/java/com/kpoplibrary/data`，页面与 ViewModel 位于
`app/src/main/java/com/kpoplibrary/ui`。后续正式数据包可沿用 JSON 字段生成预置
SQLite 文件，或添加 Room `Migration` 后随 APK 版本发布。

## 构建

```bash
./gradlew :app:assembleDebug
```

Debug APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。
