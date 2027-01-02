package upa;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import static exerelin.campaign.intel.rebellion.RebellionIntel.*;

public final class Shipments {
    enum Load {
        STORES("supplies","supplies",30,VALUE_SUPPLIES),
        ARMS("hand_weapons","heavy armaments",20,VALUE_WEAPONS),
        TROOPS("marines","marines",40,VALUE_MARINES),
        FOOD("food","food",30,VALUE_SUPPLIES),
        GUNMEN(Gunmen.ID,"Gunmen",40,VALUE_MARINES*Gunmen.WORTH);
        final String id,label;
        /** A full load: on a size 3 world for fighters and arms, on any world for supplies and food. */
        final int count;
        /** What one is worth. */
        final float value;
        Load(String id,String label,int count,float value){
            this.id=id;this.label=label;this.count=count;this.value=value;
        }
        /** Only fighters and arms grow with the world. */
        boolean scales(){return this==ARMS||this==TROOPS||this==GUNMEN;}
        /** The Control a full load moves in a war on a world of this size. */
        float push(int size){return scales()?SpaceRules.delivery(size):SpaceRules.supplies(size);}
        int full(int size){return scales()?Math.round(count*SpaceRules.loadScale(size)):count;}
        String key(int side){return "ship/"+side+"/"+id;}
    }
    static Underground receiver(MarketAPI m,Politics v){
        return !v.war&&v.network&&Rebels.founded()?Underground.player(m):Underground.leading(m,v);
    }
    public static final String OPPOSITION="opposition", GARRISON="garrison";
    static boolean accepts(int side,Load load){
        return switch(side){
            case 1 -> load==Load.ARMS||load==Load.TROOPS||load==Load.GUNMEN;
            case -1 -> load==Load.STORES||load==Load.ARMS||load==Load.TROOPS;
            case 0 -> load==Load.STORES||load==Load.FOOD;
            default -> false;
        };
    }
    /** Arms owed to a gun run are kept out of the gifts: given away here, they would not count toward the job. */
    static boolean owed(MarketAPI m,int side,Load load){return side==1&&load==Load.ARMS&&CellJob.wantsArms(m);}
    /** Said before the hand-over and again after it: players expect to have to train them. */
    static final String GUNMEN_JOIN="Gunmen take two months to become Insurgents, or one where the network has a Training Center. Until then they fight as Gunmen.";
    /** The fewest of a load that counts as a delivery. */
    static int least(Load load,int size){return load.scales()?(int)Math.ceil(load.full(size)*SpaceRules.LOAD_LEAST-1e-3f):load.count;}
    /** 3 rather than 3.0, and 2.5 as it is. */
    static String number(float n){return n==Math.round(n)?Integer.toString(Math.round(n)):Float.toString(n);}
    /** What a full load is on this world, said above the hand-over choices. */
    public static String sizes(MarketAPI m){
        return "A full load on a world this size is "+Load.TROOPS.full(m.getSize())+" marines or Gunmen, or "+Load.ARMS.full(m.getSize())
            +" heavy armaments. In a war it moves Control "+number(SpaceRules.delivery(m.getSize()))+" here. A smaller load does less.";
    }
    /**
     * Why something the player carries can't be handed to the movement yet, or null when it can, or when there is
     * nothing of it aboard. used: this month's delivery has been made.
     */
    static String shortfall(Load load,float held,boolean used,int size){
        if(!Float.isFinite(held)||held<1)return null;
        if(used)return "You have already made a delivery here this month.";
        return quantity(load,held,size)>0?null:"You need at least "+least(load,size)+" "+load.label+". You have "+(int)held+".";
    }
    /** A cell in hiding takes nothing, however much is brought. */
    static String hiding(float held){return Float.isFinite(held)&&held>=1?"The cell is in hiding and takes nothing for now.":null;}
    /** The hand-overs to show greyed out: option key, label and the reason. */
    public static java.util.List<String[]> blocked(MarketAPI m){
        var out=new java.util.ArrayList<String[]>();
        Politics v=m==null||Rebels.data()==null?null:Rebels.data().worlds.get(m.getId());
        if(v==null||!Board.aid(m)||v.truce>0||receiver(m,v)==null)return out;
        for(Load load:new Load[]{Load.ARMS,Load.TROOPS,Load.GUNMEN}){
            if(owed(m,1,load))continue;
            float held=Sanctuary.cargo().getCommodityQuantity(load.id);
            String why=receiver(m,v).frozen?hiding(held):shortfall(load,held,v.intervention==v.month+1,m.getSize());
            if(why!=null)out.add(new String[]{load.key(1),"Give "+load.label+" to the movement",why});
        }
        return out;
    }
    /** What an option's tooltip says before it is chosen, or null. */
    public static String note(String key){return Load.GUNMEN.key(1).equals(key)?GUNMEN_JOIN:null;}
    /** Whole units only. A contribution must meet the same value floor as trade aid. */
    static int quantity(Load load,float available,int size){
        if(!Float.isFinite(available)||available<=0)return 0;
        int n=Math.min(load.full(size),(int)available);
        return n>=least(load,size)?n:0;
    }
    static int amount(MarketAPI m,Politics v,Underground u,int side,Load load,float available){
        int n=quantity(load,available,m.getSize());
        if(side==1){
            if(u==null||u.frozen)return 0;
            int crowd=Underground.crowd(Muster.willing(Politics.cap(Politics.fin(v.support)),m.getSize()));
            if(load==Load.TROOPS||load==Load.GUNMEN)n=Math.min(n,Math.max(0,crowd-Underground.enlisted(Underground.at(m))));
            if(load==Load.ARMS)n=Math.min(n,Math.max(0,crowd-Math.max(0,u.kits))/2);
        }
        return n>=least(load,m.getSize())?n:0;
    }
    /**
     * Why the movement can't take the fighters in the player's hold, or null when it can or there are none. Shown
     * instead of leaving the option out: someone who hired Gunmen for the cause has to learn where they are wanted.
     */
    public static String crowded(MarketAPI m){
        Politics v=m==null||Rebels.data()==null?null:Rebels.data().worlds.get(m.getId());
        if(v==null||!Board.aid(m)||v.intervention==v.month+1||v.truce>0)return null;
        Underground u=receiver(m,v);
        if(u==null||u.frozen)return null;
        boolean carried=false;
        for(Load load:new Load[]{Load.TROOPS,Load.GUNMEN}){
            float held=Sanctuary.cargo().getCommodityQuantity(load.id);
            if(quantity(load,held,m.getSize())==0)continue;
            if(amount(m,v,u,1,load,held)>0)return null;
            carried=true;
        }
        return carried?refusal(Underground.crowd(Muster.willing(Politics.cap(Politics.fin(v.support)),m.getSize()))):null;
    }
    /** The two reasons differ in what the player can do: win people over first, or wait until some of them have left. */
    static String refusal(int crowd){
        return crowd<=0?"\"Nobody here would hide them. Bring fighters when the people have had enough of the government.\""
            :"\"We can't hide any more fighters here. Every safe bed is taken.\"";
    }
    // ---- Relief for civilians through the Cell Leader. Nothing goes to the network, so Control and standing stay put. ----
    static final String CIVIL="civil/";
    /** Whether this world's Cell Leader takes civilian relief now: a war, and a cell that is not in hiding. */
    public static boolean civilianDoor(MarketAPI m){
        Politics v=m==null||Rebels.data()==null?null:Rebels.data().worlds.get(m.getId());
        return v!=null&&v.war&&Board.contact(m)&&Board.aid(m)&&!Underground.player(m).frozen;
    }
    /** Both relief loads, always listed. key, label, reason it is greyed out or null. */
    public static java.util.List<String[]> relief(MarketAPI m){
        var out=new java.util.ArrayList<String[]>();
        Politics v=m==null||Rebels.data()==null?null:Rebels.data().worlds.get(m.getId());
        if(v==null||!civilianDoor(m))return out;
        for(Load load:new Load[]{Load.FOOD,Load.STORES}){
            float held=Sanctuary.cargo().getCommodityQuantity(load.id);
            out.add(new String[]{CIVIL+load.id,"Give "+load.count+" "+load.label+" to civilians",
                reliefRefusal(load,held,v.intervention==v.month+1)});
        }
        return out;
    }
    static String reliefRefusal(Load load,float held,boolean used){
        if(used)return "You have already made a delivery here this month.";
        int have=Float.isFinite(held)&&held>0?(int)held:0;
        return have>=load.count?null:"You need at least "+load.count+" "+load.label+". You have "+have+".";
    }
    private static String relieve(MarketAPI m,Politics v,String id){
        if(!civilianDoor(m))return "Delivery unavailable.";
        for(Load load:new Load[]{Load.FOOD,Load.STORES}){
            if(!load.id.equals(id))continue;
            var c=Sanctuary.cargo();
            if(c.getCommodityQuantity(load.id)<load.count)return "The fleet cannot cover this consignment.";
            if(!v.shipment(0,load.count*load.value,0,1))return "Wait until next month.";
            c.removeCommodity(load.id,load.count);
            String report=load.count+" "+load.label+" delivered to civilians";
            Dispatch.publish(v,report);
            return report+".";
        }
        return "Unknown consignment.";
    }
    public static java.util.List<String[]> offers(MarketAPI m){
        var out=offers(m,OPPOSITION);
        out.addAll(offers(m,GARRISON));
        return out;
    }
    public static java.util.List<String[]> offers(MarketAPI m,String audience){
        boolean opposition;
        if(OPPOSITION.equals(audience))opposition=true;
        else if(GARRISON.equals(audience))opposition=false;
        else throw new IllegalArgumentException("Unknown delivery audience: "+audience);
        var out=new java.util.ArrayList<String[]>();
        Politics v=m==null||Rebels.data()==null?null:Rebels.data().worlds.get(m.getId());
        if(v==null||!Board.aid(m)||v.intervention==v.month+1||v.truce>0)return out;
        if(opposition&&receiver(m,v)==null)return out;
        var cargo=Sanctuary.cargo();
        for(int side:opposition?new int[]{1}:new int[]{-1,0}){
            String who=side>0?"the movement":side<0?"the government":"civilian relief";
            for(Load load:Load.values()){
                if(!accepts(side,load)||owed(m,side,load))continue;
                int n=amount(m,v,side==1?receiver(m,v):null,side,load,cargo.getCommodityQuantity(load.id));
                if(n>0)out.add(new String[]{load.key(side),"Give "+n+" "+load.label+" to "+who});
            }
        }
        return out;
    }
    public static String deliverAt(MarketAPI m,String key){
        Politics v=m==null||Rebels.data()==null?null:Rebels.data().worlds.get(m.getId());
        return v==null?"Delivery unavailable.":deliver(m,v,key);
    }
    static void show(TooltipMakerAPI t,float w,MarketAPI m,Politics v){
        t.addPara("Local deliveries",8);
        t.addPara("One delivery per month through local contacts.",4);
    }
    static String deliver(MarketAPI m,Politics v,String key){
        if(m==null||Rebels.data()==null||!Board.aid(m)||!Recovery.near(m.getPrimaryEntity())
                ||Rebels.data().worlds.get(m.getId())!=v)return "Delivery unavailable.";
        if(v.intervention==v.month+1||v.truce>0)return "Wait until next month.";
        if(key.startsWith(CIVIL))return relieve(m,v,key.substring(CIVIL.length()));
        var c=Sanctuary.cargo();
        for(int side:new int[]{1,-1,0})for(Load load:Load.values()){
            if(!accepts(side,load)||!load.key(side).equals(key))continue;
            if(owed(m,side,load))return "Those heavy armaments are for the job. Hand them over as the job instead.";
            Underground u=side==1?receiver(m,v):null;
            if(side==1&&u==null)return "No contact answers.";
            if(side!=1&&!m.getFaction().isAtWorst("player",com.fs.starfarer.api.campaign.RepLevel.INHOSPITABLE))return "The authorities do not trust you.";
            int n=amount(m,v,u,side,load,c.getCommodityQuantity(load.id));
            if(n==0)return "The fleet cannot cover this consignment.";
            c.removeCommodity(load.id,n);
            float part=n/(float)load.full(m.getSize());
            if(!v.shipment(side,n*load.value,load.push(m.getSize())*part,part))throw new IllegalStateException("Invalid shipment after preflight");
            if(side==1){
                if(load==Load.ARMS)Ledger.equip(u,n);
                if(load==Load.TROOPS)Ledger.volunteers(u,n);
                if(load==Load.GUNMEN)Ledger.hire(u,n,Gunmen.level(),Ledger.Source.FLEET_CARGO,"Gunmen who joined");
                m.getFaction().adjustRelationship("player",-.03f);
                Wrath.add(m.getFactionId(),SpaceRules.WRATH_SHIPMENT);
            }
            String report=n+" "+load.label+" delivered to "+(side>0?"the movement":side<0?"the government":"relief workers");
            if(v.war)Dispatch.publish(v,report);
            return report+"."+(load==Load.GUNMEN&&side==1?" "+GUNMEN_JOIN:"");
        }
        return "Unknown consignment.";
    }
}
