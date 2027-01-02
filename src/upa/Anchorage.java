package upa;

import com.fs.starfarer.api.Script;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static upa.Rebels.*;

/**
 * A concealed dock the rebels keep in the system of a war. It is a plain entity with no market, found the way the base
 * game has anything found. The player can supply it, which keeps rebel ships working out of it, or tell the
 * government where it is. Saved in War.Book, one record per world at war.
 */
final class Anchorage {
    static final String TYPE="upa_anchorage", FLAG="$upa_anchorage";
    static final int MOST=3, STOCK_MONTHS=12, DELIVERY=3, SHARE=8, SHARE_MOST=80, SUPPLIES=50, ARMS=10;
    static final float CHANCE=.2f, PUSH=1, FOUND=.08f, FOUND_BELOW=45, LOST=8, CREW=.15f, TRACED=.2f;
    static final int REWARD=8000;

    String world, owner, entity, hunters;
    /** Months of stores left, and the supplies waiting for the player. */
    int stock, share;
    /** The player knows where it is; has brought something; and it has already been sold to the government. */
    boolean marked, backer, sold;
    WarNote note;

    static int reward(int size){return REWARD*Math.max(1,size-2);}
    static int stocked(int stock){return Math.max(0,Math.min(STOCK_MONTHS,stock+DELIVERY));}
    static int shared(int share,boolean backer){return backer?Math.min(SHARE_MOST,share+SHARE):share;}
    /** Patrols only stumble on a dock that is being used, in a war the rebels are not winning. Pure. */
    static boolean found(int stock,float control,float roll){return stock>0&&control<FOUND_BELOW&&roll<FOUND;}

    static Anchorage of(MarketAPI m){return m==null||data()==null?null:War.book().hidden().get(m.getId());}
    private static Anchorage at(SectorEntityToken e){
        String id=e==null?null:e.getMemoryWithoutUpdate().getString(FLAG);
        return id==null||data()==null?null:War.book().hidden().get(id);
    }
    private SectorEntityToken dock(){return entity==null?null:sector().getEntityById(entity);}

    /** The dock's screen is found by this tag. Docks built into a save before it had one are given it on load. */
    static void repair(){
        if(data()==null)return;
        for(Anchorage a:War.book().hidden().values()){
            SectorEntityToken at=a.dock();
            if(at!=null&&!at.hasTag(TYPE))at.addTag(TYPE);
        }
    }

    // ---- The battle for orbit (OrbitBattle) ----
    /** A supplied dock sends two more flotillas. */
    static int extra(MarketAPI m){
        Anchorage a=p!=null&&p.on("anchorage")?of(m):null;
        return a!=null&&a.stock>0?2:0;
    }
    /** And is where they sail from, more often than not. */
    static void door(MarketAPI m,List<SectorEntityToken> doors){
        Anchorage a=extra(m)>0?of(m):null;
        SectorEntityToken at=a==null?null:a.dock();
        if(at!=null&&at.getContainingLocation()==m.getStarSystem())for(int i=0,n=doors.size();i<n;i++)doors.add(at);
    }

