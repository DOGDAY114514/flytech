# FlyTech 母舰移动 API v1

适用于 Minecraft 1.21.1、NeoForge 21.1.265、Java 21 和 FlyTech 2.3.1。开发者可以在机器模组中注册，也可以单独制作兼容模组，无需改动 FlyTech。当前 API 只参与天空母舰核心的同维度平移，普通飞行层升降和蓝图建造不调用它。

矿物、种子和加工机器请参照同一开发包里的[工业接入接口](INDUSTRIAL_API.md)。

## 1. 接入项目

把 `flytech-1.21.1-2.3.1-ship-api.jar` 放到项目的 `libs` 目录。开发时可以在 IDE 中关联同名的 `-sources.jar`。

```groovy
dependencies {
    compileOnly files('libs/flytech-1.21.1-2.3.1-ship-api.jar')
}
```

API 类由正式模组提供。请勿把 API JAR 或源码 JAR 放入游戏的 mods 目录，也不要把它们打进自己的 JAR。测试游戏需安装完整 FlyTech、AE2 和 GuideME。独立兼容模组可在 `META-INF/neoforge.mods.toml` 中声明依赖，把 `your_mod` 改成自己的模组 ID。

```toml
[[dependencies.your_mod]]
modId = "flytech"
type = "required"
versionRange = "[1.2.0,2)"
ordering = "AFTER"
side = "BOTH"
```

如果已有机器模组需要保持 FlyTech 可选，将 type 设为 optional。把所有引用 FlyTech API 的代码放到独立兼容类，在 `ModList.get().isLoaded("flytech")` 成立时才加载该类并注册监听器。

## 2. 普通机器

在模组构造器里执行 `modBus.addListener(this::registerCapabilities)`，然后增加方法。这里的 `MY_MACHINE` 是你自己的方块实体类型注册项。

```java
import com.flytech.api.ship.ShipMovement;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

private void registerCapabilities(RegisterCapabilitiesEvent event) {
    ShipMovement.register(event, MY_MACHINE.get());
}
```

简单注册适合只依赖方块状态和自身 NBT、移动后能安全重建的机器。FlyTech 保存完整方块实体数据和组件，并更新方块实体坐标。库存、流体、能量、进度等需要机器本身正确实现存档读取与写入。先在测试世界验证拆除时不会额外掉落物品，也不会在旧坐标留下重复任务或网络节点。

## 3. 带链接或多方块的机器

```java
import com.flytech.api.ship.*;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

private void registerCapabilities(RegisterCapabilitiesEvent event) {
    ShipMovement.register(event, MY_MACHINE.get(), new ShipAdapter() {
        @Override public Optional<Component> check(ShipMove move, BlockEntity source) {
            if (!move.contains(move.from().below())) {
                return Optional.of(Component.literal("请完整框选机器底座"));
            }
            return Optional.empty();
        }

        @Override public void prepare(ShipMove move, CompoundTag destination) {
            if (destination.contains("target", 4)) {
                BlockPos target = BlockPos.of(destination.getLong("target"));
                destination.putLong("target", move.remap(target).asLong());
            }
        }

        @Override public void restored(ShipMove move, BlockEntity machine, boolean rollback) {
            // 此时可在 machine 上重新查找邻接节点、重建多方块缓存。
        }
    });
}
```

| 调用 | 时机 | 开发者应做的事 |
| --- | --- | --- |
| `check` | 预检和最终确认各检查一次，扣能之前 | 只读检查机器权限、运行状态、结构完整性。返回非空原因可拒绝整船移动 |
| `prepare` | 确认并扣能后，拆除任何方块之前 | 修改落地 NBT 副本中的内部坐标。保留物品、组件和所有者，勿修改 id、x、y、z |
| `restored` | 整船方块和数据全部载入后 | 接收新方块实体实例。正常落地时 rollback 为 false，回滚时为 true。重建本地连接，确保重复执行安全 |

`ShipMove` 提供 `level()`、`pilot()`、`fleet()`、`from()`、`to()`、`delta()`、`min()`、`max()`、`preview()`。选区含两端，`contains(pos)` 也包含选区内的空气。应额外检查多方块部件的类型与完整性。`remap(pos)` 仅平移选区内的同维度坐标，跨维度链接需自行判断。回滚时 `from()`、`to()` 仍指原计划的起点和终点，以 `machine.getBlockPos()` 读取实际位置。

所有回调在服务器主线程同步执行。适配器必须无状态，避免保留旧机器引用、加载新区块、执行网络请求或转移物品。旧节点应在机器正常的移除生命周期中清理。需要按具体实例提供能力时，可使用 NeoForge 的 `event.registerBlockEntity(ShipMovement.ADAPTER, type, (machine, unused) -> adapter)`。同一类型只安排一个提供方，使用 NeoForge 的首个非空能力。

## 4. 安全与限制

- 保护方块、领地、世界边界、未加载区块、船员授权、落点碰撞和数量限制始终生效。默认拒绝未适配的方块实体。只有明确注册的机器和内置兼容设备能随船移动。
- 预检拒绝不扣移动能量。准备副本失败时船体保持原状。落地或重连抛出运行时异常时，FlyTech 尝试用保留的原始 NBT 整船回滚。扣除的移动能量不退还。回滚时某台机器重连失败会记录日志并继续处理其余机器。
- 无法自动撤销第三方自行产生的掉落、外部数据库操作、异步任务或整服断电的影响。涉及这些行为的机器应在 `check` 中拒绝不安全的状态。
- `config/flytech-common.toml` 中的 `[mothership]` 下可设置 `maxBlocks = 4096`，取值范围为 1 至 32768。调整后重启服务端。选区单边最多 64，体积最多 32768 格，位移最多 32 格。大船在单个服务器刻内移动，建议逐步增加并先在存档副本上验证。

## 5. 示例和验证

示例工程位于 `examples/ship-addon`。完整工程用 `gradlew shipApiJar shipApiSourcesJar` 生成 API，再用 `gradlew -p examples/ship-addon build` 单独编译示例。独立示例压缩包已经带有编译依赖和 Gradle Wrapper，解压后直接执行 `gradlew build`。

把 `ship-addon-1.0.0.jar` 与完整 FlyTech 和依赖装入客户端及服务器。使用 `/give @s ship_example:relay` 获得示例中继器。将它放在船内方块上，空手右击记下底座坐标和计数。只框选中继器或给它红石信号时预检应拒绝移动。把底座框入并解除信号，移动后再次右击，底座坐标应随船平移，计数继续累加。
