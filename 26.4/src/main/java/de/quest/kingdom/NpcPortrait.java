package de.quest.kingdom;

import de.quest.entity.AmbientAdventurerEntity;
import de.quest.entity.CaravanMerchantEntity;
import de.quest.entity.KingdomNpcEntity;
import de.quest.entity.PilgrimEntity;
import de.quest.entity.QuestMasterEntity;
import java.util.Locale;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

/** Uses the same skin textures as the entity renderers. */
public final class NpcPortrait {
    public static final Identifier NONE=Identifier.fromNamespaceAndPath("village-quest","none");
    public static final Identifier QUEST_MASTER=skin("quest_master");
    public static final Identifier PILGRIM=skin("pilgrim");
    private static final String[] CARAVAN_LIVERIES={"burgundy","forest","neutral","ochre","violet"};
    private NpcPortrait() {}

    public static Identifier texture(Entity npc) {
        return switch (npc) {
            case null -> NONE;
            case KingdomNpcEntity kingdom -> skin(NpcSkinCatalog.FILES.get(kingdom.skinIndex()));
            case CaravanMerchantEntity caravan -> skin(caravanSkin(caravan.isFemale(),caravan.getLiveryIndex(),
                    (caravan.isCourier()?de.quest.caravan.CaravanRole.COURIER:caravan.getCrewRole()).name()));
            case AmbientAdventurerEntity adventurer -> skin(adventurer.profile().texture());
            case QuestMasterEntity ignored -> QUEST_MASTER;
            case PilgrimEntity ignored -> PILGRIM;
            default -> NONE;
        };
    }

    public static String caravanSkin(boolean female,int livery,String role) {
        if (female) return "living_kingdoms/caravan_f_01";
        return "caravan_"+CARAVAN_LIVERIES[Math.floorMod(livery,CARAVAN_LIVERIES.length)]+"_"+role.toLowerCase(Locale.ROOT);
    }

    private static Identifier skin(String name) {
        return Identifier.fromNamespaceAndPath("village-quest","textures/entity/"+name+".png");
    }
}
