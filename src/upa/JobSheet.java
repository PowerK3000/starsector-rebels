package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import org.lwjgl.input.Keyboard;

/**
 * How work is offered, laid out like the base game's own contacts and bounty boards: a line about each job, one option
 * per job, then the details of the chosen one with its figures marked and a map to the target beside them. Both sides
 * of a rebellion use it, each with its own option ids (rules.csv, UPAWard).
 */
public final class JobSheet {
    /** One job in the list. ask: the option's words. blurb: what the person says about it. marks: what to highlight in that. */
    public record Offer(String id,String ask,String blurb,List<String> marks){}
    /** The chosen job. where: the world to show on the map, or null when it is this one. */
    public record Details(String pitch,List<String> marks,MarketAPI here,MarketAPI where,int days){}
    /** The option ids one side uses. */
    public record Side(String pick,String list,String yes,String no){}
    private JobSheet(){}

    /** intro: null when the player comes back from one job to look at another, which needs no second introduction. */
    public static void list(InteractionDialogAPI dialog,Side side,List<Offer> offers,String intro){
        dialog.getVisualPanel().removeMapMarkerFromPersonInfo();
        if(intro!=null){
            dialog.getTextPanel().addPara(intro);
            for(Offer o:offers)para(dialog,o.blurb(),o.marks());
        }
        var options=dialog.getOptionPanel();
        options.clearOptions();
        for(Offer o:offers)options.addOption(o.ask(),side.pick()+o.id());
        close(options,"Not right now",side.no());
    }
    /** others: whether the list holds anything else to ask about. */
    public static void details(InteractionDialogAPI dialog,Side side,Details d,boolean others){
        para(dialog,d.pitch(),d.marks());
        MarketAPI at=d.where();
        if(at!=null&&at!=d.here()&&at.getPrimaryEntity()!=null){
            String ly=distance(Misc.getDistanceLY(at.getLocationInHyperspace(),d.here().getLocationInHyperspace())), days=d.days()+" days";
            para(dialog,at.getName()+" is "+ly+" from here. You have "+days+".",List.of(ly,days));
            dialog.getVisualPanel().showMapMarker(at.getPrimaryEntity(),"Target: "+at.getName(),at.getFaction().getBaseUIColor(),true,null,null,Set.of("Rebels"));
        }else para(dialog,"You have "+d.days()+" days.",List.of(d.days()+" days"));
        var options=dialog.getOptionPanel();
        options.clearOptions();
        options.addOption("Accept the job",side.yes());
        if(others)options.addOption("Ask about one of the other jobs",side.list());
        close(options,"Maybe another time",side.no());
    }
    /** Puts the person's portrait back where the map was. */
    public static void done(InteractionDialogAPI dialog){dialog.getVisualPanel().removeMapMarkerFromPersonInfo();}

    private static void close(OptionPanelAPI options,String words,String id){
        options.addOption(words,id);
        options.setShortcut(id,Keyboard.KEY_ESCAPE,false,false,false,true);
    }
    static String distance(float ly){
        int n=Math.round(ly);
        return n<1?"less than a light-year":n==1?"1 light-year":n+" light-years";
    }
    private static void para(InteractionDialogAPI dialog,String text,List<String> marks){
        dialog.getTextPanel().addPara(text);
        String[] shown=order(text,marks);
        if(shown.length>0)dialog.getTextPanel().highlightInLastPara(Misc.getHighlightColor(),shown);
    }
    /** The marks this text really has, in the order it has them, which is how the game looks for them. */
    static String[] order(String text,List<String> marks){
        return marks.stream().filter(m->m!=null&&!m.isEmpty()&&text.contains(m)).distinct().sorted(Comparator.comparingInt(text::indexOf)).toArray(String[]::new);
    }
}
