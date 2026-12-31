# Qingyou

从 [Releases](../../releases/latest) 下载 Qingyou.apk。自行编译时，请先将同一版本的 model.int8.onnx 放入 app/src/main/assets/sense/ 目录，再运行 gradlew assembleDebug。

此源码包不含设备测试、录音及本地签名脚本。


Android 9 及以上，目标 Android 15。Kotlin、Compose 和 SQLite。包名 cn.qingyou.ledger.classic，支持从 1.0+、1.0.2 至 1.0.6（内部版本 6 至 10）覆盖安装。原版 1.0 的包名为 cn.qingyou.ledger，两个应用的数据和系统授权相互独立。使用说明见 [一加 Ace 3 使用说明](release/一加Ace3使用说明.md)。

首页大字显示本月支出，下方是当月收入和结余。记一笔用分类区的加号新增分类，长按已有分类可改名、删除。点击支出或收入排行的分类可查看本期逐笔明细。资产页点账户可查看全部或某月的收支。

## 构建与验证

使用 JDK 21、Android SDK 35、build-tools 35.0.0，设置 ANDROID_HOME 指向 SDK。建议在纯英文路径解压项目。首次构建时 Gradle 需要联网下载构建依赖，运行应用不需要联网。中文语音模型已放在 app/src/main/assets/sense，运行库在 app/libs。使用原 Windows 用户的 release.ps1 会调用该账户的签名材料，源码包不含密钥。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
.\gradlew.bat :app:assembleRelease
.\release.ps1 -SkipBuild
```

在专用空白模拟器中安装调试版和测试包，运行 cn.qingyou.ledger.classic.debug.test/androidx.test.runner.AndroidJUnitRunner。集成测试写入模拟数据。同一模拟器连续运行需要使用独立测试数据目录或全新调试安装，避免上轮 2 分钟内同额付款触发去重。不可清空用户账本。PhotoTest 和 PhotoFlowTest 覆盖转账、退款、收支冲突、整张小票、混合账单列表、长截图分段、微信消息多卡片、内存拍照与批量保存失败回滚。BillSwipeTest 覆盖按日筛选、按月合计、空日期、点按收起和同额账单的删除。验证结果见开发进度.md。

## 代码位置

- Home.kt 的 Hero 使用 Ui.bills，仅统计当前账本所选月份的已入账交易。结余为收入减支出。期初余额和其他月份的流水不影响当月结余。BillSwipeTest 验证首页切换月份和隐藏金额，MonthSummaryTest 验证账户按月筛选与累计余额。
- Stats.kt 和 CategoryDetail.kt 负责收支排行和分类明细。AccountDetail.kt 负责账户明细、时段和收支筛选。账户余额行与首页账单共用 SwipeDeleteRow，左滑后点删除并确认。点进明细后在右上角编辑账户名和当前余额。LedgerDb.saveItem 在同一事务中核对余额、反算期初余额、更新关联账单。自动识别到已删除账户时转入待确认。
- Editor.kt 与 MerchantRules.kt 用 CategoryPages.kt 在分类区内翻页。记账每页最多 11 个分类和一个新增按钮。商家分类选择保留两列，按屏幕高度和字号调整行数。
- CustomItems.kt 提供恢复和彻底删除。SQLite 版本保持 3，custom_items.hidden 为 1 时可恢复，为 2 时仅记录不再显示的内置项目原名。彻底删除自定义项会移除对应行。LedgerDb.purgeItem 在事务内校验项目仍处于已删除状态，再清理分类预算和本地分类记忆或账户期初余额。相关账单保留，分类改为「其他」，历史账户名以 U+001F 前缀隔离，界面及 CSV 标记为已删除。旧版 JSON 仍可导入。

- LedgerCalendar.kt 和 Home.kt 负责日期入口、账单日标记与当天流水。Ui.day 是当前所选日期，Ui.month 由日期推导，收支卡片与预算按月统计。
- Home.kt、BillSwipe.kt 和 MainActivity.kt 管理明细页账单行左滑。单次点按按钮外部只收起，删除确认与编辑页共用 Editor.kt 中的 DeleteBillDialog。
- MainActivity.kt、Editor.kt、EntryTools.kt 管理首页录音、草稿、系统选图和拍照入口。ReceiptCamera.kt 使用 CameraX 的内存回调，首次拍摄时请求 CAMERA 权限，禁用相机预览截屏。
- LocalInputs.kt 使用 AudioRecord、离线 SenseVoiceSmall、内置中文 ML Kit。相机拍照增加倾斜及对比度校正，复识结果在 PhotoParser.compare 中交叉核对。SmartParser.kt 解析语音内容。
- PhotoParser.kt 负责单张小票、交易详情或账单列表的金额、收支、日期和分类。PhotoReview.kt 在 Entry.batch 上逐笔核对、勾选和移除，重新计算重复提醒与合计。LedgerDb.savePictures 在单个事务中保存勾选项。
- PaymentParser.kt 与 Capture.kt 在原版识别基础上适配商家扫码结果。支付应用可能不提供可读金额，不能保证完全捕获。
- LedgerDb.kt 和 Dialogs.kt 在账本改名时同步更新账单、预算、期初余额、自定义项目和分类记忆。预算按账本、月份和分类清除，期初余额按账本和账户清除。
- MerchantRules.kt 管理商家分类记忆。按账本、商家和收支方向修改分类或删除，批量清空仅限当前账本。旧版通用记忆单独列出。
- androidTest/assets/lunch.wav 和 voice 目录是本机合成的普通话测试句，仅用于自动测试，不进正式 APK。
- release/第三方说明.md 列出新增依赖及语音模型来源。
