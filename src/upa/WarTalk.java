package upa;

import com.fs.starfarer.api.campaign.RepLevel;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.util.*;

/** What the rulecmd UPAWar sees of the war division, which lives outside its package. Choice ids carry their topic. */
public final class WarTalk {
    private WarTalk(){}

    public static List<String> brief(MarketAPI m){
        List<String> out=new ArrayList<>();
        String talks=Talks.brief(m);
        if(talks!=null)out.add(talks);
        String dock=Anchorage.brief(m);
        if(dock!=null)out.add(dock);
        String quarrel=Split.brief(m);
        if(quarrel!=null)out.add(quarrel);
        return out;
    }
    /** Something to do, or a deal already made whose terms can still be read again. */
    public static boolean offered(MarketAPI m,boolean cell){
        return !choices(m,cell).isEmpty()||hears(m,cell)&&(Talks.brief(m)!=null||Split.brief(m)!=null);
    }
    /** An administration that wants nothing to do with the player hears nothing from them. */
    private static boolean hears(MarketAPI m,boolean cell){
        return m!=null&&Rebels.data()!=null&&(cell||m.getFaction().isAtWorst(Factions.PLAYER,RepLevel.INHOSPITABLE));
    }
    /** Each choice: id, label, tooltip, and why it is greyed out or null. */
    public static List<String[]> choices(MarketAPI m,boolean cell){
        List<String[]> out=new ArrayList<>();
        if(!hears(m,cell))return out;
        add(out,"talks",Talks.choices(m,cell));
        add(out,"dock",Anchorage.choices(m,cell));
        add(out,"quarrel",Split.choices(m));
        return out;
    }
    private static void add(List<String[]> out,String topic,List<War.Choice> choices){
        for(War.Choice c:choices)out.add(new String[]{topic+"."+c.id(),c.label(),c.tooltip(),c.refusal()});
    }
    public static String arrive(SectorEntityToken dock){return Rebels.data()==null?null:Anchorage.arrive(dock);}
    public static List<String[]> visit(SectorEntityToken dock){
        List<String[]> out=new ArrayList<>();
        if(Rebels.data()!=null)for(War.Choice c:Anchorage.visit(dock))out.add(new String[]{c.id(),c.label(),c.tooltip(),c.refusal()});
        return out;
    }
    public static String deal(SectorEntityToken dock,String id){return Rebels.data()==null?"That is no longer possible.":Anchorage.deal(dock,id);}
    public static String act(MarketAPI m,boolean cell,String id){
        String[] part=id.split("\\.",2);
        if(m==null||Rebels.data()==null||part.length<2)return "That is no longer possible.";
        return switch(part[0]){
            case "talks" -> Talks.act(m,cell,part[1]);
            case "dock" -> Anchorage.act(m,cell,part[1]);
            case "quarrel" -> Split.act(m,part[1]);
            default -> "That is no longer possible.";
        };
    }
}
