package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import java.util.*;
import static upa.Rebels.*;

/** Tells each war its story of the month: reads the table, knows the world, applies the outcome, writes the report. */
final class WarNews {
    static final String FILE="data/config/war_events.csv";
    /** Loaded once a session. Empty when the table can't be read, which leaves the plain "Fortunes of war" row. */
    static List<WarStory> stories=List.of();
    private WarNews(){}

    /** Merged across mods, so another mod can add rows of its own. */
    static void load(){
        List<WarStory> all=new ArrayList<>();
        try{
            var rows=Global.getSettings().getMergedSpreadsheetDataForMod("id",FILE,"upa_rebels");
            for(int i=0;i<rows.length();i++){
                var r=rows.getJSONObject(i);
                String id=r.optString("id");
                if(id.isBlank())continue;
                try{
                    WarStory s=WarStory.parse(id,r.optString("side"),r.optString("size"),r.optString("wreck"),r.optString("where"),r.optString("ground"),
                        r.optString("title"),r.optString("line"),r.optString("effect"),r.optString("effect_text"),r.optString("stores"));
                    all.add(s);
                }catch(IllegalArgumentException ex){Global.getLogger(WarNews.class).error("Rebels: skipped a war event",ex);}
            }
        }catch(Exception ex){Global.getLogger(WarNews.class).error("Rebels: could not read "+FILE,ex);}
        stories=List.copyOf(all);
        Global.getLogger(WarNews.class).info("Rebels: "+stories.size()+" war events");
    }

    /** What happened this month, for the two bars: null when the table is empty or nothing fits. */
    static Told month(MarketAPI m,Politics v,int swing,int harm){
        State s=data();
        if(stories.isEmpty()||!p.on("warEvents"))return null;
        if(s.told==null)s.told=new HashMap<>();
        // Its own dice: the campaign's shared generator must roll the same wars with and without the stories.
        Random r=new Random(m.getId().hashCode()*31L+s.turn*7919L);
        boolean effects=p.on("warEventEffects");
        WarStory story=WarStory.pick(stories,swing,harm,v.control,x->fits(x,m,v)&&(!effects||WarEffects.possible(m,v,x.effect())),s.told,s.turn,r);
        if(story==null)return null;
        s.told.put(story.id(),s.turn);
        String gains="";
        if(effects){
            WarEffects.apply(m,v,story);
            Underground u=Underground.leading(m,v);
            if(u!=null&&!Underground.paused(u,v)){
                int room=Underground.crowd(Muster.willing(Politics.cap(Politics.fin(v.support)),m.getSize()))-Underground.enlisted(Underground.at(m));
                gains=WarStory.told(story.settle(u,room),u.command());
            }
        }
        return new Told(story,fill(story.line(),m,v),effects?fill(story.effectText(),m,v):"",gains);
    }
    record Told(WarStory story,String line,String effect,String gains){}

    static String fill(String text,MarketAPI m,Politics v){
        if(text.isEmpty())return text;
        String out=text.replace("{world}",m.getName()).replace("{gov}",Dispatch.power(v.owner))
            .replace("{leader}",v.leader==null?"the movement's leader":v.leader)
            .replace("{sponsor}",v.sponsor==null?"offworld":Dispatch.power(v.sponsor)).replace("{ally}",v.ally==null?"an ally":Dispatch.power(v.ally));
        return Character.toUpperCase(out.charAt(0))+capitals(out.substring(1));
    }
    /** "the Hegemony" opens a sentence as "The Hegemony". */
    private static String capitals(String s){
        StringBuilder b=new StringBuilder(s);
        for(int i=0;i+2<b.length();i++)if(b.charAt(i)=='.'&&b.charAt(i+1)==' ')b.setCharAt(i+2,Character.toUpperCase(b.charAt(i+2)));
        return b.toString();
    }

    static boolean fits(WarStory s,MarketAPI m,Politics v){
        boolean station=m.getPlanetEntity()==null;
        if(s.ground()&&station)return false;
        return switch(s.where()){
            case "any" -> true;
            case "station" -> station;
            case "farming" -> any(m,Industries.FARMING);
            case "mining" -> any(m,Industries.MINING);
            case "refining" -> any(m,Industries.REFINING);
            case "fuel" -> any(m,Industries.FUELPROD);
            case "heavy" -> any(m,Industries.HEAVYINDUSTRY,Industries.ORBITALWORKS);
            case "base" -> any(m,Industries.MILITARYBASE,Industries.HIGHCOMMAND);
            case "port" -> any(m,Industries.SPACEPORT,Industries.MEGAPORT);
            case "commerce" -> any(m,Industries.COMMERCE);
            case "light" -> any(m,Industries.LIGHTINDUSTRY);
            case "big" -> !station&&m.getSize()>=6;
            case "small" -> !station&&m.getSize()<=4;
            case "airless" -> !station&&m.hasCondition(Conditions.NO_ATMOSPHERE);
            case "frozen" -> m.hasCondition(Conditions.COLD)||m.hasCondition(Conditions.VERY_COLD);
            case "desert" -> !station&&m.getPlanetEntity().getTypeId()!=null&&(m.getPlanetEntity().getTypeId().contains("desert")||m.getPlanetEntity().getTypeId().contains("arid"));
            case "luddic" -> m.hasCondition(Conditions.LUDDIC_MAJORITY)||Factions.LUDDIC_CHURCH.equals(v.owner);
            case "hegemony" -> Factions.HEGEMONY.equals(v.owner);
            case "tritachyon" -> Factions.TRITACHYON.equals(v.owner);
            case "league" -> Factions.PERSEAN.equals(v.owner);
            case "pirates" -> !Factions.PIRATES.equals(v.owner)&&m.getFaction().isHostileTo(Factions.PIRATES);
            case "sponsor" -> v.sponsor!=null;
            case "ally" -> v.ally!=null;
            case "winning" -> v.control>=Bars.OPPOSITION_TERMS;
            case "losing" -> v.control<Bars.GOVERNMENT_TERMS;
            case "late" -> v.age>=12;
            case "ruined" -> v.damage>=Bars.FRACTURE;
            default -> false;
        };
    }
    private static boolean any(MarketAPI m,String... ids){for(String id:ids)if(m.hasFunctionalIndustry(id))return true;return false;}
}
