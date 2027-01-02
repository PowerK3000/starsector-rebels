package upa;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.impl.campaign.graid.GroundRaidObjectivePlugin;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.MarketCMD;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import java.lang.invoke.*;
import java.util.*;
import java.util.function.Consumer;
import static upa.Rebels.*;

/**
 * Who is going, on the raid screen. The game draws every team there as a marine. While the screen is open this gives
 * the teams the faces of the forces that make them up, in proportion to what each adds, both in "Available forces" and
 * beside the targets. Only pictures change. If the game's widget can't be read, its marines stay and the log says so once.
 */
final class TeamIcons {
    private TeamIcons(){}
    /** A good whose icon stands for a force, and how much strength that force brings. */
    record Kind(String good,float strength){}
    private static Icons current;
    /** teams: how many the screen starts with. plan: what to add once the targets are chosen, or null. */
    static void show(List<Kind> kinds,int teams,Consumer<TextPanelAPI> plan){
        if(current!=null)current.done=true;
        sector().addTransientScript(current=new Icons(kinds,teams,plan));
    }

    /** The teams in order, strongest claim rounded first. Every force present gets one team when there are enough to go round. */
    static List<String> line(int teams,List<Kind> kinds){
        List<Kind> here=kinds.stream().filter(k->k.strength()>0).toList();
        if(teams<=0||here.isEmpty())return List.of();
        float all=0;for(Kind k:here)all+=k.strength();
        int[] n=new int[here.size()];int left=teams;
        for(int i=0;i<n.length;i++){n[i]=(int)(teams*here.get(i).strength()/all);left-=n[i];}
        while(left>0){
            int best=0;float most=-Float.MAX_VALUE;
            for(int i=0;i<n.length;i++){float owed=teams*here.get(i).strength()/all-n[i];if(owed>most){most=owed;best=i;}}
            n[best]++;left--;
        }
        if(teams>=n.length)for(int i=0;i<n.length;i++)if(n[i]==0){
            int rich=0;for(int j=1;j<n.length;j++)if(n[j]>n[rich])rich=j;
            n[rich]--;n[i]++;
        }
        List<String> out=new ArrayList<>();
        for(int i=0;i<n.length;i++)for(int j=0;j<n[i];j++)out.add(here.get(i).good());
        return out;
    }

