package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.intel.events.*;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipCreator;
import com.fs.starfarer.api.ui.TooltipMakerAPI.TooltipLocation;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Set;
import static upa.Rebels.*;

/**
 * One war's report in Intel. Since the two-bar model a war reads as two bars a player takes in at a glance, both shown
 * 1:1 from Politics as a percentage: Control (0 government, 100 opposition) and Damage (how much the world suffers).
 * Each war still owns two instances, one per bar (ruin=false Control, ruin=true Damage), because saves hold both; the
 * Damage instance is hidden and drawn inside the Control entry, so the player sees one entry with two bars.
 */
public final class Dispatch extends BaseEventIntel {
    /**
     * Stage ids. Saves serialize a stage id by its enum name, so the retired 0-200/0-500 ids s0..s500 must never be
     * renamed or removed: an old save still names them until rescale() rebuilds its stages on the c/d ids below.
     */
    enum Phase { s0,s40,s100,s160,s200,s300,s400,s500, c0,c40,c50,c60,c100, d0,d25,d50,d75,d100 }
    /** Both bars run 0-100: the internal Politics values shown as a percentage. */
    static final int SCALE=100;
    /**
     * Design default: the Damage bar is drawn inside the Civil War entry and its own entry is hidden. If that renders
     * badly live, false is the fallback: two visible entries (Control, Damage), each with a one-line readout of the other.
     */
    static final boolean ONE_ENTRY=true;
    static final int[] CONTROL_MARKS={0,(int)Bars.GOVERNMENT_TERMS,(int)Bars.RISE,(int)Bars.OPPOSITION_TERMS,SCALE};
    static final int[] DAMAGE_MARKS={0,(int)Bars.DAMAGE_STEP,(int)(2*Bars.DAMAGE_STEP),(int)Bars.FRACTURE,(int)Bars.RUIN};
    String market, place, faction;
    Politics front;
    boolean ruin;
    static final String[] labels={"Supply lines open","Rationing","Factories damaged","Severe damage","Total ruin"};
    Dispatch(MarketAPI m, Politics v, boolean loss){
        market=m.getId();place=m.getName();faction=v.owner;front=v;ruin=loss;
        setMaxProgress(SCALE);
        stages();
        setProgress(value());
        for(int i=0;i<(loss?1:5);i++)addFactor(new Trend(i));
        sector().getIntelManager().addIntel(this,false);
    }
    /** Adds this bar's stage marks. Engine-free (no sector access), so the load migration can call it. */
    void stages(){
        for(int i:ruin?DAMAGE_MARKS:CONTROL_MARKS){
            Phase id=Phase.valueOf((ruin?"d":"c")+i);
            // The middle of the Control bar is the rising line; a small icon keeps it from crowding the 40/60 marks.
            addStage(id,i,i==0||i==SCALE?StageIconSize.LARGE:!ruin&&i==(int)Bars.RISE?StageIconSize.SMALL:StageIconSize.MEDIUM);
            EventStageData d=getDataFor(id);
            d.sendIntelUpdateOnReaching=false;d.showIconIfFirstStage=true;
            d.alwaysShowIconAtFullBrightness=!ruin;d.keepIconBrightWhenLaterStageReached=true;
        }
    }
    /**
     * Load migration from the retired display scales (Control 0-200, Damage 0-500) onto 0-100. Politics never
     * changed scale; only this entry's saved display state did: maxProgress, progress, the stage list and the points
     * on one-time rows. Idempotent: anything but a 200 or 500 maximum is left alone, and a migrated entry has 100.
     * Touches no engine state, so it is safe inside readResolve. Returns true when the entry changed.
     */
    boolean rescale(){
        int old=maxProgress;
        if(old!=200&&old!=500)return false;
        if(factors==null)factors=new ArrayList<>();
        for(EventFactor f:factors)if(f instanceof Shock)((Shock)f).rescale(old);
        progress=Math.max(0,Math.min(SCALE,Bars.rescale(progress,old)));
        maxProgress=SCALE;
        progressDeltaRemainder=0;
        if(stages==null)stages=new ArrayList<>();
        stages.clear();
        stages();
        // Marks already passed stay passed, so the first progress change after load does not replay them.
        for(EventStageData s:stages)s.wasEverReached=s.progress<=progress;
        if(!ruin){
            boolean momentum=false;
            for(EventFactor f:factors)if(f instanceof Trend&&((Trend)f).i==4)momentum=true;
            if(!momentum)factors.add(new Trend(4));
        }
        return true;
    }
    /** XStream calls this after restoring the fields; neither BaseEventIntel nor BaseIntelPlugin defines one. */
    protected Object readResolve(){
        rescale();
        return this;
    }
    int value(){return Bars.pct(ruin?front.damage:front.control);}
    static void publish(Politics v,String why){
        for(var item:sector().getIntelManager().getIntel(Dispatch.class)){
            Dispatch d=(Dispatch)item;
            if(d.front!=v||d.isEnding()||d.isEnded())continue;
            int delta=d.value()-d.getProgress();
            if(delta!=0)d.addFactor(new Shock(delta,why));
        }
    }
    /**
     * A story event (common front, recognition, leadership crisis, ...): one row on the Control bar, a line in the
     * movement's news, and an Intel update only when the player has a cell or network on the world, so distant wars
     * do not flood the message log. The row is added even when the bar did not move, because the event itself is
     * the news. Damage, if it moved, is synced silently under the same headline.
     */
    static void event(Politics v,String headline,String line){
        if(v==null||headline==null)return;
        State s=data();
        if(s!=null)s.note(line!=null?line:headline);
        for(var item:sector().getIntelManager().getIntel(Dispatch.class)){
            Dispatch d=(Dispatch)item;
            if(d.front!=v||d.isEnding()||d.isEnded())continue;
            int delta=d.value()-d.getProgress();
            if(d.ruin){
                if(delta!=0)d.addFactor(new Shock(delta,headline));
                continue;
            }
            d.post(new Event(delta,headline,line));
        }
    }
    /** Added by hand rather than addFactor, which would message the player for every world in the sector. */
    private void post(Event row){
        getFactors().add(row);
        setProgress(getProgress()+row.getProgress(this));
        if(audience())sendUpdateIfPlayerHasIntel(row,false);
    }
    /** The player has a cell or a network on this world. */
    boolean audience(){
        if(front.network)return true;
        MarketAPI m=sector().getEconomy().getMarket(market);
        return m!=null&&Underground.player(m)!=null;
    }
    /**
     * Daily battlefield reports from a local uprising. One row per heading accumulates the day's movement, so a
     * month of street fighting reads as a handful of dispatches instead of thirty notifications. Only the first
     * report under a heading notifies the player; later days update the same row silently.
     */
    static void field(Politics v,String why,String detail){
        if(v==null||why==null)return;
        for(var item:sector().getIntelManager().getIntel(Dispatch.class)){
            Dispatch d=(Dispatch)item;
            if(d.front!=v||d.isEnding()||d.isEnded())continue;
            int delta=d.value()-d.getProgress();
            if(delta==0)continue;
            // The damage bar only ever moves because of the fighting itself, whatever the headline.
            String label=d.ruin?"Fighting on the ground":why;
            Field row=null;
            for(var f:d.getFactors())
                if(f instanceof Field&&label.equals(((Field)f).label)&&!f.isExpired()){row=(Field)f;break;}
            if(row==null){
                d.addFactor(new Field(delta,label,detail));
            }else{
                row.renew(delta,detail);
                d.setProgress(d.getProgress()+delta);
            }
        }
    }
    static void close(Politics v){
        for(var item:new java.util.ArrayList<>(sector().getIntelManager().getIntel(Dispatch.class))){
            Dispatch d=(Dispatch)item;
            if(d.front==v&&!d.isEnding()&&!d.isEnded())d.endImmediately();
        }
    }
    /**
     * Month end: each bar first moves by exactly its monthly rows (what the player reads), then one row carries the
     * rest, which is only the month's random swing, so the rows and the bar always add up. WarNews turns that row
     * into something that happened.
     */
    static void month(MarketAPI m,Politics v){
        Dispatch hold=null,harm=null;
        for(var item:sector().getIntelManager().getIntel(Dispatch.class)){
            Dispatch d=(Dispatch)item;
            if(d.front!=v||d.isEnding()||d.isEnded())continue;
            d.setProgress(d.getProgress()+d.getMonthlyProgress());
            if(d.ruin)harm=d;else hold=d;
        }
        if(hold==null)return;
        int swing=hold.value()-hold.getProgress(),wreck=harm==null?0:harm.value()-harm.getProgress();
        WarNews.Told told=WarNews.month(m,v,swing,wreck);
        if(told==null){publish(v,"Fortunes of war");return;}
        if(wreck!=0)harm.addFactor(new Shock(wreck,wreck<0?"Repairs":told.story().wreck()?told.story().title():"Scattered fighting"));
        hold.post(new Story(swing,told));
    }
    // The constituency applies the same factors once, at month end.
    public void reportEconomyTick(int index){}
    protected void advanceImpl(float amount){
        // Fallback for the load migration in case readResolve was not called on this instance.
        rescale();
        super.advanceImpl(amount);
        MarketAPI m=sector().getEconomy().getMarket(market);
        if(!isEnding()&&!isEnded()&&(!front.war||data().worlds.get(market)!=front||!target(m)||!faction.equals(m.getFactionId())))endImmediately();
    }
    public boolean isHidden(){return super.isHidden()||ONE_ENTRY&&ruin;}
    public Set<String> getIntelTags(SectorMapAPI map){Set<String> s=super.getIntelTags(map);s.add("Rebels");s.add(faction);return s;}
    public SectorEntityToken getMapLocation(SectorMapAPI map){
        MarketAPI m=sector().getEconomy().getMarket(market);return m==null?null:m.getPrimaryEntity();
    }
    public float getBarXOffset(){return 22f;}
    public float getBarWidth(){return 700f;}
    protected String getName(){return place+(ruin?" - Damage":" - Civil War");}
    /** Flag of the government being fought; every icon of its war is painted from it. */
    String crest(){FactionAPI f=sector().getFaction(faction);return f==null?null:f.getCrest();}
    public String getIcon(){return ruin?WarIcons.damage(crest(),quarter(getProgress())):WarIcons.skull(crest());}
    public String getImageOverrideForStage(Object id){return ruin?getStageIconImpl(id):WarIcons.skull(crest());}
    public boolean isEventProgressANegativeThingForThePlayer(){return ruin;}
    public Color getBarColor(){return ruin?Misc.getNegativeHighlightColor():sector().getFaction(faction).getBaseUIColor();}
    static int n(Object id){return Integer.parseInt(id.toString().substring(1));}
    /** Index of a Damage mark (0-4): quarters of the bar. */
    static int quarter(int i){return Math.max(0,Math.min(4,Math.round(i/Bars.DAMAGE_STEP)));}
    protected String getStageIconImpl(Object id){
        int i=n(id);
        if(ruin)return WarIcons.damage(crest(),quarter(i));
        if(i==0)return crest();
        if(i==SCALE)return front.portrait;
        if(i==(int)Bars.RISE)return WarIcons.skull(crest());
        return WarIcons.split(crest(),i<Bars.RISE);
    }
    String detail(int i){
        if(ruin)return labels[quarter(i)]+". "+switch(quarter(i)){
            case 0 -> "Trade is still getting through.";
            case 1 -> "Each full quarter of the bar costs five accessibility points.";
            case 2 -> "Industry output falls by one, and by two at the top of the bar.";
            case 3 -> "A rebel victory here brings Independence with heavy damage. "+helpLine()+collapseWarning();
            default -> collapseWarning();
        }+" A full relief delivery lowers Damage by "+Shipments.number(Politics.RELIEF)+" points.";
        if(i<=0)return "The government has the rebels cornered. If they can't put fighters on the street, the movement here is finished.";
        if(i<Bars.RISE)return "The government has the upper hand. "+(p!=null&&p.on("groundWar")&&p.on("finalBattle")?"A failed uprising costs the rebels 20% Control and a failed assault underground costs the government as much. ":"")+"If this is below 40% when time runs out, the government wins.";
        if(i==(int)Bars.RISE)return "From here up, the rebels can rise in the open. A Reform movement that never armed can negotiate instead.";
        if(i<SCALE)return "The rebels have the upper hand. When time runs out, 40% or more brings Reform, and 60% or more brings Independence to a movement that is fighting for it.";
        return "The rebels are close to winning. A victory in battle brings Reform or Independence.";
    }
    private String helpLine(){
        String help=RuinWarning.help(sector().getEconomy().getMarket(market));
        return help.isEmpty()?"":help+" ";
    }
    String collapseWarning(){
        return "If the opposition wins while Damage is at 100%, the world is decivilized. Capitals and other protected worlds break away or stay with their owner instead.";
    }
    public TooltipCreator getStageTooltipImpl(Object id){
        return new BaseFactorTooltip(){public void createTooltip(TooltipMakerAPI t,boolean ex,Object p){
            int at=n(id);
            if(!ruin&&(at==0||at==SCALE)){
                // The two ends of the bar are the two sides, so they say what each is fighting for.
                boolean ind=com.fs.starfarer.api.impl.campaign.ids.Factions.INDEPENDENT.equals(faction);
                t.addTitle((at==SCALE?front.leader:ind?"Government":sector().getFaction(faction).getDisplayName())+" Victory");
                t.addPara(at==0?WarGoals.government(faction,power(faction),place,!WarIcons.DIKTAT.equals(crest()))
                    :WarGoals.opposition(front.leader,faction,power(faction),place,"Reform".equals(front.platform),front.coalition),10);
                t.addPara(at==0?"At 0% Control the rebels are cornered. If they can't put fighters on the street, the movement here is finished."
                    :"At 100% Control the government is close to falling. Winning the battle then brings Reform or Independence.",Misc.getGrayColor(),10);
                return;
            }
            t.addPara(place+"   "+(ruin?"Damage ":"Control ")+n(id)+"%",Misc.getHighlightColor(),0);
            t.addPara(detail(n(id)),7);
            t.addPara(ruin?"Damage runs from 0% to 100%. It recedes 4% a month once the war is over."
                :"Control runs from 0% (government) to 100% (rebels). During an uprising the bar follows the objectives held. Between battles, you can move it by delivering aid. If the war is still going after "+Bars.TIME_LIMIT+" months, this bar decides how it ends.",7);
        }};
    }
    /** The highest mark at or below the bar, so exactly one stage carries the narrative text. */
    int mark(int value){
        int best=0;
        for(EventStageData s:getStages())if(s.progress<=value&&s.progress>best)best=s.progress;
        return best;
    }
    public void addStageDescriptionText(TooltipMakerAPI t,float w,Object id){
        int i=getProgress();
        if(n(id)!=mark(i))return;
        if(ruin){
            t.addPara(labels[quarter(mark(i))]+" on "+place,Misc.getHighlightColor(),0);
            t.addPara(switch(quarter(mark(i))){
                case 0 -> "The port remains open. Merchants are watching the approaches for signs of trouble.";
                case 1 -> "Imports are being rationed, and captains are complaining about delays at the freight terminals.";
                case 2 -> "The factories are running short of materials and have started cancelling shifts.";
                case 3 -> "The docks are full of families trying to leave, and some districts have stopped taking orders from the capital. "+helpLine()+collapseWarning();
                default -> "The government has lost contact with most of its districts. "+collapseWarning();
            },6);
            if(front.losses>0)t.addPara("Confirmed shipping and combat losses total "+front.losses+" fleet points.",6);
        }else{
            if(front.grievance!=null)t.addPara(front.grievance,6);
            t.addPara(front.cause+" at "+place,Misc.getHighlightColor(),0);
            t.addPara(front.leader+(front.coalition?" leads a common front of reformers and separatists.":" wants "+("Reform".equals(front.platform)?"a new charter.":"a break with "+power(faction)+".")),6);
            if(front.sponsor!=null)t.addPara("The rebels are "+(front.sponsor.equals(front.recognized)?"recognized":"quietly supplied")+" by "+power(front.sponsor)+".",5);
            if(front.ally!=null)t.addPara("The administration is backed by "+power(front.ally)+".",5);
            t.addPara(front.defected?"The local reserves have gone over to the rebels.":i>=Bars.OPPOSITION_TERMS?"Government forces are pulling back to the areas they still hold.":i<Bars.GOVERNMENT_TERMS?"Security forces are hunting the rebels' leaders.":"Neither side is clearly winning.",6);
        }
    }
    /** "Month 7 of 18": the war's clock, read the same way on both bars. */
    String clock(){return "Month "+Math.max(0,Math.min(Bars.TIME_LIMIT,front.age))+" of "+Bars.TIME_LIMIT;}
    /** The other bar of the same war, or null once it has closed. */
    Dispatch partner(){
        for(var item:sector().getIntelManager().getIntel(Dispatch.class)){
            Dispatch d=(Dispatch)item;
            if(d!=this&&d.front==front&&d.ruin!=ruin&&!d.isEnding()&&!d.isEnded())return d;
        }
        return null;
    }
    public void afterStageDescriptions(TooltipMakerAPI main){
        main.addPara(clock()+". If the war is still going at the time limit, Control decides it: under 40% Government victory, 40% or more Reform, 60% or more Independence for a movement that is fighting for it.",Misc.getGrayColor(),10);
        Dispatch other=partner();
        if(ruin){
            // Only reachable in the two-entry fallback: the Control readout the player would otherwise switch for.
            if(other!=null)main.addPara("Control %s. See the Civil War entry.",6,Misc.getHighlightColor(),other.getProgress()+"%");
            return;
        }
        var world=sector().getEconomy().getMarket(market);
        if(world!=null){String scarce=WarEconomy.shortages(world,front);
            if(!scarce.isEmpty())main.addPara("Scarce on "+place+": "+scarce+".",6);}
        if(other==null)return;
        if(!ONE_ENTRY){
            main.addPara("Damage %s: "+labels[quarter(other.mark(other.getProgress()))]+". See the Damage entry.",6,Misc.getHighlightColor(),other.getProgress()+"%");
            return;
        }
        other.drawBar(main);
    }
    /**
     * Draws this (Damage) entry's bar, marks, progress marker, narrative and monthly drivers into another entry's
     * description, the way BaseEventIntel.createLargeDescription draws its own bar.
     */
    void drawBar(TooltipMakerAPI main){
        main.addSectionHeading("Damage  "+getProgress()+"%",Alignment.MID,20f);
        float x=getBarXOffset();
        EventProgressBarAPI bar=main.addEventProgressBar(this,100f);
        if(x!=0){
            bar.getPosition().setXAlignOffset(x);
            main.addSpacer(0f).getPosition().setXAlignOffset(-x);
        }
        for(EventStageData s:getStages()){
            if(s.progress<=0&&!s.showIconIfFirstStage)continue;
            EventStageDisplayData data=createDisplayData(s.id);
            UIComponentAPI marker=main.addEventStageMarker(data);
            float off=bar.getXCoordinateForProgress(s.progress)-bar.getPosition().getX()+x;
            marker.getPosition().aboveLeft(bar,data.downLineLength).setXAlignOffset(off-data.size/2f-1);
            TooltipCreator tc=getStageTooltip(s.id);
            if(tc!=null)main.addTooltipTo(tc,marker,TooltipLocation.LEFT,false);
        }
        UIComponentAPI now=main.addEventProgressMarker(this);
        float off=bar.getXCoordinateForProgress(getProgress())-bar.getPosition().getX();
        now.getPosition().belowLeft(bar,-getBarProgressIndicatorHeight()*.5f-2).setXAlignOffset(off-getBarProgressIndicatorWidth()/2-1);
        main.addSpacer(10f);
        main.addSpacer(10f);
        for(EventStageData s:getStages())addStageDescriptionWithImage(main,s.id);
        StringBuilder drivers=new StringBuilder();
        for(EventFactor f:getFactors()){
            if(f.isExpired()||!f.shouldShow(this)||f.getDesc(this)==null)continue;
            if(drivers.length()>0)drivers.append(";  ");
            drivers.append(f.getDesc(this)).append(' ').append(f.getProgressStr(this)).append(f.isOneTime()?"":" a month");
        }
        if(drivers.length()>0)main.addPara("Damage this month: "+drivers+".",Misc.getGrayColor(),6);
    }
    /** Intel list and update lines: an update carries the row that caused it; the list shows both bars and the clock. */
    protected void addBulletPoints(TooltipMakerAPI info,IntelInfoPlugin.ListInfoMode mode,boolean isUpdate,Color tc,float initPad){
        if(addEventFactorBulletPoints(info,mode,isUpdate,tc,initPad))return;
        Dispatch other=partner();
        int harm=ruin?getProgress():other==null?Bars.pct(front.damage):other.getProgress();
        int hold=ruin?(other==null?Bars.pct(front.control):other.getProgress()):getProgress();
        info.addPara("Control %s   Damage %s   "+clock(),initPad,tc,Misc.getHighlightColor(),hold+"%",harm+"%");
    }
    static String power(String id){return id==null?"none":sector().getFaction(id).getDisplayNameWithArticle();}
    static class Shock extends BaseOneTimeFactor {
        String label;
        Shock(int points,String why){super(points);label=why;}
        public String getDesc(BaseEventIntel intel){return label;}
        /** Load migration: points saved on an old 0-oldMax display scale, onto the 0-100 bar. */
        void rescale(int oldMax){points=Bars.rescale(points,oldMax);}
    }
    /**
     * A story event on the Control bar. The row stays visible for the usual month even when the bar did not move,
     * and its update reads the one-line notice rather than a bare headline.
     */
    static class Event extends Shock {
        String line;
        Event(int points,String headline,String line){super(points,headline);this.line=line;}
        public boolean shouldShow(BaseEventIntel intel){return !isExpired();}
        public void addBulletPointForOneTimeFactor(BaseEventIntel intel,TooltipMakerAPI info,Color tc,float initPad){
            // The headline alone: the message log is no place to read a report. The row's tooltip has the rest.
            if(points==0)info.addPara(Words.literal(label),initPad,tc,tc);
            else info.addPara(Words.literal(label)+"   Control %s",initPad,tc,getProgressColor(intel),getProgressStr(intel));
        }
        public TooltipCreator getMainRowTooltip(BaseEventIntel intel){
            if(line==null||line.isEmpty())return null;
            return new BaseFactorTooltip(){public void createTooltip(TooltipMakerAPI t,boolean ex,Object p){
                t.addPara(line,0);
            }};
        }
    }
    /** The month's war event: what happened, what it does to the planet, and what it did to the rebels' stores. */
    static class Story extends Event {
        String effect,gains;
        Story(int points,WarNews.Told told){super(points,told.story().title(),told.line());effect=told.effect();gains=told.gains();}
        public Color getDescColor(BaseEventIntel intel){return Misc.getTextColor();}
        public TooltipCreator getMainRowTooltip(BaseEventIntel intel){
            return new BaseFactorTooltip(){public void createTooltip(TooltipMakerAPI t,boolean ex,Object p){
                t.addPara(line,0);
                if(!effect.isEmpty())t.addPara(effect,Misc.getHighlightColor(),10);
                if(!gains.isEmpty())t.addPara(gains,10);
            }};
        }
    }
    /** Accumulated battlefield movement under one heading, with the latest field report as its tooltip. */
    static class Field extends Shock {
        String detail;
        Field(int points,String why,String detail){super(points,why);this.detail=detail;}
        // Keeps the row alive while the fighting continues, then lets it expire like any one-time factor.
        void renew(int delta,String latest){
            points+=delta;
            if(latest!=null)detail=latest;
            timestamp=sector().getClock().getTimestamp();
        }
        public TooltipCreator getMainRowTooltip(BaseEventIntel intel){
            if(detail==null||detail.isEmpty())return null;
            return new BaseFactorTooltip(){public void createTooltip(TooltipMakerAPI t,boolean ex,Object p){
                t.addPara(detail,0);
            }};
        }
    }
    /** The Momentum row's monthly push, read from the rule itself (Politics.momentum). */
    static int momentum(Politics v){return v.momentum();}
    /** Politics.drift() parts are in the retired 0-200 units and move Control by half; rounded half away from zero. */
    static int half(int drift){return drift<0?-Math.round(-drift/2f):Math.round(drift/2f);}
    /**
     * A monthly row, in bar percent. Control (ruin=false): 0 Low loyalty (opposition share), 1 Security forces, 2 Foreign backing, 3 Common
     * front and local command, 4 Momentum. Damage (ruin=true, index 0): wartime disruption, which is the steady part
     * of Politics.step's monthly damage (wear()/5 plus half the momentum push); the random part lands on "Fortunes
     * of war". Index 4 is new with the two-bar model; rescale() adds it to saved entries.
     */
    static class Trend extends BaseEventFactor {
        int i;
        Trend(int index){i=index;}
        public int getProgress(BaseEventIntel intel){
            Dispatch d=(Dispatch)intel;
            if(!d.front.war)return 0;
            var world=sector().getEconomy().getMarket(d.market);
            if(world!=null&&Uprising.engaged(world))return 0;
            if(!d.ruin&&(d.front.control<=0||d.front.control>=100))return 0;
            if(d.ruin)return d.front.wear()/5+Math.abs(momentum(d.front))/2;
            return i==4?momentum(d.front):half(d.front.part(i));
        }
        public String getDesc(BaseEventIntel intel){
            return ((Dispatch)intel).ruin?"Wartime disruption":new String[]{"Low loyalty","Security forces","Foreign backing","Common front and local command","Momentum"}[i];
        }
        public TooltipCreator getMainRowTooltip(BaseEventIntel intel){
            return new BaseFactorTooltip(){public void createTooltip(TooltipMakerAPI t,boolean ex,Object p){
                t.addPara(((Dispatch)intel).ruin?"Sustained fighting damages infrastructure. Foreign backers on either side prolong it, and a lopsided war adds more."
                    :new String[]{
                        "Low Loyalty moves the bar toward the rebels each month; high Loyalty lets the government gain.",
                        "Stable government strengthens the security forces; unrest weakens them.",
                        "A foreign backer of the rebels moves the bar 2% a month toward it; a foreign ally of the government moves it 2% back.",
                        "A common front, local reserves that defected and your own network each add to the rebels' monthly gains.",
                        "The side holding most of the world keeps gaining: "+Bars.MOMENTUM+"% a month while Control is under "+(int)Bars.MOMENTUM_LOW+"% or over "+(int)Bars.MOMENTUM_HIGH+"%."}[i],0);
            }};
        }
    }
}
