package upa;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.comm.IntelManagerAPI;
import com.fs.starfarer.api.impl.campaign.intel.events.*;
import com.fs.starfarer.api.ui.*;
import java.util.ArrayList;
import static upa.Rebels.*;

/**
 * Retired: Sanctuary's restoration stages now live in the single Sanctuary entry (Board, section "salvage").
 * The class stays because saves may hold an instance (and its Phase stage ids and Dispatch.Shock factors), and
 * XStream must still be able to load them. It is never added again; retire() ends and removes any loaded copy.
 */
public final class Refit extends BaseEventIntel {
    /** Stage ids serialized inside old instances; the constants must keep their names. */
    enum Phase { DARK, POWER, FREIGHT, HABITAT, PORT, DRIVE }
    /** Serialized field of old instances; kept so their saved XML still maps onto the class. */
    String report="";
    /** Kept for Recovery's existing calls: a stage change no longer adds an entry, it only clears old ones. */
    static void sync(){retire();}
    /**
     * Ends and removes every Refit loaded from a save. endImmediately() runs BaseEventIntel's own cleanup, which
     * unregisters the economy-tick listener and the sector script its constructor registered; removeIntel alone
     * would leave those behind in the save.
     */
    static void retire(){
        if(sector()==null)return;
        IntelManagerAPI manager=sector().getIntelManager();
        for(var intel:new ArrayList<>(manager.getIntel(Refit.class))){
            Refit refit=(Refit)intel;
            try{
                if(!refit.isEnded())refit.endImmediately();
            }catch(RuntimeException ex){
                // A damaged old instance must not block loading; it is still removed from Intel below.
                com.fs.starfarer.api.Global.getLogger(Refit.class).warn("Rebels: could not end retired Sanctuary entry cleanly",ex);
            }
            manager.removeIntel(refit);
        }
    }
    private Refit(){}
    // Until retire() runs on load, an old instance may tick once; keep it inert and harmless.
    public void reportEconomyTick(int index){}
    public boolean withMonthlyFactors(){return false;}
    public boolean isEventProgressANegativeThingForThePlayer(){return false;}
    protected String getName(){return "Sanctuary - Restoration";}
    public String getIcon(){return "graphics/icons/intel/gate_hauler.png";}
    public SectorEntityToken getMapLocation(SectorMapAPI map){return null;}
}
