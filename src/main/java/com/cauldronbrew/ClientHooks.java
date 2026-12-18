package com.cauldronbrew;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Client only: takes in the server's update and redraws cauldrons whose colour changed. */
public final class ClientHooks {
    public static void receive(LitPayload payload) {
        Map<Long, Integer> before = new HashMap<>(ClientLit.COLORS);
        ClientLit.POSITIONS.clear();
        ClientLit.POSITIONS.addAll(payload.positions());
        ClientLit.LOOKS.clear();
        for (int i = 0; i < payload.positions().size() && i < payload.looks().size(); i++) {
            ClientLit.LOOKS.put(payload.positions().get(i), payload.looks().get(i));
        }
        ClientLit.COLORS.clear();
        for (int i = 0; i < payload.colorPos().size() && i < payload.colors().size(); i++) {
            ClientLit.COLORS.put(payload.colorPos().get(i), payload.colors().get(i));
        }

        Set<Long> changed = new HashSet<>();
        before.forEach((pos, color) -> {
            if (!Objects.equals(color, ClientLit.COLORS.get(pos))) {
                changed.add(pos);
            }
        });
        ClientLit.COLORS.forEach((pos, color) -> {
            if (!Objects.equals(color, before.get(pos))) {
                changed.add(pos);
            }
        });
        for (long key : changed) {
            BlockPos pos = BlockPos.of(key);
            Minecraft.getInstance().levelRenderer.setBlocksDirty(pos.getX(), pos.getY(), pos.getZ(),
                    pos.getX(), pos.getY(), pos.getZ());
        }
    }
}