    // ---- Month end ----
    static void monthAll(){
        if(!p.on("anchorage"))return;
        Map<String,Anchorage> all=War.book().hidden();
        for(var it=all.values().iterator();it.hasNext();){
            Anchorage a=it.next();
            MarketAPI m=War.market(a.world);
            Politics v=data().worlds.get(a.world);
            Talks t=m==null?null:Talks.of(m);
            boolean quiet=t!=null&&t.signed;
            if(m==null||v==null||a.dock()==null||!a.owner.equals(m.getFactionId())||!v.war&&!quiet){
                a.abandon("The war here is over, and the dock is empty.");
                it.remove();continue;
            }
            // Under an armistice the ships stay put and nothing is eaten.
            if(!quiet&&a.month(m,v))it.remove();
        }
        for(MarketAPI m:markets()){
            if(all.size()>=MOST)break;
            Politics v=data().worlds.get(m.getId());
            if(v==null||!v.war||all.containsKey(m.getId())||m.getStarSystem()==null||!target(m))continue;
            if(SpaceRules.dice(m.getId(),data().turn,40).nextFloat()>=CHANCE)continue;
            build(m,v);
        }
    }
    /** True when the dock is gone and its record with it. */
    private boolean month(MarketAPI m,Politics v){
        // Hunters that never arrived were stopped on the way.
        if(hunters!=null&&sector().getEntityById(hunters)==null)hunters=null;
        if(stock<=0)return false;
        stock--;
        v.control=Politics.cap(v.control+PUSH);
        share=shared(share,backer);
        raid(m);
        var dice=SpaceRules.dice(m.getId(),data().turn,41);
        if(hunters==null&&found(stock,v.control,dice.nextFloat())){
            if(marked)War.tell(m,true,m.getName()+" - A patrol has found the hidden anchorage and is on its way there.");
            if(!hunt(m)){destroy();return true;}
        }
        return false;
    }
    static Anchorage build(MarketAPI m,Politics v){
        StarSystemAPI system=m.getStarSystem();
        float out=system.getCenter().getRadius()+2000;
        for(PlanetAPI body:system.getPlanets())out=Math.max(out,Misc.getDistance(system.getCenter(),body)+body.getRadius());
        var dice=SpaceRules.dice(m.getId(),data().turn,42);
        out+=1500+dice.nextInt(1500);
        String id="upa_anchorage_"+m.getId()+"_"+data().turn;
        if(sector().getEntityById(id)!=null)return null;
        SectorEntityToken e=system.addCustomEntity(id,"Hidden Anchorage",TYPE,Factions.NEUTRAL);
        e.setCircularOrbitPointingDown(system.getCenter(),dice.nextFloat()*360,out,out/15);
        e.setDiscoverable(true);
        e.setSensorProfile(700f);
        e.setDiscoveryXP(200f);
        e.addTag(TYPE);
        e.getMemoryWithoutUpdate().set(FLAG,m.getId());
        Anchorage a=new Anchorage();
        a.world=m.getId();a.owner=v.owner;a.entity=id;
        War.book().hidden().put(a.world,a);
        return a;
    }
    /** One pack at a time works out of a supplied dock. */
    private void raid(MarketAPI m){
        SectorEntityToken at=dock();
        for(CampaignFleetAPI f:m.getStarSystem().getFleets())if(entity.equals(f.getMemoryWithoutUpdate().getString(FLAG+"_pack")))return;
        var r=new Random();
        CampaignFleetAPI f=Packs.rebels(m,SpaceRules.pack(m.getSize(),data().worlds.get(world).control,r.nextFloat()),"Anchorage Squadron",r);
        if(f==null)return;
        f.getMemoryWithoutUpdate().set(FLAG+"_pack",entity);
        Packs.place(f,at,100,r);
        f.addAssignment(FleetAssignment.PATROL_SYSTEM,m.getPrimaryEntity(),25,"raiding "+m.getFaction().getPersonNamePrefix()+" shipping");
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,at,30,"putting in");
    }

    // ---- The government goes to get it ----
    /** Saved on the hunters' own orders, so it must be a class of its own. */
    static final class Strike implements Script {
        private final String world, fleet;
        Strike(String world,String fleet){this.world=world;this.fleet=fleet;}
        public void run(){
            Anchorage a=data()==null?null:War.book().hidden().get(world);
            if(a==null||!fleet.equals(a.hunters))return;
            a.destroy();
            War.book().hidden().remove(world,a);
        }
    }
    /** False when no patrol could be raised: the dock is then taken without one. */
    private boolean hunt(MarketAPI m){
        SectorEntityToken at=dock();
        CampaignFleetAPI f=Packs.hunters(m,SpaceRules.company(m.getSize()),"Clearing Squadron");
        if(f==null)return false;
        Packs.place(f,m.getPrimaryEntity(),300,new Random());
        hunters=f.getId();
        f.addAssignment(FleetAssignment.GO_TO_LOCATION,at,60,"looking for the rebel dock");
        f.addAssignment(FleetAssignment.ORBIT_AGGRESSIVE,at,2,"clearing the rebel dock",new Strike(world,hunters));
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,m.getPrimaryEntity(),60,"returning to "+m.getName());
        return true;
    }
    private void destroy(){
        MarketAPI m=War.market(world);
        Politics v=data().worlds.get(world);
        if(m!=null&&v!=null&&v.war){
            v.control=Politics.cap(v.control-LOST);
            Underground u=Underground.leading(m,v);
            if(u!=null)u.personnel.lose(Math.round(u.personnel.reserve*CREW));
            Dispatch.event(v,"Anchorage destroyed",m.getName()+" - The government has found the rebels' hidden anchorage and broken it up.");
        }
        abandon("The anchorage has been destroyed.");
    }
    private void abandon(String line){
        SectorEntityToken e=dock();
        if(e!=null){e.getMemoryWithoutUpdate().unset(FLAG);Misc.fadeAndExpire(e);}
        WarNote.close(note,line);
    }
    private void mark(MarketAPI m){
        if(marked)return;
        marked=true;
        SectorEntityToken e=dock();
        if(e==null)return;
        e.setDiscoverable(false);
        note=WarNote.post("Hidden anchorage","The rebels of "+m.getName()+" keep a concealed dock here. You can bring it supplies.",m,e);
    }

    // ---- Talking about it ----
    static String brief(MarketAPI m){
        Anchorage a=of(m);
        if(a==null||p==null||!p.on("anchorage")||!a.marked&&Underground.player(m)==null)return null;
        String stores=a.stock>0?"It has stores for "+Words.count(a.stock,"month","months")+".":"Its stores are empty.";
        return a.marked?"You know where the rebels' hidden anchorage is. "+stores
            :"The rebels keep a dock somewhere in this system. Your cell can give you the position.";
    }
    static List<War.Choice> choices(MarketAPI m,boolean cell){
        List<War.Choice> out=new ArrayList<>();
        Anchorage a=of(m);
        if(a==null||brief(m)==null)return out;
        if(cell&&!a.marked)out.add(new War.Choice("where","Ask where the anchorage is","It will be marked on your map.",null));
        if(!cell&&a.marked&&!a.sold&&a.hunters==null)out.add(new War.Choice("sell","Tell them where the anchorage is ("+War.money(reward(m.getSize()))+" credits)",
            "The government sends a squadron to break it up. The rebels will lose ground."
            +(Underground.player(m)!=null?" Your own cell may find out who told.":""),null));
        return out;
    }
    static String act(MarketAPI m,boolean cell,String id){
        Anchorage a=of(m);
        Politics v=data().worlds.get(m.getId());
        if(a==null||v==null||choices(m,cell).stream().noneMatch(c->c.id().equals(id)))return "That is no longer possible.";
        if(id.equals("where")){a.mark(m);return "The cell leader reads you the position, and your navigator marks it on the map.";}
        if(!v.war)return "There is nothing to sell while the armistice holds.";
        a.sold=true;
        War.earn(reward(m.getSize()));
        War.standing(v.owner,.06f);
        boolean traced=Underground.player(m)!=null&&SpaceRules.dice(m.getId(),data().turn,43).nextBoolean();
        if(traced){
            Underground u=Underground.player(m);
            int gone=u.personnel.lose(Math.round(u.personnel.reserve*TRACED));
            say(m.getName()+" - Your cell has learned who sold the anchorage."+(gone>0?" "+Words.count(gone,"fighter has","fighters have")+" walked out.":""));
        }
        if(!a.hunt(m)){a.destroy();War.book().hidden().remove(a.world,a);}
        return "The administration pays you "+War.money(reward(m.getSize()))+" credits. A squadron is being sent.";
    }

    // ---- At the dock itself ----
    /** The words shown on arrival, or null when there is nothing here any more. Also marks it. */
    static String arrive(SectorEntityToken at){
        Anchorage a=at(at);
        MarketAPI m=a==null?null:War.market(a.world);
        if(m==null)return null;
        a.mark(m);
        return "A string of hulls and fuel tanks lashed together in the dark, showing no lights. It serves the rebels of "+m.getName()+". "
            +(a.stock>0?"Crews are at work. It has stores for "+Words.count(a.stock,"month","months")+".":"Hardly anybody is moving. The stores are empty.")
            +(a.share>0?" They have put "+a.share+" supplies aside for you.":"");
    }
    static List<War.Choice> visit(SectorEntityToken at){
        List<War.Choice> out=new ArrayList<>();
        Anchorage a=at(at);
        if(a==null)return out;
        CargoAPI cargo=sector().getPlayerFleet().getCargo();
        String full=a.stock>=STOCK_MONTHS?"There is no room for more.":null;
        out.add(new War.Choice("supplies","Hand over "+SUPPLIES+" supplies","Keeps rebel ships working from here for "+DELIVERY+" more months.",
            full!=null?full:cargo.getSupplies()<SUPPLIES?"You don't carry that many supplies.":null));
        out.add(new War.Choice("arms","Hand over "+ARMS+" heavy armaments","Keeps rebel ships working from here for "+DELIVERY+" more months.",
            full!=null?full:cargo.getCommodityQuantity(Commodities.HAND_WEAPONS)<ARMS?"You don't carry that many heavy armaments.":null));
        if(a.share>0)out.add(new War.Choice("share","Take your share ("+a.share+" supplies)","What their raids have brought in.",null));
        return out;
    }
    static String deal(SectorEntityToken at,String id){
        Anchorage a=at(at);
        if(a==null||visit(at).stream().noneMatch(c->c.id().equals(id)&&c.refusal()==null))return "That is no longer possible.";
        CargoAPI cargo=sector().getPlayerFleet().getCargo();
        if(id.equals("share")){
            int n=a.share;a.share=0;
            cargo.addSupplies(n);
            return "Their crews load "+n+" supplies into your holds.";
        }
        if(id.equals("supplies"))cargo.removeSupplies(SUPPLIES);
        else cargo.removeCommodity(Commodities.HAND_WEAPONS,ARMS);
        a.stock=stocked(a.stock);a.backer=true;
        if(sector().getPlayerFleet().isTransponderOn()){
            War.standing(a.owner,-.02f);Wrath.add(a.owner,SpaceRules.WRATH_SHIPMENT);
            return "The cargo goes across. Your transponder was on, and a patrol will have noted where you stopped.";
        }
        return "The cargo goes across. Nobody asks your name.";
    }
}
