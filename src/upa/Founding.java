package upa;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import java.util.*;
import static upa.Rebels.*;

/**
 * The movement's name and flag. Both are the player faction's own, chosen in the game's faction window when the first
 * cell forms and changeable there later, so the movement and the player's colonies are never two different things.
 */
public final class Founding {
    static final String UNNAMED="Unnamed Movement", DEFAULT_AIM="Independence";
    /** The placeholder older saves hold; it read the same as the local movement the player does not control. */
    private static final String OLD_UNNAMED="Local Movement";
    /** The game's own mark that its faction window was shown. Without it the window opens on a page about first colonies. */
    private static final String SHOWN="$shownFactionConfigDialog";
    /** Flags the retired setup window offered. Campaigns founded with it keep theirs until the player picks a new one. */
    private static final List<String> OLD_CRESTS=List.of("hegemony","tritachyon","independent","sindrian_diktat","persean","luddic_church");

    static boolean pending(){return data()!=null&&data().foundingPending;}
    /** The name as the movement can use it, or null. Percent signs would break the game's text formatting. */
    static String clean(String value){
        if(value==null)return null;
        String name=value.replace("%","").trim();
        return name.isEmpty()?null:name;
    }
    /** The name the player gave their faction, or null while it has none. */
    private static String chosen(){
        FactionAPI player=sector().getPlayerFaction();
        return player==null?null:clean(player.getDisplayNameOverride());
    }
    public static String crest(){
        FactionAPI player=sector().getPlayerFaction();
        if(chosen()!=null&&player.getCrest()!=null)return player.getCrest();
        FactionAPI old=old();
        return old==null||old.getCrest()==null?"graphics/icons/intel/fleet_log.png":old.getCrest();
    }
    static String flag(){
        FactionAPI player=sector().getPlayerFaction();
        if(chosen()!=null&&player.getLogo()!=null)return player.getLogo();
        FactionAPI old=old();
        return old==null||old.getLogo()==null?crest():old.getLogo();
    }
    private static FactionAPI old(){
        String id=data()==null?null:data().foundingCrest;
        return sector().getFaction(id!=null&&OLD_CRESTS.contains(id)?id:"independent");
    }

    static void firstCell(){
        if(founded())return;
        State s=data();s.name=UNNAMED;s.foundingPending=true;
        if(s.objective==null)s.objective=DEFAULT_AIM;
        s.note("The first cell has formed.");
        queue();
    }
    static void restore(){
        showing=false;
        State s=data();
        if(!founded()){
            for(Politics v:s.worlds.values())if(v!=null&&v.network){s.name=UNNAMED;s.foundingPending=true;break;}
        }
        if(founded()&&s.objective==null)s.objective=DEFAULT_AIM;
        renamePlaceholder(s);
        adopt();
        if(pending())queue();
    }
    /** Only while a name is still pending: after that, "Local Movement" is a name the player chose. */
    private static void renamePlaceholder(State s){
        if(!s.foundingPending||!OLD_UNNAMED.equals(s.name))return;
        s.name=UNNAMED;
        for(Politics v:s.worlds.values())if(v!=null&&OLD_UNNAMED.equals(v.cause))v.cause=UNNAMED;
    }
    /** Follows a name or flag changed in the game's window since the last look. */
    static void adopt(){
        // While the underground is open an unnamed faction wears the movement's name (ShadowColony.wearRed): not a choice.
        if(data()==null||!founded()||pending()||ShadowColony.open!=null)return;
        take();
    }
    /** Ends the setup if the player's faction has a name by now. */
    static void resolve(){
        if(!pending()||ShadowColony.open!=null||!take())return;
        State s=data();
        s.foundingPending=false;
        s.note(s.name+" established its movement.");
        for(var market:markets())Chair.sync(market);
    }
    private static boolean take(){
        String name=chosen();
        if(name==null)return false;
        State s=data();
        String previous=s.name;
        if(!name.equals(previous)){
            s.name=name;
            // A war is the player's when it is fought in the movement's name.
            for(Politics v:s.worlds.values())if(v!=null&&previous.equals(v.cause))v.cause=name;
        }
        crestOf(sector().getPlayerFaction());
        return true;
    }
    /** Closing the underground used to throw away the crest of a flag chosen there. The game keeps the two in matching lists. */
    private static void crestOf(FactionAPI player){
        String logo=player.getFactionLogoOverride();
        var spec=player.getFactionSpec();
        if(logo==null||player.getFactionCrestOverride()!=null||spec==null||spec.getFlags()==null||spec.getCrests()==null)return;
        int at=spec.getFlags().indexOf(logo);
        if(at>=0&&at<spec.getCrests().size())player.setFactionCrestOverride(spec.getCrests().get(at));
    }

    /** One attempt per request. A cancelled window can be reopened from Intel. */
    static void queue(){
        if(pending())sector().addTransientScript(new Open());
    }
    private static boolean showing;
    private static class Open implements EveryFrameScript {
        private boolean done,opened,marked;
        private int ready,attempts;
        public boolean isDone(){return done;}
        public boolean runWhilePaused(){return true;}
        public void advance(float amount){
            if(done)return;
            CampaignUIAPI ui=sector().getCampaignUI();
            if(ui==null)return;
            if(opened){
                FoundingWords.apply();
                // A few frames, so that a window still on its way in is not taken for one already closed.
                if(++ready<10||ui.isShowingDialog())return;
                close();
                return;
            }
            if(!pending()||showing){done=true;return;}
            if(ui.isShowingDialog()||ui.isShowingMenu()){ready=0;return;}
            // Let the campaign screen finish loading or closing a menu first.
            if(++ready<30)return;
            ready=0;
            try{
                var memory=sector().getMemoryWithoutUpdate();
                if(!memory.contains(SHOWN)){memory.set(SHOWN,true);marked=true;}
                sector().setPaused(true);
                if(ui.showPlayerFactionConfigDialog()){opened=showing=true;return;}
            }catch(RuntimeException ex){
                Global.getLogger(Founding.class).warn("Rebels: could not open the faction window",ex);
            }
            if(++attempts>=3){
                Global.getLogger(Founding.class).warn("Rebels: the faction window did not open; it can be opened from Intel");
                close();
            }
        }
        private void close(){
            done=true;showing=false;
            resolve();
            // Still unnamed: the game must ask by itself when the first colony comes.
            if(marked&&pending())sector().getMemoryWithoutUpdate().unset(SHOWN);
            OldCell.check();
        }
    }
}
