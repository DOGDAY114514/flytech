# FlyTech 2.3 工业接入接口

在 Java 21、Minecraft 1.21.1、NeoForge 21.1.265 下使用。与母舰移动 API 共用 `flytech-1.21.1-2.3.1-ship-api.jar` 编译依赖。运行时使用完整 FlyTech 模组，不要在自己的 JAR 中打包这些接口类。

在公共初始化阶段、首次加载服务器配方之前注册。可在 `FMLCommonSetupEvent` 中用 `event.enqueueWork` 调用下面的方法。将 `example` 换成自己的命名空间。

```java
import com.flytech.api.industry.IndustrialAPI;
import net.minecraft.resources.ResourceLocation;

static void registerIndustry() {
    IndustrialAPI.mineral(ResourceLocation.parse("example:raw_iridium"));
    IndustrialAPI.crop(ResourceLocation.parse("example:flax_seeds"),
                       ResourceLocation.parse("example:flax"));
    IndustrialAPI.machine(ResourceLocation.parse("example:crusher"),
                          ResourceLocation.parse("example:crushing"));
}
```

- `mineral` 把物品加入资源设备的可下单矿物集合。通用矿石、粗矿、锭与宝石标签可以自动识别。
- `crop` 声明种子与产品的对应关系。需要能种植的方块物品和受支持的作物生长方式。农场使用实际掉落，注册不会直接生成产物。
- `machine` 将配方类型或序列化器 ID 映射到代表机器的方块 ID。机器应当有同 ID 物品。配方需能经游戏的配方编码器读出确定的物品或流体输入输出，最多 9 个输入、3 个输出。无法可靠解码的特殊条件、随机产出和专有能量需要单独实现适配。每种配方类型保留最后一条注册，数据包映射优先。

也可在数据包 `data/example/flytech/factories/crusher.json` 里定义映射。重新加载数据后，检查服务端日志的 `Carrier factories` 和 `unsupported`，再放置实体机器，核对 ME 终端与一次实际下单的原料和产物数量。

```json
{"block":"example:crusher","types":["example:crushing"]}
```
