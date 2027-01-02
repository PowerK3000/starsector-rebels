package upa;

import com.fs.starfarer.api.campaign.econ.CommodityOnMarketAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketDemandAPI;
import com.fs.starfarer.api.campaign.econ.MutableCommodityQuantity;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import java.util.List;
import static upa.Rebels.*;

/** Temporary local demand. Quantities are economy levels, not cargo or credits. */
public final class WarEconomy {
    static final String MOD="upa_war_demand";
    static final String[] GOODS={"supplies","food","marines","hand_weapons","fuel"};
    private WarEconomy(){}
    static boolean active(MarketAPI m,Politics v){
        return m!=null&&v!=null&&v.war&&sector()!=null
            &&sector().getEconomy().getMarket(m.getId())==m
            &&eligible(m)&&m.getFactionId()!=null&&m.getFactionId().equals(v.owner);
    }
    static int pressure(float damage){
        if(!Float.isFinite(damage))return 0;
        return damage>=50?2:1;
    }
    private static boolean ghost(Industry ind){
        String id=ind.getId();
        return id!=null&&id.startsWith("upa_u_");
    }
    private static Industry fallback(MarketAPI m,List<Industry> industries){
        Industry pop=m.getIndustry(Industries.POPULATION);
        if(pop!=null&&!ghost(pop))return pop;
        if(industries!=null)for(Industry ind:industries)if(ind!=null&&!ghost(ind))return ind;
        return null;
    }
    private static boolean updateMaxWarned;
    private static void updateMax(MarketAPI m,String id){
        try{
            CommodityOnMarketAPI c=m.getCommodityData(id);
            if(c!=null)c.updateMaxSupplyAndDemand();
        }catch(RuntimeException ex){
            if(sector()!=null&&!updateMaxWarned){
                updateMaxWarned=true;
                com.fs.starfarer.api.Global.getLogger(WarEconomy.class).warn("Rebels: updateMaxSupplyAndDemand failed for "+id,ex);
            }
        }
    }
    static void clear(MarketAPI m){
        if(m==null)return;
        List<Industry> industries=m.getIndustries();
        if(industries!=null){
            for(Industry ind:industries){
                if(ind==null)continue;
                for(String id:GOODS){
                    MutableCommodityQuantity q=ind.getDemand(id);
                    if(q!=null&&q.getQuantity()!=null)q.getQuantity().unmodifyFlat(MOD);
                }
            }
        }
        for(String id:GOODS){
            MarketDemandAPI d=m.getDemand(id);
            if(d!=null&&d.getDemand()!=null)d.getDemand().unmodify(MOD);
            updateMax(m,id);
        }
    }
    static void refresh(MarketAPI m,Politics v){
        clear(m);
        if(!active(m,v))return;
        int n=pressure(v.damage);
        if(n<=0)return;
        List<Industry> industries=m.getIndustries();
        Industry fb=fallback(m,industries);
        for(String id:GOODS){
            CommodityOnMarketAPI commodity=m.getCommodityData(id);
            int baseMax=commodity==null?0:commodity.getMaxDemand();
            boolean applied=false;
            if(industries!=null){
                for(Industry ind:industries){
                    if(ind==null||ghost(ind)||!ind.isFunctional())continue;
                    MutableCommodityQuantity q=ind.getDemand(id);
                    if(q!=null&&q.getQuantity()!=null&&q.getQuantity().getModifiedInt()>0){
                        q.getQuantity().modifyFlat(MOD,n,"Civil war demand");
                        applied=true;
                    }
                }
            }
            if(!applied&&fb!=null){
                MutableCommodityQuantity q=fb.getDemand(id);
                // A ghost or another source may already set the market maximum (e.g. marines at 1).
                // The fallback must exceed that baseline, or its modifier changes no actual demand.
                if(q!=null&&q.getQuantity()!=null)
                    q.getQuantity().modifyFlat(MOD,Math.max(n,baseMax+n-q.getQuantity().getModifiedInt()),"Civil war demand");
            }
            updateMax(m,id);
        }
    }
    static String shortages(MarketAPI m,Politics v){
        if(!active(m,v))return "";
        java.util.List<String> names=new java.util.ArrayList<>();
        for(String id:GOODS){
            var c=m.getCommodityData(id);
            if(c!=null&&c.getDeficitQuantity()>0&&c.getCommodity()!=null)
                names.add(c.getCommodity().getName());
        }
        return names.isEmpty()?"":String.join(", ",names);
    }
    /** Days an industry stands still after fighting reaches it. */
    static final float FIGHTING=5;
    /** Disrupt only on an observed objective transition, respecting existing disruption. */
    static void disrupt(com.fs.starfarer.api.campaign.econ.Industry ind){
        if(ind!=null&&ind.canBeDisrupted()&&!ind.isDisrupted())ind.setDisrupted(FIGHTING);
    }
}
