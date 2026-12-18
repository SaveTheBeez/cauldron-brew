package com.cauldronbrew;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Filling bottles (glass and splash) from a brew, dipping arrows in it, and emptying a brewing cauldron with a bucket.
 * A brew made lingering with dragon's breath fills any bottle with lingering potion.
 */
public final class Bottling {
    /** Arrows tipped per bottle's worth of brew. */
    public static final int ARROWS_PER_LEVEL = 4;

    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ServerPlayer player)
                || player.isSpectator() || !player.mayBuild()) {
            return;
        }
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!BrewingCauldronBlock.hasWater(state)) {
            return;
        }
        LitCauldrons data = LitCauldrons.get(level);
        ItemStack held = event.getItemStack();
        boolean splashBottle = held.is(ModItems.EMPTY_SPLASH_BOTTLE.get());
        boolean ownBottle = splashBottle;
        Brew brew = data.brews.get(pos.asLong());
        if (brew == null) {
            if (!ownBottle) {
                return; // Plain water behaves as usual.
            }
            brew = new Brew(); // Our bottles can also take plain water.
        }

        if (held.is(Items.BUCKET) && brew.isPlainWater() && state.getValue(BrewingCauldronBlock.LEVEL) == 3) {
            data.brews.remove(pos.asLong()); // Still plain water: the block hands it back as a water bucket.
            data.setDirty();
            return;
        }
        if (held.is(Items.BUCKET)) {
            level.setBlockAndUpdate(pos, state.setValue(BrewingCauldronBlock.LEVEL, 0));
            data.brews.remove(pos.asLong());
            data.setDirty();
            level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
            BrewingCauldronBlock.breakIfWorn(level, pos);
        } else if (held.is(Items.GLASS_BOTTLE) || ownBottle) {
            ItemStack result = null;
            if (brew.murky) {
                // A ruined brew can still be bottled: a foul brew, in whichever bottle was used.
                net.minecraft.world.item.Item kind = splashBottle ? Items.SPLASH_POTION : Items.POTION;
                result = PotionContents.createItemStack(kind, ModPotions.FOUL_BREW);
            } else if (brew.phase == Brew.Phase.ADDING) {
                tell(player, Component.translatable("message.cauldronbrew.add_more", brew.needed() - brew.pendingCount));
            } else if (brew.phase == Brew.Phase.STIR) {
                tell(player, Component.translatable("message.cauldronbrew.stir_first"));
            } else if (brew.phase == Brew.Phase.SETTLE) {
                tell(player, Component.translatable("message.cauldronbrew.wait"));
            } else if (brew.potion.is(Items.LINGERING_POTION)) {
                result = brew.potion.copy(); // Dragon's breath went in: any bottle comes out lingering.
            } else if (splashBottle) {
                result = convert(brew.potion, Items.SPLASH_POTION, true);
            } else if (brew.potion.is(Items.POTION)) {
                result = brew.potion.copy();
            } else {
                tell(player, Component.translatable("message.cauldronbrew.needs_splash"));
            }
            if (result == null) {
                finish(event, player);
                return;
            }
            if (!brew.murky && !brew.isPlainWater()) {
                result = Moon.touch(result, brew); // Longer under a full moon, shorter under a new one.
            }
            player.setItemInHand(event.getHand(), ItemUtils.createFilledResult(held, player, result));
            level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
            wearOnce(level, pos, data, brew);
            BrewingCauldronBlock.lowerLevel(level, pos);
            if (!BrewingCauldronBlock.hasWater(level.getBlockState(pos)) && data.brews.remove(pos.asLong()) != null) {
                data.setDirty();
            }
            if (!brew.murky && !brew.isPlainWater()) {
                Advance.grant(player, "first_potion");
                if (!result.is(Items.POTION)) {
                    Advance.grant(player, "throwable");
                }
            }
        } else if (held.is(Items.ARROW)) {
            if (!dip(level, pos, player, event, data, brew, held)) {
                return;
            }
        } else if (held.is(Items.POTION) || held.is(Items.WATER_BUCKET)) {
            if (data.brews.get(pos.asLong()) == null) {
                return;
            }
            tell(player, Component.translatable("message.cauldronbrew.no_water"));
        } else {
            return;
        }

        finish(event, player);
    }

    /**
     * The brew as another kind of bottle: drinkable becomes splash or lingering, splash becomes lingering.
     * Null when it can't go that way (a lingering potion can't be made a splash one).
     */
    private static ItemStack convert(ItemStack potion, net.minecraft.world.item.Item kind, boolean splash) {
        if (potion.is(kind)) {
            return potion.copy();
        }
        boolean fromPotion = potion.is(Items.POTION);
        boolean fromSplash = potion.is(Items.SPLASH_POTION);
        if (fromPotion || (fromSplash && !splash)) {
            ItemStack made = new ItemStack(kind);
            made.set(DataComponents.POTION_CONTENTS, potion.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY));
            return made;
        }
        return null;
    }

    /** The first use of a finished brew (a bottle or a dip of arrows) wears the cauldron; a ruined one doesn't. */
    private static void wearOnce(ServerLevel level, BlockPos pos, LitCauldrons data, Brew brew) {
        if (!brew.murky && !brew.isPlainWater() && !brew.worn && data.brews.containsKey(pos.asLong())) {
            brew.worn = true;
            data.setDirty();
            BrewingCauldronBlock.wear(level, pos);
        }
    }

    /**
     * Arrows dipped in a finished brew become tipped arrows of it: up to 4 at a time, and every 4 take one bottle's worth
     * (12 from a full cauldron). Only potions with an effect make tipped arrows, as in vanilla. False to leave the click alone.
     */
    private static boolean dip(ServerLevel level, BlockPos pos, ServerPlayer player, PlayerInteractEvent.RightClickBlock event,
                               LitCauldrons data, Brew brew, ItemStack held) {
        if (!data.brews.containsKey(pos.asLong()) || brew.isPlainWater()) {
            return false; // Plain water: nothing to tip them with.
        }
        if (brew.murky) {
            tell(player, Component.translatable("message.cauldronbrew.arrows_murky"));
            return true;
        }
        if (brew.inStep()) {
            tell(player, Component.translatable("message.cauldronbrew.finish_step"));
            return true;
        }
        PotionContents contents = brew.potion.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        if (!contents.hasEffects()) {
            tell(player, Component.translatable("message.cauldronbrew.arrows_no_effect"));
            return true;
        }
        int count = Math.min(held.getCount(), ARROWS_PER_LEVEL - brew.arrowsDipped);
        ItemStack tipped = new ItemStack(Items.TIPPED_ARROW, count);
        tipped.set(DataComponents.POTION_CONTENTS, contents);
        tipped = Moon.touch(tipped, brew);
        if (!player.getAbilities().instabuild) {
            held.shrink(count);
        }
        if (!player.getInventory().add(tipped)) {
            player.drop(tipped, false);
        }
        level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 0.7F, 1.4F);
        wearOnce(level, pos, data, brew);
        brew.arrowsDipped += count;
        data.setDirty();
        if (brew.arrowsDipped >= ARROWS_PER_LEVEL) {
            brew.arrowsDipped = 0;
            BrewingCauldronBlock.lowerLevel(level, pos);
            if (!BrewingCauldronBlock.hasWater(level.getBlockState(pos)) && data.brews.remove(pos.asLong()) != null) {
                data.setDirty();
            }
        }
        return true;
    }

    private static void finish(PlayerInteractEvent.RightClickBlock event, ServerPlayer player) {
        player.swing(event.getHand(), true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        player.inventoryMenu.sendAllDataToRemote(); // Undo anything the client guessed.
    }

    private static void tell(ServerPlayer player, Component message) {
        player.displayClientMessage(message, true);
    }
}
