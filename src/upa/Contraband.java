package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.*;
import com.fs.starfarer.api.campaign.listeners.CargoScreenListener;
import com.fs.starfarer.api.impl.campaign.econ.impl.*;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Submarkets;
import com.fs.starfarer.api.impl.campaign.shared.SharedData;
import com.fs.starfarer.api.impl.campaign.rulecmd.CargoScan;
import com.fs.starfarer.api.util.Misc;
import static upa.Rebels.*;

/**
 * Unmarked Cargo: contraband with clean paperwork. It is an ordinary illegal good, so the base game's own economy
 * moves it: black markets stock it, and a trade fleet that carries it is a smuggler. Packed where the law is weak and
 * wanted nearly everywhere. {@link Papers} is what sets it apart from drugs.
 * The commodity id is in saves, so it is permanent.
 */
final class Contraband {
    static final String ID="upa_contraband";
    /** Stability below which a world's underworld packs crates of its own. */
    static final int LAWLESS=4;
    /** What the open market pays against the black market's price, once its tariff is made good. */
    static final float CLEAN_PRICE=1.25f;
    /** How much of a sale counts as smuggling when a port weighs its suspicion of you. */
    static final float OPEN_SUSPICION=.5f, BLACK_SUSPICION=.25f;
    /** Chance that a patrol looks past the papers. */
    static final float SEEN_THROUGH=.25f;
    /** Days a port remembers the crates it sold you, and standing lost with whoever finds one. */
    static final int REMEMBERS=60;
    static final float CAUGHT=.03f;
    private static final String BOUGHT="$upa_crates_bought";
    private Contraband(){}

    static int packed(int size,boolean pirate,boolean freePort,float stability){
        return Math.max(0,size-(pirate?1:freePort?2:stability<LAWLESS?3:5));
    }
    static int wanted(int size){return Math.max(0,size-3);}
    /** What the open market's price is multiplied by, so that CLEAN_PRICE is what is left after its tariff. */
    static float markup(float tariff){return CLEAN_PRICE/(1-Math.max(0,Math.min(.9f,tariff)));}

    static void ban(){for(FactionAPI f:sector().getAllFactions())if(!f.isIllegal(ID))f.makeCommodityIllegal(ID);}
    static void stock(MarketAPI m){
        boolean changed=false;
        for(Industry i:m.getIndustries()){
            if(!(i instanceof PopulationAndInfrastructure ind))continue;
            changed|=ArmsTrade.put(ind,ID,packed(m.getSize(),Factions.PIRATES.equals(m.getFactionId()),m.isFreePort(),m.getStabilityValue()),wanted(m.getSize()));
        }
        if(changed)ArmsTrade.refresh(m,ID);
    }
    static int carried(){return (int)Sanctuary.cargo().getCommodityQuantity(ID);}

    /** Crates this visit has sold to the open market and not yet taken back. */
    static final class Returns {
        private float held;
        void sold(float n){if(n>0)held+=n;}
        /** Takes back up to what was sold and returns how many of the crates bought go beyond that. */
        float beyond(float bought){
            if(!(bought>0))return 0;
            float back=Math.min(held,bought);
            held-=back;
            return bought-back;
        }
        void clear(){held=0;}
    }
    /**
     * The clean paperwork. The game knows only legal and illegal, by faction, so the papers make the crate legal to one
     * faction while one conversation with it is open: a port where you didn't buy crates lately, or a patrol that is
     * taken in. The ban is back before time moves again, so nobody else ever trades or scans under it.
     */
    static final class Papers extends BaseCampaignEventListener implements EveryFrameScript, CargoScreenListener {
        private static final String PRICE="upa_papers";
        private MarketAPI priced;
        private FactionAPI fooled;
        private SectorEntityToken patrol;
        private int crates;
        private boolean caught;
        private final Returns returns=new Returns();
        Papers(){super(false);}

        void expire(){
            unprice();
            if(fooled!=null){fooled.makeCommodityIllegal(ID);fooled=null;}
            if(patrol!=null&&caught&&carried()<crates){
                FactionAPI f=patrol.getFaction();
                f.adjustRelationship(Factions.PLAYER,-CAUGHT);
                String lost=Math.round(CAUGHT*100)+"";
                tell("Forged paperwork costs you "+lost+" more standing with "+f.getDisplayNameWithArticle()+".",lost);
            }
            patrol=null;caught=false;
        }
        /** The port's own conversation is where it can be read: the message feed is hidden behind it. */
        private static void tell(String line,String figure){
            var ui=sector().getCampaignUI();var d=ui.getCurrentInteractionDialog();
            if(d!=null&&d.getTextPanel()!=null)d.getTextPanel().addPara(line,Misc.getHighlightColor(),figure);
            else ui.addMessage(line,Misc.getTextColor(),figure,"",Misc.getHighlightColor(),Misc.getHighlightColor());
        }
        private void fool(FactionAPI f){expire();f.makeCommodityLegal(ID);fooled=f;}