    private static final class Icons implements EveryFrameScript {
        private static final MethodHandles.Lookup LOOKUP=MethodHandles.publicLookup();
        private final List<Kind> kinds;private final int teams;
        /** What each row of icons was last given here. */
        private final Map<IconGroupAPI,List<String>> given=new IdentityHashMap<>();
        /** Height and width of each as the game made it. */
        private final Map<IconGroupAPI,float[]> size=new IdentityHashMap<>();
        /** How to ask a target row for its objective, by class; empty for everything that isn't one. */
        private final Map<Class<?>,Optional<MethodHandle>> objective=new HashMap<>();
        private MethodHandle wide,clear,total,fit;
        private List<IconGroupAPI> icons=new ArrayList<>();private List<Integer> counts=new ArrayList<>();
        private IconGroupAPI reserve;
        private boolean done,seen;
        private final Consumer<TextPanelAPI> plan;
        Icons(List<Kind> kinds,int teams,Consumer<TextPanelAPI> plan){this.kinds=List.copyOf(kinds);this.teams=teams;this.plan=plan;}
        @Override public boolean isDone(){return done;}
        @Override public boolean runWhilePaused(){return true;}
        @Override public void advance(float amount){
            if(done)return;
            if(sector().getCampaignUI().getCurrentInteractionDialog()==null){done=true;return;}
            try{
                icons.clear();counts.clear();reserve=null;
                walk(UndergroundLabels.root(),false,null,0);
                if(reserve==null){confirmed();return;}
                seen=true;
                dress();
            }catch(Throwable t){
                if(t instanceof VirtualMachineError e)throw e;
                done=true;
                Global.getLogger(TeamIcons.class).warn("Rebels: the raid screen keeps the game's own marine icons",t);
            }
        }
        /** The plan is on the table: the game counts only marines in it, so the others have their say once each time. */
        private void confirmed(){
            var dialog=sector().getCampaignUI().getCurrentInteractionDialog();
            if(!seen||plan==null||dialog.getOptionPanel()==null||!dialog.getOptionPanel().hasOption(MarketCMD.RAID_CONFIRM))return;
            seen=false;
            plan.accept(dialog.getTextPanel());
        }
        /** The objective a target row is about, or null for any other part of the screen. */
        private GroundRaidObjectivePlugin target(UIComponentAPI node)throws Throwable{
            var h=objective.computeIfAbsent(node.getClass(),k->{
                try{return Optional.of(LOOKUP.findVirtual(k,"getPlugin",MethodType.methodType(GroundRaidObjectivePlugin.class)));}
                catch(ReflectiveOperationException|LinkageError e){return Optional.empty();}
            });
            return h.isEmpty()?null:(GroundRaidObjectivePlugin)h.get().invoke(node);
        }
        /** The screen spaces its team icons wide and its loot icons close, which tells them apart. */
        private boolean isTeam(IconGroupAPI g)throws Throwable{
            if(wide==null){
                Class<?> k=g.getClass();
                wide=LOOKUP.findVirtual(k,"isWideSpacing",MethodType.methodType(boolean.class));
                clear=LOOKUP.findVirtual(k,"clearGroups",MethodType.methodType(void.class));
                total=LOOKUP.findVirtual(k,"getTotalIconsAndSpaces",MethodType.methodType(float.class));
                fit=LOOKUP.findVirtual(k,"autoSizeWithAdjust",MethodType.methodType(void.class,float.class,float.class,float.class,float.class));
            }
            return (boolean)wide.invoke(g);
        }
        /** Looks only inside framed windows: the raid screen is one, the port behind it is not. */
        private void walk(UIComponentAPI node,boolean window,GroundRaidObjectivePlugin row,int depth)throws Throwable{
            if(node==null||depth>60)return;
            if(node instanceof IconGroupAPI g){
                if(!window||!isTeam(g))return;
                if(row==null)reserve=g;
                // A target row has its teams first and then, faded, how many it could take.
                else if(icons.size()==rowStart){icons.add(g);counts.add(Math.max(0,row.getMarinesAssigned()));}
                return;
            }
            if(window&&row==null&&(row=target(node))!=null)rowStart=icons.size();
            UIPanelAPI inside=UndergroundLabels.contents(node);
            if(inside!=null)walk(inside,true,row,depth+1);
            if(window)for(Object r:UndergroundLabels.rows(node))if(r instanceof UIComponentAPI c)walk(c,true,null,depth+1);
            if(node instanceof UIPanelAPI p)for(UIComponentAPI c:p.getChildrenCopy2())walk(c,window,row,depth+1);
        }
        private int rowStart;
        private void dress()throws Throwable{
            int sent=0;for(int n:counts)sent+=n;
            icons.add(reserve);counts.add(Math.max(0,teams-sent));
            List<String> line=line(Math.max(teams,sent),kinds);
            if(line.isEmpty())return;
            // Whoever is not sent is what is left under "Available forces".
            int at=0;
            for(int i=0;i<icons.size();i++){
                IconGroupAPI g=icons.get(i);
                List<String> mine=List.copyOf(line.subList(at,at+counts.get(i)));at+=counts.get(i);
                Set<String> goods=new LinkedHashSet<>(mine);
                // The game writes a new count into the first group whenever teams move, so the total is checked too.
                float expected=mine.isEmpty()?0:mine.size()+goods.size()-1;
                if(mine.equals(given.get(g))&&(float)total.invoke(g)==expected)continue;
                given.put(g,mine);
                // The game sizes each row of icons to its own column, and centers it there: any other width moves it.
                float[] own=size.computeIfAbsent(g,k->{var box=((UIComponentAPI)k).getPosition();return new float[]{box.getHeight(),box.getWidth()};});
                clear.invoke(g);
                // An empty row still needs a group for the game to write into.
                if(mine.isEmpty())g.addIconGroup("marines",IconRenderMode.OUTLINE_CUSTOM,0,Misc.getBasePlayerColor());
                else for(String good:goods)g.addIconGroup(good,IconRenderMode.OUTLINE_CUSTOM,Collections.frequency(mine,good),Misc.getBasePlayerColor());
                fit.invoke(g,own[0],own[1],own[0],own[0]);
            }
        }
    }
}
