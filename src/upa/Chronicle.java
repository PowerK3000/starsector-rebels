package upa;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static upa.Rebels.*;

/**
 * The war record: one Intel entry listing every war this campaign has seen. Names are kept as text at the time, so the
 * record still reads after a faction is renamed or a world is gone. A save from before the record starts with it empty.
 * This class is saved by the game, so its name and Entry's fields are permanent.
 */
public class Chronicle extends BaseIntelPlugin {
    static final class Entry {
        String market,world,ruler,backer,began,ended,result;
        int months,damage;
        boolean open=true,led,cell;
    }

    private static List<Entry> entries(){
        State s=data();
        if(s.chronicle==null)s.chronicle=new ArrayList<>();
        return s.chronicle;
    }

    // ---- Engine-free, so trials drive it directly ----
    /** The war still being recorded on this world, or null. */
    static Entry running(List<Entry> all,String market){
        for(Entry e:all)if(e.open&&e.market.equals(market))return e;
        return null;
    }
    /** A war has one entry: a second start on the same world while one is open is ignored. */
    static void open(List<Entry> all,String market,String world,String ruler,String backer,String date){
        if(market==null||running(all,market)!=null)return;
        Entry e=new Entry();
        e.market=market;e.world=world;e.ruler=ruler;e.backer=backer;e.began=date;
        all.add(e);
    }
    static Entry close(List<Entry> all,String market,String result,String date,int months,int damage,boolean led,boolean cell){
        Entry e=running(all,market);
        if(e==null)return null;
        e.open=false;e.result=result;e.ended=date;// A war taken up again after an armistice keeps what it had already counted.
        e.months+=Math.max(0,months);e.damage=Math.max(e.damage,Math.max(0,Math.min(100,damage)));
        e.led=led;e.cell=cell;
        return e;
    }
    /** Opens the world's last war again if it stopped at an armistice. False when there is no such entry. */
    static boolean reopen(List<Entry> all,String market){
        for(int i=all.size()-1;i>=0;i--){
            Entry e=all.get(i);
            if(!e.market.equals(market))continue;
            if(!e.open&&!ending("Armistice").equals(e.result))return false;
            e.open=true;e.result=null;e.ended=null;
            return true;
        }
        return false;
    }
    static List<String> lines(Entry e){
        List<String> out=new ArrayList<>();
        out.add("Rebels rose against "+e.ruler+(e.backer==null?".":", with help from "+e.backer+"."));
        if(e.open)out.add("Began "+e.began+". The war is still being fought.");
        else{
            out.add("Began "+e.began+" and ended "+e.ended+(e.months>0?", after "+Words.count(e.months,"month","months"):"")+".");
            out.add(e.result+(e.damage>0?" Damage reached "+e.damage+"%.":""));
        }
        if(e.led)out.add("You led the rising.");
        else if(e.cell)out.add("You had a cell there.");
        return out;
    }
    /** The plain sentence for a war's ending, from the settlement's own result word. */
    static String ending(String result){
        if(result==null||result.isEmpty())return "The war ended.";
        return switch(result){
            case "Government victory" -> "The government won.";
            case "Independence" -> "The world won its independence.";
            case "Reform" -> "The government agreed to reforms.";
            case "Fragmentation" -> "The world fell apart.";
            case "Intervention suspended" -> "Outside forces cut the war short.";
            case "Ceasefire" -> "The two sides agreed to a ceasefire.";
            case "Armistice" -> "The two sides signed an armistice.";
            case "Transfer blocked" -> "The winners could not take the world.";
            default -> result+".";
        };
    }

    // ---- Engine hooks ----
    private static String today(){
        var clock=sector().getClock();
        return clock==null?"on an unknown date":clock.getDateString();
    }
    static void install(){
        var manager=sector().getIntelManager();
        if(manager.getFirstIntel(Chronicle.class)==null)manager.addIntel(new Chronicle(),true);
    }
    static void begin(MarketAPI m,Politics v){
        if(data()==null||m==null)return;
        open(entries(),m.getId(),m.getName(),Dispatch.power(v.owner),v.sponsor==null?null:Dispatch.power(v.sponsor),today());
    }
    /** The fighting after an armistice is the same war. */
    static void resume(MarketAPI m,Politics v){
        if(data()==null||m==null)return;
        if(!reopen(entries(),m.getId()))begin(m,v);
    }
    /** v may be the record of a war already settled: its result, age and Damage are what the war left. */
    static void end(String market,Politics v,String result){
        if(data()==null||market==null||v==null)return;
        close(entries(),market,ending(result),today(),v.age,Bars.pct(v.damage),led(v),v.network);
    }
    /** Month end: closes anything whose war stopped by a path that didn't say so. */
    static void sweep(){
        if(data()==null||data().chronicle==null)return;
        for(Entry e:new ArrayList<>(data().chronicle)){
            if(!e.open)continue;
            Politics v=data().worlds.get(e.market);
            if(v==null)close(data().chronicle,e.market,ending(null),today(),0,0,false,false);
            else if(!v.war)end(e.market,v,v.result);
        }
    }

    @Override protected String getName(){return "War Record";}
    @Override public String getIcon(){return "graphics/icons/intel/fleet_log.png";}
    @Override public Set<String> getIntelTags(SectorMapAPI map){Set<String> tags=super.getIntelTags(map);tags.add("Rebels");return tags;}
    @Override public void createSmallDescription(TooltipMakerAPI t,float width,float height){
        List<Entry> all=data()==null||data().chronicle==null?List.of():data().chronicle;
        if(all.isEmpty()){t.addPara("No war has been recorded yet.",8);return;}
        for(int i=all.size()-1;i>=0;i--){
            Entry e=all.get(i);
            t.addSectionHeading(e.world,Alignment.MID,9);
            boolean first=true;
            for(String line:lines(e)){t.addPara(line,first?5:3);first=false;}
        }
        t.addPara(Words.count(all.size(),"war","wars")+" on record.",Misc.getGrayColor(),10);
    }
}
