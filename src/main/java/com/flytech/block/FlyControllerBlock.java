package com.flytech.block;

import appeng.block.networking.ControllerBlock;

/**
 * 飞行控制器：AE2 控制器的"飞天科技版本"。
 *
 * <p>外观、放置判定、连接判定完全复用 AE2 控制器（{@link ControllerBlock}），频道也由 AE2 自己按
 * 每个连接面 32 计算，六面共 192。它和原版控制器唯一的区别是方块 ID 与方块实体类型：
 *
 * <ul>
 *   <li>{@code FlyerRegistry} 只把这种控制器认作"飞行器锚点 / 可被带飞"，原版控制器继续走原版逻辑；</li>
 *   <li>控制器校验的 mixin 只对"全部由本方块组成且全部被托管"的网格放行，所以别的附属的控制器
 *       不会被放宽，兼容风险被限制在飞天科技自己的方块上。</li>
 * </ul>
 */
public class FlyControllerBlock extends ControllerBlock {
}
