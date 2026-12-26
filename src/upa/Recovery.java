package upa;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.*;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static upa.Rebels.*;

/** Only ids and stage numbers survive serialization. */
public class Recovery {
 static final String[] labels={"Restart emergency power","Open storage and freight locks","Restore habitation","Commission docks and waystation","Rebuild slipspace drive"};
 static final String[] goods={"supplies","heavy_machinery","crew"};
 String archive,site;
 int stage;
 boolean decoded,found;
 Map<String,Integer> cache=new TreeMap<>();
 StarSystemAPI system(String id){for(StarSystemAPI sys:sector().getStarSystems())if(sys.getId().equals(id))return sys;return null;}
 SectorEntityToken object(boolean hull){
    StarSystemAPI sys=system(hull?site:archive);
    return sys==null?null:sys.getEntityById(hull?"reb_wreck":"reb_archive");
 }
 void place(){
    if(archive!=null||Sanctuary.home()!=null)return;
    List<StarSystemAPI> candidates=new ArrayList<>();
    for(StarSystemAPI sys:sector().getStarSystems())if(Sanctuary.safe(sys)&&!sys.hasTag(Tags.THEME_CORE)
       &&!sys.hasTag(Tags.THEME_UNSAFE)&&!sys.hasTag(Tags.THEME_REMNANT)&&!sys.hasTag(Tags.THEME_CORE_POPULATED)
       &&!sys.getJumpPoints().isEmpty()&&sector().getEconomy().getMarkets(sys).isEmpty())candidates.add(sys);
    if(candidates.size()<2)return;
    Collections.shuffle(candidates,data().rng);
    archive=candidates.get(0).getId();site=candidates.get(1).getId();
    for(int i=0;i<2;i++){
        String id=i==0?"reb_archive":"reb_wreck";
        StarSystemAPI sys=candidates.get(i);
        SectorEntityToken token=sys.addCustomEntity(id,null,id,Factions.NEUTRAL);
        Sanctuary.orbit(token,sys);token.setDiscoverable(true);token.setSensorProfile(450f);token.setDiscoveryXP(1000f);
    }
 }
 static boolean near(SectorEntityToken token){
    CampaignFleetAPI f=sector().getPlayerFleet();
    return token!=null&&f!=null&&f.getContainingLocation()==token.getContainingLocation()&&Misc.getDistance(f,token)<token.getRadius()+f.getRadius()+400;
 }
 SectorEntityToken target(){
    if(stage>=4)return Sanctuary.home()==null?null:Sanctuary.home().getPrimaryEntity();
    if(found)return object(true);
    StarSystemAPI sys=system(decoded?site:archive);
    return sys==null?null:sys.getHyperspaceAnchor();
 }
 void scan(){
    if(!decoded&&near(object(false))){
        decoded=true;say("Domain flight recorder decoded. See the survey file in Intel.");
    }
    if(!found&&near(object(true))){
        found=true;Refit.sync();say("The docking lights are off. Most of the lettering on the hull has worn away, but you can still read one word: SANCTUARY. A damage survey is available in Intel.");
    }
 }
 String status(){
    if(archive==null)return "No suitable pair of accessible systems was found.";
    if(!found){
        StarSystemAPI sys=system(decoded?site:archive);
        if(sys==null)return "Signal lost.";
        return (decoded?"Log 71: The last evacuation tender followed a drifting habitat beyond the outer planets of ":"A damaged Domain manifest mentions a survey recorder beyond the outermost orbit in ")+sys.getName()+". Approach within 400 units and let a day pass.";
    }
    return switch(stage){
        case 0 -> "Sanctuary is a Domain evacuation habitat that has had no power since the Collapse. Start by restoring emergency power.";
        case 1 -> "Log 95: The convoy never arrived. A pressure seal protects the freight bays.";
        case 2 -> "Freight locks online. Rebuild the air loop and assign a skeleton crew.";
        case 3 -> "Caretakers aboard. Reopening the docks creates a player colony and may trigger colony events.";
        case 4 -> "Habitat operational. Its drive still needs a replacement field assembly.";
        default -> "Mobile habitat online. Contact the station commander to relocate.";
    };
 }
 String quote(){return p.cost(stage,0)+" credits, "+p.cost(stage,1)+" supplies, "+p.cost(stage,2)+" heavy machinery, "+p.cost(stage,3)+" crew";}
 String repair(){
    if(!found||stage>=5||!near(target()))return "Approach Sanctuary first.";
    CargoAPI c=Sanctuary.cargo();
    if(c.getCredits().get()<p.cost(stage,0))return "Insufficient credits.";
    for(int k=0;k<3;k++)if(c.getCommodityQuantity(goods[k])<p.cost(stage,k+1))return "Missing "+Words.goods(goods[k])+".";
    if(p.cost(stage,3)>0&&c.getCrew()-p.cost(stage,3)<sector().getPlayerFleet().getFleetData().getMinCrew())return "Retain minimum crew.";
    if(stage==3){
        SectorEntityToken wreck=object(true);
        MarketAPI m=Sanctuary.restore(system(site));
        if(m==null)return "Registration failed. Resources retained.";
        m.getPrimaryEntity().setOrbit(wreck.getOrbit().makeCopy());
        for(String id:cache.keySet())Misc.getStorageCargo(m).addCommodity(id,cache.get(id));
        cache.clear();wreck.getContainingLocation().removeEntity(wreck);
    }
    if(stage==4){
        MarketAPI m=Sanctuary.home();
        if(!Sanctuary.owned(m)||m.hasIndustry(Sanctuary.DRIVE))return "Drive installation blocked.";
        m.addIndustry(Sanctuary.DRIVE);if(!m.hasIndustry(Sanctuary.DRIVE))return "Drive unavailable.";
    }
    c.getCredits().subtract(p.cost(stage,0));
    for(int k=0;k<3;k++)c.removeCommodity(goods[k],p.cost(stage,k+1));
    String result=labels[stage++]+" complete.";Refit.sync();return result;
 }
 String store(String id,boolean deposit){
    if(stage<2||stage>=4||!near(target()))return "Freight locks unavailable.";
    CargoAPI c=Sanctuary.cargo();int n=cache.getOrDefault(id,0);
    if(deposit&&c.getCommodityQuantity(id)>=25){c.removeCommodity(id,25);cache.put(id,n+25);}
    else if(!deposit&&n>=25&&c.getSpaceLeft()>=25){c.addCommodity(id,25);cache.put(id,n-25);}
    else return "Check cargo and capacity.";
    return "Freight manifest updated.";
 }
}

