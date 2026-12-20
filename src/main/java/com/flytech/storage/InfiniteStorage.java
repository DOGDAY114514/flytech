package com.flytech.storage;

import java.util.function.Consumer;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;

import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;

import net.minecraft.network.chat.Component;

/**
 * 无限内部存储：按 AEKey 记账，容量视为 Long.MAX_VALUE。
 * 挂到 AE 网络上之后，终端能看见、能用抽出/自动抽取把它取走。
 */
public class InfiniteStorage implements MEStorage {

    private final Object2LongOpenHashMap<AEKey> contents = new Object2LongOpenHashMap<>();
    private final Consumer<InfiniteStorage> onChanged;
    private final Component description;
    private final boolean fluids, allKeys;

    public InfiniteStorage(Component description, Consumer<InfiniteStorage> onChanged) {
        this(description,onChanged,false);
    }

    public InfiniteStorage(Component description, Consumer<InfiniteStorage> onChanged,boolean fluids) {
        this(description,onChanged,fluids,false);
    }

    public InfiniteStorage(Component description, Consumer<InfiniteStorage> onChanged,boolean fluids,boolean allKeys) {
        this.allKeys=allKeys;
        this.fluids=fluids;
        this.description = description;
        this.onChanged = onChanged;
    }

    public long insertInternal(AEKey what, long amount) {
        if (what == null || amount <= 0) {
            return 0;
        }
        long cur = contents.getLong(what);
        long room = Long.MAX_VALUE - cur;
        long accepted = Math.min(amount, room);
        if (accepted > 0) {
            contents.put(what, cur + accepted);
            onChanged.accept(this);
        }
        return accepted;
    }

    public Object2LongMap<AEKey> view() {
        return contents;
    }

    @Override
    public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
        if (what==null || !(allKeys || what instanceof appeng.api.stacks.AEItemKey || fluids && what instanceof appeng.api.stacks.AEFluidKey) || amount <= 0) {
            return 0;
        }
        long cur = contents.getLong(what);
        long accepted = Math.min(amount, Long.MAX_VALUE - cur);
        if (!mode.isSimulate() && accepted > 0) {
            contents.put(what, cur + accepted);
            onChanged.accept(this);
        }
        return accepted;
    }

    @Override
    public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
        if (what == null || amount <= 0) {
            return 0;
        }
        long cur = contents.getLong(what);
        long taken = Math.min(cur, amount);
        if (!mode.isSimulate() && taken > 0) {
            long left = cur - taken;
            if (left <= 0) {
                contents.removeLong(what);
            } else {
                contents.put(what, left);
            }
            onChanged.accept(this);
        }
        return taken;
    }

    @Override
    public void getAvailableStacks(KeyCounter out) {
        for (Object2LongMap.Entry<AEKey> e : contents.object2LongEntrySet()) {
            if (e.getLongValue() > 0) {
                out.add(e.getKey(), e.getLongValue());
            }
        }
    }

    @Override
    public Component getDescription() {
        return description;
    }
}