        @Override public void reportPlayerOpenedMarketAndCargoUpdated(MarketAPI m){
            // After the shops are stocked: the open market takes crates from you and never offers any.
            // A free port bans nothing, so the game stocks its open shelf with them like any other good.
            returns.clear();
            if(m!=null)for(SubmarketAPI sub:m.getSubmarketsCopy())
                if(sub.getPlugin()!=null&&sub.getPlugin().isOpenMarket()&&sub.getCargo()!=null)sub.getCargo().removeCommodity(ID,sub.getCargo().getCommodityQuantity(ID));
            if(m!=null&&m.isIllegal(ID)&&!m.getMemoryWithoutUpdate().getBoolean(BOUGHT))fool(m.getFaction());
        }
        private void unprice(){
            if(priced!=null){
                priced.getCommodityData(ID).getPlayerDemandPriceMod().unmodify(PRICE);
                priced.getCommodityData(ID).getPlayerSupplyPriceMod().unmodify(PRICE);
            }
            priced=null;
        }
        /**
         * The game prices a good once per world. Each market's own price is put up as the player opens its tab, so the
         * open and the black market show, and pay, different prices for the same crate.
         */
        @Override public void reportSubmarketOpened(SubmarketAPI sub){
            unprice();
            MarketAPI m=sub==null?null:sub.getMarket();
            if(m==null||sub.getPlugin()==null||!sub.getPlugin().isOpenMarket()||fooled!=m.getFaction())return;
            m.getCommodityData(ID).getPlayerDemandPriceMod().modifyMult(PRICE,markup(sub.getTariff()),"Clean paperwork");
            // Buying back costs the same markup, so selling and buying back the same crates never pays.
            m.getCommodityData(ID).getPlayerSupplyPriceMod().modifyMult(PRICE,markup(sub.getTariff()),"Clean paperwork");
            priced=m;
        }
        @Override public void reportCargoScreenOpened(){}
        @Override public void reportPlayerLeftCargoPods(SectorEntityToken entity){}
        @Override public void reportPlayerNonMarketTransaction(PlayerMarketTransaction t,InteractionDialogAPI d){}
        @Override public void reportPlayerClosedMarket(MarketAPI m){returns.clear();expire();}
        @Override public void reportShownInteractionDialog(InteractionDialogAPI d){
            if(d==null||!(d.getInteractionTarget() instanceof CampaignFleetAPI f)||carried()<=0||!f.getFaction().isIllegal(ID))return;
            if(Math.random()>=SEEN_THROUGH)fool(f.getFaction());
            else{expire();patrol=f;crates=carried();}
        }
        @Override public void reportPlayerMarketTransaction(PlayerMarketTransaction t){
            try{trade(t);}
            catch(RuntimeException ex){Global.getLogger(Contraband.class).error("Rebels: could not settle a sale of Unmarked Cargo",ex);}
        }
        private void trade(PlayerMarketTransaction t){
            SubmarketAPI sub=t.getSubmarket();
            MarketAPI m=t.getMarket();
            if(sub==null||sub.getPlugin()==null||m==null)return;
            boolean black=sub.getPlugin().isBlackMarket();
            float sold=t.getQuantitySold(ID);
            // Taking back what this visit sold to the open market undoes a sale. Anything more is a purchase here.
            boolean open=sub.getPlugin().isOpenMarket();
            if(open)returns.sold(sold);
            float bought=t.getQuantityBought(ID);
            if((open?returns.beyond(bought):bought)>0){
                m.getMemoryWithoutUpdate().set(BOUGHT,true,REMEMBERS);
                if(fooled==m.getFaction())expire();
            }
            // In a free port the crate is as legal as anything else, and nobody asks for papers.
            if(sold<=0||!sub.getPlugin().isParticipatesInEconomy()||!black&&fooled!=m.getFaction())return;
            suspect(m,sub,sold,black?BLACK_SUSPICION:OPEN_SUSPICION,black);
        }

        private final java.util.List<Runnable> books=new java.util.ArrayList<>();
        /** The game files the sale in full on its own, before or after this, so the correction waits for the next frame. */
        private void suspect(MarketAPI m,SubmarketAPI sub,float sold,float share,boolean black){
            float value=sold*Global.getSettings().getCommoditySpec(ID).getBasePrice()*Global.getSettings().getFloat("economyPlayerTradeImpactMult")
                *(sector().getPlayerFleet().isTransponderOn()?1:Global.getSettings().getFloat("transponderOffMarketAwarenessMult"));
            SubmarketAPI street=black?sub:m.getSubmarket(Submarkets.SUBMARKET_BLACK);
            books.add(()->{move(sub,-value);if(street!=null)move(street,value*share);});
        }
        private static void move(SubmarketAPI sub,float by){
            var data=SharedData.getData().getPlayerActivityTracker().getPlayerTradeData(sub);
            data.setTotalPlayerTradeValue(Math.max(0,data.getTotalPlayerTradeValue()+by));
        }
        @Override public void advance(float dt){
            if(!books.isEmpty()){for(Runnable r:books)r.run();books.clear();}
            if(patrol!=null&&patrol.getMemoryWithoutUpdate().getBoolean(CargoScan.CONTRABAND_FOUND))caught=true;
            if((fooled!=null||patrol!=null)&&!sector().getCampaignUI().isShowingDialog())expire();
        }
        @Override public boolean runWhilePaused(){return true;}
        @Override public boolean isDone(){return false;}
    }
}
