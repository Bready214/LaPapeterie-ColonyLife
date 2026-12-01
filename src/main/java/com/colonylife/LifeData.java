package com.colonylife;

import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Sauvegarde (dans le monde) de l'esprit de chaque citoyen. Cle = "idColonie:idCitoyen". */
public class LifeData extends SavedData {
    private final Map<String, NpcMind> minds = new HashMap<>();
    /** joueur -> cle du citoyen avec qui il est marie */
    public final Map<UUID, String> playerSpouse = new HashMap<>();

    public static LifeData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(LifeData::load, LifeData::new, "colonylife");
    }

    public static String key(ICitizenData d) { return d.getColony().getID() + ":" + d.getId(); }

    public NpcMind mind(ICitizenData d) {
        return minds.computeIfAbsent(key(d), k -> {
            NpcMind m = new NpcMind();
            m.seed = d.getColony().getID() * 7919L + d.getId();
            m.persona = Persona.generate(m.seed, d.getName(), d.isFemale(), Brain.jobName(d), d.isChild());
            setDirty();
            return m;
        });
    }

    public Map<String, NpcMind> all() { return minds; }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag all = new CompoundTag();
        minds.forEach((k, v) -> all.put(k, v.save()));
        tag.put("minds", all);
        CompoundTag sp = new CompoundTag();
        playerSpouse.forEach((k, v) -> sp.putString(k.toString(), v));
        tag.put("spouses", sp);
        return tag;
    }

    public static LifeData load(CompoundTag tag) {
        LifeData d = new LifeData();
        CompoundTag all = tag.getCompound("minds");
        for (String k : all.getAllKeys()) d.minds.put(k, NpcMind.load(all.getCompound(k)));
        CompoundTag sp = tag.getCompound("spouses");
        for (String k : sp.getAllKeys()) d.playerSpouse.put(UUID.fromString(k), sp.getString(k));
        return d;
    }
}
