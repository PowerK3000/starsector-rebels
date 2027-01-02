package upa;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.util.Misc;
import org.lwjgl.input.Keyboard;

/** The outpost's own options, in the base game's plain dialog. */
public final class OutpostMenu {
    public static final String PREFIX="upaOut:", LEAVE=PREFIX+"leave";
    static final String PIRATES=PREFIX+"pirates", STOP=PREFIX+"stop", BACK=PREFIX+"back:";
    private OutpostMenu(){}

    public static void act(MarketAPI outpost,String option){
        if(option==null||Rebels.data()==null||Outposts.outpost(outpost.getId())==null)return;
        Outposts.Deal d=Outposts.deal(outpost);
        if(STOP.equals(option))d.stop();
        else if(!Outposts.on()||Outposts.shut(d)!=null)return;
        else if(PIRATES.equals(option)){if(Outposts.noBerths(outpost)==null)d.rent();}
        else if(option.startsWith(BACK)){
            MarketAPI world=Rebels.sector().getEconomy().getMarket(option.substring(BACK.length()));
            if(Outposts.receiver(world)!=null)d.back(world.getId());
        }
        Outposts.tenants(outpost,d);
    }
    public static void show(InteractionDialogAPI dialog,MarketAPI outpost){
        var text=dialog.getTextPanel();
        var options=dialog.getOptionPanel();
        options.clearOptions();
        if(Rebels.data()==null||Outposts.outpost(outpost.getId())==null){
            text.addPara("The outpost can't be used this way.");
        }else if(!Outposts.on()){
            text.addPara("Outpost arrangements are switched off in the mod settings.");
        }else{
            Outposts.Deal d=Outposts.deal(outpost);
            text.addPara(Outposts.doing(d));
            if(d.last!=null)text.addPara(d.last);
            if(d.active()||d.exposure>0)text.addPara(Outposts.risk(d.exposure),Misc.getGrayColor());
            if(!d.active()){
                text.addPara("A cell nearby can be supplied from this outpost's storage, up to %s supplies, %s crates of small arms and %s of heavy armaments a month. A large load sent into a war helps the rebels gain Control. The runners charge %s credits for that.",
                    Misc.getHighlightColor(),""+Outposts.SUPPLIES,""+Outposts.RIFLES,""+Outposts.ARMAMENTS,Misc.getWithDGS(Outposts.RUNNERS));
                text.addPara("Pirates would pay %s credits a month to berth here. Either one gets noticed in time, and being caught means a fine.",
                    Misc.getHighlightColor(),Misc.getWithDGS(Outposts.RENT));
            }
            String shut=Outposts.shut(d);
            var worlds=Outposts.near(outpost,4);
            for(MarketAPI world:worlds){
                if(world.getId().equals(d.world))continue;
                options.addOption("Supply the rebels on "+world.getName(),BACK+world.getId());
                refuse(options,BACK+world.getId(),shut);
            }
            if(worlds.isEmpty()){
                options.addOption("Supply a rebel cell",BACK);
                options.setEnabled(BACK,false);
                options.setTooltip(BACK,"There is no cell of yours and no rebellion within "+(int)Outposts.RANGE+" light-years.");
            }
            if(!d.pirates){
                options.addOption("Rent berths to pirates",PIRATES);
                refuse(options,PIRATES,shut!=null?shut:Outposts.noBerths(outpost));
            }
            if(d.active())options.addOption("End the arrangement",STOP);
        }
        options.addOption("Back",LEAVE);
        options.setShortcut(LEAVE,Keyboard.KEY_ESCAPE,false,false,false,true);
    }
    private static void refuse(com.fs.starfarer.api.campaign.OptionPanelAPI options,String option,String why){
        if(why==null)return;
        options.setEnabled(option,false);
        options.setTooltip(option,why);
    }
}
