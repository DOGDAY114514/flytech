# 母舰示例中继器

用 Java 21 和 Gradle 构建。独立包解压后运行 `gradlew build`，产物在 `build/libs/ship-addon-1.0.0.jar`。在 FlyTech 源码仓库中可先从根目录运行 `gradlew shipApiJar`，再运行 `gradlew -p examples/ship-addon build`。

完整运行环境需要 Minecraft 1.21.1、NeoForge 21.1.265、FlyTech 2.3.1、AE2 19.2.20、GuideME 21.1.22。`libs` 中的 API 文件只供编译使用，勿放入 mods。

使用 `/give @s ship_example:relay` 取得中继器，放在船内方块上，空手右击查看底座坐标和计数。框选时需要包含底座，红石信号会阻止起飞。移动成功后再次右击，检查底座坐标变化和计数延续。

实现位置为 `src/main/java/example/ship/ShipExample.java`。仓库中的 `src/qa` 只用于故障回滚测试，不会进入普通构建。
