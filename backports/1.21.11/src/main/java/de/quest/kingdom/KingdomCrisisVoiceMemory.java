package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import java.util.UUID;

/** Delivery pacing for the current case only; never another source of crisis progress. */
final class KingdomCrisisVoiceMemory {
    private static final String KEY="kingdoms.crisis.heard_ending";
    static int heard(PlayerQuestData data,UUID caseId) {
        String[] parts=data.getTradeRouteString(KEY).split("/");
        if(parts.length!=2 || !parts[0].equals(caseId.toString())) return 0;
        try { int mask=Integer.parseInt(parts[1]); return mask>=0 && mask<=63?mask:0; }
        catch(NumberFormatException invalid) { return 0; }
    }
    static void delivered(PlayerQuestData data,UUID caseId,int role) {
        if(role>0 && role<=32 && Integer.bitCount(role)==1) data.setTradeRouteString(KEY,caseId+"/"+(heard(data,caseId)|role));
    }
}
