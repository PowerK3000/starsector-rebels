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
        final int count;
        final float value;
        Load(String id,String label,int count,float value){
            this.id=id;this.label=label;this.count=count;this.value=value;
        }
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
    /** Whole units only. A contribution must meet the same value floor as trade aid. */
    static int quantity(Load load,float available){
        if(!Float.isFinite(available)||available<=0)return 0;
        int n=Math.min(load.count,(int)available);
        return n*load.value>=Politics.TRADE_AID?n:0;
    }
    static int amount(MarketAPI m,Politics v,Underground u,int side,Load load,float available){
        int n=quantity(load,available);
        if(side==1){
            if(u==null||u.frozen)return 0;
            int crowd=Underground.crowd(Muster.willing(Politics.cap(Politics.fin(v.support)),m.getSize()));
            if(load==Load.TROOPS||load==Load.GUNMEN)n=Math.min(n,Math.max(0,crowd-Underground.enlisted(Underground.at(m))));
            if(load==Load.ARMS)n=Math.min(n,Math.max(0,crowd-Math.max(0,u.kits))/2);
        }
        return n*load.value>=Politics.TRADE_AID?n:0;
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
            if(quantity(load,held)==0)continue;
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
            if(!v.shipment(side,n*load.value))throw new IllegalStateException("Invalid shipment after preflight");
            if(side==1){
                if(load==Load.ARMS)Ledger.equip(u,n);
                if(load==Load.TROOPS)Ledger.volunteers(u,n);
                if(load==Load.GUNMEN)Ledger.hire(u,n,Gunmen.level(),Ledger.Source.FLEET_CARGO,"Gunmen who joined");
                m.getFaction().adjustRelationship("player",-.03f);
                Wrath.add(m.getFactionId(),SpaceRules.WRATH_SHIPMENT);
            }
            String report=n+" "+load.label+" delivered to "+(side>0?"the movement":side<0?"the government":"relief workers");
            if(v.war)Dispatch.publish(v,report);
            return report+".";
        }
        return "Unknown consignment.";
    }
}
