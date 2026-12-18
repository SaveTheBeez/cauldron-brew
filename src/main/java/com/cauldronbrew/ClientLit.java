package com.cauldronbrew;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** The client's copy of the lit cauldrons and their liquid colours (RGB). */
public final class ClientLit {
    public static final Set<Long> POSITIONS = new HashSet<>();
    public static final Map<Long, Integer> COLORS = new HashMap<>();
    /** How each lit cauldron looks (see CauldronHeat.look), for ClientParticles. */
    public static final Map<Long, Integer> LOOKS = new HashMap<>();
}
