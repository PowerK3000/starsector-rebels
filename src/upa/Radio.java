package upa;

import com.fs.starfarer.api.GameState;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.awt.Color;
import java.util.*;
import static upa.Rebels.*;

/**
 * A local broadcast when the player flies into a system with a war: the government or the rebels, each making the best
 * of how it is going. Atmosphere only, so it reports nothing that happened and never throws into the campaign loop.
 * Nothing here is saved but a sector memory key that expires.
 */
final class Radio {
    static final String FILE="data/config/radio.json",REST="$upa_radio_";
    static final float REST_DAYS=30,EVEN=50;
    static final List<String> KEYS=List.of("gov_ahead","gov_behind","reb_ahead","reb_behind");

    private static Map<String,List<String>> lines=Map.of();
    private static final Map<String,Integer> last=new HashMap<>();
    private static final Random roll=new Random();
    // A different Sector object means a game was just started or loaded; where the fleet already is stays quiet.
    private static SectorAPI heard;
    private static LocationAPI at;
    private static boolean broken;
    private Radio(){}

    /** A missing or broken file means silence and one warning. */
    static void load(){
        try{
            Map<String,List<String>> read=Talk.read(Global.getSettings().loadJSON(FILE,"upa_rebels"));
            for(String key:KEYS)if(read.get(key)==null||read.get(key).isEmpty())throw new IllegalStateException(FILE+" has no lines for "+key);
            lines=read;
        }catch(Exception ex){
            lines=Map.of();
            Global.getLogger(Radio.class).warn("Rebels: radio is off, could not read "+FILE,ex);
        }
    }

    /** Which lines a side reads at this Control (0 government, 100 opposition). */
    static String key(boolean rebels,float control){
        return rebels?(control>=EVEN?"reb_ahead":"reb_behind"):(control>=EVEN?"gov_behind":"gov_ahead");
    }

    /** Every campaign frame: speaks once on arrival, then does nothing until the fleet changes location. */
    static void advance(){
        if(broken)return;
        try{listen();}
        catch(RuntimeException ex){
            broken=true;
            Global.getLogger(Radio.class).warn("Rebels: radio is off after an error",ex);
        }
    }
    private static void listen(){
        SectorAPI s=sector();
        if(Global.getCurrentState()!=GameState.CAMPAIGN||s.getPlayerFleet()==null)return;
        LocationAPI now=s.getPlayerFleet().getContainingLocation();
        if(s!=heard){heard=s;at=now;last.clear();return;}
        // A dialog holds the broadcast back rather than dropping it.
        if(now==at||s.getCampaignUI().isShowingDialog()||s.getCampaignUI().isShowingMenu())return;
        at=now;
        if(now instanceof StarSystemAPI system)arrive(system);
    }
    private static void arrive(StarSystemAPI system){
        if(lines.isEmpty()||p==null||!p.on("radio")||data()==null||data().turn<=p.n("grace"))return;
        var memory=sector().getMemoryWithoutUpdate();
        String rest=REST+system.getId();
        if(memory.getBoolean(rest))return;
        MarketAPI m=loudest(system);
        if(m==null)return;
        boolean rebels=roll.nextBoolean();
        String key=key(rebels,data().worlds.get(m.getId()).control);
        List<String> pool=lines.get(key);
        int pick=Talk.pick(pool.size(),last.getOrDefault(key,-1),roll);
        last.put(key,pick);
        String line=Talk.fill(pool.get(pick),Map.of("planet",m.getName(),"gov",m.getFaction().getPersonNamePrefix()));
        Color color=rebels?sector().getFaction(Uprising.RESISTANCE).getBaseUIColor():m.getFaction().getBaseUIColor();
        sector().getCampaignUI().addMessage((rebels?"Rebel radio, ":"Government radio, ")+m.getName()+": "+line,color);
        memory.set(rest,true,REST_DAYS);
    }
    /** The largest world at war in the system is the one with a transmitter worth hearing. Null when at peace. */
    private static MarketAPI loudest(StarSystemAPI system){
        MarketAPI best=null;
        for(MarketAPI m:sector().getEconomy().getMarkets(system)){
            Politics v=data().worlds.get(m.getId());
            if(v==null||!v.war||m.isHidden()||!v.owner.equals(m.getFactionId()))continue;
            if(best==null||m.getSize()>best.getSize()||m.getSize()==best.getSize()&&m.getId().compareTo(best.getId())<0)best=m;
        }
        return best;
    }
}
