package com.fs.starfarer.api.impl.campaign.rulecmd;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.util.Misc.Token;
import java.util.*;
public class UPASanctuary extends BaseCommandPlugin {
    public boolean execute(String id, InteractionDialogAPI d,List<Token> params, Map<String,MemoryAPI> map){
        return upa.Sanctuary.menu(d,params.get(0).getString(map));
    }
}
