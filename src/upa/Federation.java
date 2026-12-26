package upa;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.util.Misc;
import exerelin.utilities.NexUtilsMarket;
import static upa.Rebels.*;

final class Federation {
    static Politics transfer(Politics old,String owner){
        if(old==null||owner==null)throw new IllegalArgumentException("transfer needs a record and an owner");
        // Bring an unmigrated record forward first, or its Support would read as 0 and the halving would erase it.
        old.migrate();
        Politics v=new Politics(owner);
        v.cell=old.cell;v.leader=old.leader;v.party=old.party;v.platform=old.platform;
        v.term=old.term;v.portrait=old.portrait;v.previous=old.previous;
        v.loyalty=old.loyalty;v.rapport=old.rapport;v.damage=old.damage;
        v.prevailed=old.prevailed;v.raidUnrest=old.raidUnrest;v.epoch=old.epoch+1;v.truce=old.truce;v.result=old.result;
        v.support=Politics.cap(old.support*.5f);
        v.nativeSide=old.nativeSide;v.free=old.free&&"Rebels took power".equals(old.result);
        return v;
    }
    static float pressure(boolean occupied,int shortage,int hardship,boolean disrupted,float stability,float nex){
        return Math.min(1.9f,(occupied?.48f:0)+Math.min(2,shortage)*.32f+
                Math.min(4,hardship)*.10f+(disrupted?.35f:0)+Math.min(1,nex/100f)*.42f)
                -(stability>=8&&shortage==0&&!disrupted?.35f:0);
    }
    static void assess(MarketAPI m,Politics v){
        String id=NexUtilsMarket.getOriginalOwner(m);
        // A world that had its own nation wants that back, not the ruler it once threw out. Nor can a slot be anyone's
        // old ruler: by the time its colony is lost, the slot may belong to a different nation.
        boolean nation=Nations.occupied(m,v.owner);
        if(nation&&v.platform!=null)v.platform="Independence";
        v.origin=!nation&&!Nations.isSlot(id)&&id!=null&&!id.equals(v.owner)&&!id.equals(IND)&&!id.equals(Factions.PLAYER)
            &&sector().getFaction(id)!=null&&!java.util.Arrays.asList(p.cfg.optString("excluded").split(" ")).contains(id)
            &&!Remnants.faded(id)
            &&!exerelin.utilities.NexUtilsFaction.isPirateFaction(id)?id:null;
        int food=Math.max(0,m.getCommodityData(Commodities.FOOD).getDeficitQuantity());
        boolean disrupted=false;
        for(var industry:m.getIndustries())if(industry.isDisrupted()){disrupted=true;break;}
        v.hardship=food>0||disrupted?Math.min(4,v.hardship+1):Math.max(0,v.hardship-1);
        float unrest=mem(m).getFloat(Concord.MEMORY_KEY_REBELLION_POINTS);
        v.pressure=pressure(v.origin!=null||nation,food,v.hardship,disrupted,m.getStabilityValue(),unrest)
            *Math.max(0,Math.min(2,p.n("pressureScale")));
        v.grievance=food>0?"People are going short of food on "+m.getName()+" and blame the government.":
            disrupted?"Industry here has been disrupted, and people blame the government.":
            v.origin!=null?"Some people here would rather be ruled by "+Dispatch.power(v.origin)+" again.":
            nation?"Some people here want "+Nations.identities().get(m.getId()).article+" back.":
            unrest>=50?"There's talk of organized resistance.":v.strain>0?"There have been protests in the streets.":null;
        if(v.party!=null&&v.cell==null)connect(m,v);
        if(v.war&&food>0)v.damage=Politics.cap(v.damage+Math.min(2,food));
        if(v.war&&disrupted)v.control=Politics.cap(v.control+1);
    }
    static void connect(MarketAPI m,Politics v){
        if(v.cell!=null)return;
        float limit=p.n("rangeLY");Politics best=null;
        for(var q:markets()){
            Politics other=data().worlds.get(q.getId());
            if(other==null||other==v||other.cell==null||!v.owner.equals(other.owner)
                ||!v.platform.equals(other.platform)||!java.util.Objects.equals(v.origin,other.origin)||!target(q))continue;
            float d=Misc.getDistanceLY(m.getPrimaryEntity(),q.getPrimaryEntity());
            if(d<limit){limit=d;best=other;}
        }
        if(best==null){
            v.cell=m.getId()+"@"+v.owner+"#"+v.epoch;
            if(v.origin!=null&&"Independence".equals(v.platform))v.party=m.getName()+" Restoration Front";
        }else{
            v.cell=best.cell;v.party=best.party;
            data().note(v.leader+" has joined the "+v.party+" at "+m.getName()+".");
        }
    }
    static String describe(Politics v){
        java.util.StringJoiner links=new java.util.StringJoiner(", ");
        for(var q:markets()){
            Politics other=data().worlds.get(q.getId());
            if(other!=null&&other!=v&&v.cell.equals(other.cell)&&target(q))links.add(q.getName());
        }
        return links.length()==0?"No other cells are reporting.":"Sister cells at "+links+".";
    }
    static String successor(Politics v,MarketAPI m){
        if(!"Independence".equals(v.result)||v.origin==null||Nations.occupied(m,v.owner)
            ||!(v.origin.equals(v.recognized)&&Council.source(m,v.origin)!=null||Remnants.formerWorld(v.origin,m.getId()))
            ||!Remnants.opposed(v.origin,m)||led(v)||!"Independence".equals(v.platform))return IND;
        return v.origin;
    }
}
