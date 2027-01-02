package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import exerelin.campaign.intel.groundbattle.GroundUnit;
import exerelin.campaign.intel.groundbattle.IndustryForBattle;
import exerelin.campaign.intel.groundbattle.plugins.MarketMapDrawer;
import java.awt.Color;
import java.util.*;
import org.lwjgl.opengl.GL11;

/**
 * Draws one air run over the battle map: the approach, a dogfight when enemy fighters come up to meet it, fire from
 * the ground, bombs or guns, and any aircraft shot down, which catches fire and holds its line until it hits the ground. The result was settled when the run was ordered; this only
 * shows it. Distances are in map units, y down, scaled with the map's own cards.
 */
final class AirShow {
    private static final float SPEED=205, FALL=.62f, BURN=1.45f, LEAD=62, TAIL=2.4f;
    /** Each aircraft's place in the flight: to the side, and behind the leader. */
    private static final float[][] PLACE={{0,0},{-27,-24},{27,-24}};
    private static final Color FLASH=new Color(255,235,190), GLOW=new Color(255,140,55), EMBER=new Color(255,150,60),
        SOOT=new Color(36,33,31), DUST=new Color(120,98,76), SHELL=new Color(255,128,64);
    /** The Broadsword's own Light Machine Gun, from the game's lightmg.wpn and lightmg_shot.proj: flash, streak, core. */
    private static final Color MUZZLE=new Color(255,240,165), STREAK=new Color(240,220,220), CORE=new Color(245,245,245);

    /** Nexerelin's map with a run drawn above its cards. Orders dropped on it behave as the battle says. */
    static MarketMapDrawer map(LocalBattle battle,CustomPanelAPI outer,float width){
        return new Map_(battle,outer,width);
    }
    private static final class Map_ extends MarketMapDrawer {
        final LocalBattle battle;
        @Override public void init(){
            super.init();
            ((Panel)panelPlugin).marks=GroundMarks.add(battle,panel);
        }
        Map_(LocalBattle battle,CustomPanelAPI outer,float width){
            super(battle,outer,width);this.battle=battle;
            // The parent builds its own panel first; nothing has been put in it yet, so ours simply takes its place.
            panelPlugin=new Panel(this,battle);
            panel=outer.createCustomPanel(width,width/2,panelPlugin);
        }
        @Override protected void processUnitMove(GroundUnit unit,IndustryForBattle dest){
            if(battle.commandable()&&!battle.allowPlayerJoin())BattleOrders.move(battle,unit,dest,battle.getLastUIAPI());
            else super.processUnitMove(unit,dest);
        }
    }
    private static final class Panel extends MarketMapDrawer.MarketMapPanelPlugin {
        final LocalBattle battle;
        PositionAPI at;
        AirShow show;
        GroundMarks marks;
        boolean broken, started;
        Panel(MarketMapDrawer map,LocalBattle battle){super(map);this.battle=battle;}
        @Override public void positionChanged(PositionAPI p){super.positionChanged(p);at=p;}
        @Override public void advance(float amount){
            super.advance(amount);
            if(broken||at==null)return;
            try{
                if(show==null)show=AirShow.of(battle,at.getWidth(),at.getHeight());
                if(show==null||!started&&!inView())return;
                started=true;
                if(!show.step(Math.min(.1f,amount)))show=null;
            }catch(RuntimeException ex){fail(ex);}
        }
        @Override public void render(float alpha){
            super.render(alpha);
            if(marks!=null)marks.render(at,alpha);
            if(broken||show==null||!started||at==null)return;
            GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
            try{show.draw(at.getX(),at.getY(),alpha);}
            catch(RuntimeException ex){fail(ex);}
            finally{GL11.glPopAttrib();}
        }
        /**
         * The map sits at the end of a long page, so a run waits until its site has been scrolled into sight. The
         * lower part of the intel screen is the game's own filter buttons.
         */
        private boolean inView(){
            float y=at.getY()+at.getHeight()-show.ty, screen=Global.getSettings().getScreenHeight();
            return y>screen*.31f&&y<screen-60;
        }
        /** A picture that cannot be drawn must never take the battle screen with it. */
        private void fail(RuntimeException ex){
            broken=true;show=null;
            LocalBattle.LOG.error("Rebels: the air run could not be shown",ex);
        }
    }

    /** A site that shoots at this run; {@code heavy} for Heavy Batteries, whose shells can be followed across the map. */
    /** {@code covers}: a defensive building, whose guns reach the whole map. Troops with heavy weapons only fire overhead. */
    record Gun(float x,float y,boolean heavy,boolean covers){Gun(float x,float y,boolean heavy){this(x,y,heavy,heavy);}}
    private record Hit(int craft,float along,float side,float released,float lands,float turn,float size){}
    /** A shell on its way from the ground to a burst among the aircraft. */
    private record Flak(float at,float x,float y,float size,float turn,float fromX,float fromY,float flight,boolean heavy){}
    /** An aircraft shot down: when, where, and the heading it keeps all the way to the ground. */
    private record Loss(float hit,float x,float y,float dx,float dy,float reach){float crash(){return hit+BURN;}}
    /** One round fired in a dogfight. */
    private record Round(float at,float x,float y,float toX,float toY,float flight){}
    private record Cue(float at,String sound,float pitch,float volume){}

    /** Seconds a dogfight holds up the run, how far short of the target it starts, and the fighters' speed and turning. */
    private static final float FIGHT=3.5f, SHORT=188, CHASE=235, TURN=4.7f, STEP=1/60f;

    private final AirWing.Pass pass;
    private final float w,h,k,tx,ty,c,s,run,meet,fight,ends,leaves;
    private final boolean launched, landing;
    private final int[] slot;
    private final float[][] loops;
    private final List<Hit> hits=new ArrayList<>();
    private final List<Flak> flak=new ArrayList<>();
    private final List<Round> rounds=new ArrayList<>();
    private final Loss[] losses=new Loss[AirRules.FLIGHT], beaten=new Loss[AirRules.FLIGHT];
    /** Where each fighter that met the run is, sixty times a second: x, y, how hard it is turning, its size. */
    private final List<List<float[]>> tracks=new ArrayList<>();
    private final List<Cue> cues=new ArrayList<>();
    private int cue;
    private float t;
    private final SpriteAPI ship, foe, flash=sprite("air_flash"), fire=sprite("air_fire"), smoke=sprite("air_smoke"), glow=sprite("air_glow"),
        round=sprite("air_round"), streak=sprite("air_streak"), core=sprite("air_core"), bomb=sprite("air_bomb"), shell=sprite("air_shell"), ring=sprite("air_ring");
    private float ox,oy,alpha;

    /** The run waiting to be shown, or null when there is none or its site is gone. The older of the two sides' runs goes first. */
    static AirShow of(LocalBattle b,float w,float h){
        if(b.getOutcome()!=null)return null;
        AirWing.Pass p=null;
        for(AirWing side:new AirWing[]{b.wing(),b.guard()})
            if(side.last!=null&&side.last.showable(b.getTurnNum())&&(p==null||side.last.day<p.day))p=side.last;
        if(p==null)return null;
        IndustryForBattle target=null;
        for(IndustryForBattle site:b.getIndustries())
            if(site.getIndustry().getId().equals(p.site)&&site.getGraphicalPosOnMap()!=null)target=site;
        if(target==null)return null;
        IndustryForBattle ours=b.strongholdSite(), theirs=b.airbaseSite();
        List<Gun> guns=new ArrayList<>();
        for(IndustryForBattle g:b.gunners(p.theirs!=b.localAttacker(),target)){
            var at=g.getGraphicalPosOnMap();
            if(at!=null)guns.add(new Gun(at.x,at.y,AirRun.batteries(g),g!=target||AirRun.defenses(g)));
        }
        return new AirShow(p,target.getGraphicalPosOnMap().x,target.getGraphicalPosOnMap().y,
            home(p.theirs?theirs:ours,target),home(p.theirs?ours:theirs,null),guns,w,h);
    }
    /** Aircraft launch from their base when it is on the map. A run against the base itself has to come from outside. */
    private static float[] home(IndustryForBattle base,IndustryForBattle target){
        if(base==null||base==target||base.getGraphicalPosOnMap()==null)return null;
        return new float[]{base.getGraphicalPosOnMap().x,base.getGraphicalPosOnMap().y};
    }

    AirShow(AirWing.Pass p,float x,float y,float[] from,float[] foeFrom,List<Gun> guns,float w,float h){
        pass=p;this.w=w;this.h=h;k=MarketMapDrawer.getIndustryPanelSizeMult()/.6f;
        ship=p.ship==null?sprite(p.bombs?"air_warthog":"air_broadsword"):file(p.ship);
        foe=p.foe==null?sprite("air_broadsword"):file(p.foe);
        tx=x;ty=y;
        launched=from!=null;landing=foeFrom!=null;
        if(launched){
            float dx=x-from[0], dy=y-from[1], d=Math.max(1,(float)Math.hypot(dx,dy));
            c=dx/d;s=dy/d;run=d/k;
        }else{
            // In from the wider side of the map, sloping toward the nearer edge, so there is room to see them come.
            float slope=y<h/2?-.27f:.27f, len=(float)Math.hypot(.963,slope);
            c=(x>=w/2?.963f:-.963f)/len;s=slope/len;
            float open=c>0?x:w-x;
            run=(open+70*k)/Math.abs(c)/k;
        }
        Random r=new Random(p.seed^0x5DEECE66DL);
        // Who flies where in the flight changes from run to run.
        slot=new int[]{0,1,2};
        for(int i=2;i>0;i--){int j=r.nextInt(i+1), was=slot[i];slot[i]=slot[j];slot[j]=was;}
        if(p.flown<3){slot[0]=0;slot[1]=1+r.nextInt(2);}
        fight=p.foes>0?FIGHT:0;
        meet=p.foes>0?Math.max(.35f,(run-SHORT)/SPEED):Float.MAX_VALUE;
        loops=new float[p.flown][];
        for(int n=0;n<p.flown;n++)loops[n]=loop(n,r);
        float over=run/SPEED;
        if(p.foes>0)dogfight(foeFrom,r);

        boolean heavy=false, cover=false;
        for(Gun g:guns){heavy|=g.heavy;cover|=g.covers;}
        List<Integer> doomed=new ArrayList<>();
        for(int n=0;n<p.flown;n++)if((p.down&~p.duel&1<<n)!=0){
            // Guns at the target fire late; those that cover the whole map can hit an aircraft anywhere on the way in.
            float late=run-150+r.nextFloat()*34, early=Math.max(p.foes>0?SPEED*(meet+.25f):0,120);
            float hit=clock(Math.max(.45f,((cover&&early<late?early+r.nextFloat()*(late-early):late)-at(n)[1])/SPEED));
            losses[n]=down(runner(n,hit),heading(n,hit),hit);
            doomed.add(n);
        }
        if(p.bombs)for(int n=0;n<p.flown;n++)for(int i=0;i<4;i++){
            float d=-66+i*40+r.nextFloat()*8-4, lands=(run+d-at(n)[1])/SPEED+.24f+(r.nextFloat()-.5f)*.04f;
            hit(n,d,r.nextFloat()*10-5,lands,FALL,r,.88f+r.nextFloat()*.27f);
        }else for(int n=0;n<p.flown;n++)for(float d=-88;d<84;d+=7.5f){
            // Rounds strike a fixed distance ahead, so the line of hits runs forward with the fighter.
            hit(n,d,(r.nextBoolean()?4:-4)+r.nextFloat()*4-2,(run+d-LEAD-at(n)[1])/SPEED,.11f,r,1);
        }
        for(Gun g:guns)if(g.heavy)battery(g,over,r);else light(g,over,r);
        for(int n:doomed){
            Loss l=losses[n];
            Gun by=guns.isEmpty()?new Gun(tx,ty,false):guns.get(0);
            for(Gun g:guns)if(g.heavy)by=g;
            fire(by,l.hit-.02f,l.x+3*k,l.y+2*k,by.heavy?1:1.2f,r);
        }
        leaves=clock(over+toEdge(tx,ty,c,s)/k/SPEED);
        float last=leaves+.6f;
        for(Hit x1:hits)last=Math.max(last,x1.lands+1.6f);
        for(Loss[] side:new Loss[][]{losses,beaten})for(Loss l:side)if(l!=null)last=Math.max(last,l.crash()+TAIL);
        for(List<float[]> track:tracks)last=Math.max(last,track.size()*STEP);
        ends=last;
        sounds(r);
        t=p.shown;
        while(cue<cues.size()&&cues.get(cue).at<t)cue++;
    }
    private float[] at(int n){return PLACE[slot[n]];}
    /** From the time a run would take by itself to the time it takes with a dogfight on the way. */
    private float clock(float straight){return straight<meet?straight:straight+fight;}
    private void hit(int n,float along,float side,float lands,float flight,Random r,float size){
        float turn=r.nextFloat()*360;
        // Nothing lands before the aircraft are here, or before they are through the enemy fighters.
        if(lands-flight<.05f||pass.foes>0&&lands<meet)return;
        float late=clock(lands);
        if(losses[n]==null||late-flight<losses[n].hit)hits.add(new Hit(n,along,side,late-flight,late,turn,size));
    }
    private Loss down(float[] at,float[] heading,float hit){
        // It comes down on the map even when it is hit near an edge.
        float room=toEdge(at[0],at[1],heading[0],heading[1])/k-30;
        return new Loss(hit,at[0],at[1],heading[0],heading[1],Math.min(SPEED*BURN*.86f,Math.max(60,room)));
    }
    /** Map distance from a point to the frame along a heading. */
    private float toEdge(float x,float y,float dx,float dy){
        float a=Math.abs(dx)<.001f?Float.MAX_VALUE:(dx>0?w-x:x)/Math.abs(dx), b=Math.abs(dy)<.001f?Float.MAX_VALUE:(dy>0?h-y:y)/Math.abs(dy);
        return Math.max(0,Math.min(a,b));
    }

    // ---- Fire from the ground ----
    /** Quick bursts around the flight near the target. Ground Defenses open up as soon as anything is on the map, more thinly. */
    private void light(Gun g,float over,Random r){
        if(g.covers)for(float when=.95f+r.nextFloat()*.2f;when<over-1.24f;when+=.26f+r.nextFloat()*.16f){
            if(pass.foes>0&&when>meet-.35f&&when<meet+.3f)continue;
            float real=clock(when);
            float[] q=runner(r.nextInt(Math.max(1,pass.flown)),real);
            fire(g,real,q[0]+(r.nextFloat()*76-40)*k,q[1]+(r.nextFloat()*68-36)*k,.65f+r.nextFloat()*.35f,r);
        }
        for(int i=0;i<17;i++){
            float when=clock(Math.max(.2f,over-1.24f)+i*.088f+(r.nextFloat()-.5f)*.06f);
            float[] q=runner(r.nextInt(Math.max(1,pass.flown)),when);
            fire(g,when,q[0]+(r.nextFloat()*64-34)*k,q[1]+(r.nextFloat()*56-30)*k,.7f+r.nextFloat()*.4f,r);
        }
    }
    /** Heavy Batteries take their time and start as soon as anything is on the map. They hold fire while their own fighters are in the way. */
    private void battery(Gun g,float over,Random r){
        for(float when=.95f+r.nextFloat()*.2f;when<over+.5f;when+=.5f+r.nextFloat()*.22f){
            if(pass.foes>0&&when>meet-.35f&&when<meet+.3f)continue;
            float real=clock(when);
            float[] q=runner(r.nextInt(Math.max(1,pass.flown)),real);
            double a=r.nextFloat()*Math.PI*2;float off=(34+r.nextFloat()*26)*k;
            fire(g,real,q[0]+(float)Math.cos(a)*off,q[1]+(float)Math.sin(a)*off,.85f+r.nextFloat()*.3f,r);
        }
    }
    private void fire(Gun g,float when,float x,float y,float size,Random r){
        float fx=g.x+(r.nextInt(3)*29-72)*k, fy=g.y+(r.nextFloat()*10-28)*k, d=(float)Math.hypot(x-fx,y-fy)/k;
        flak.add(new Flak(when,x,y,size,r.nextFloat()*360,fx,fy,Math.max(g.heavy?.24f:.16f,d/(g.heavy?1050:900)),g.heavy));
    }

    // ---- The dogfight ----
    /** Two turns an aircraft flies while the run is held up, back to its own place in the flight. */
    private float[] loop(int n,Random r){
        float size=50+r.nextInt(3)*5+(slot[n]==0?5:0), first=slot[n]==1?-1:slot[n]==2?1:r.nextBoolean()?1:-1;
        float along=SPEED*(pass.foes>0?meet:0)+at(n)[1]-run;
        if(!clear(n,along,first,size))first=-first;
        return new float[]{size,first,r.nextBoolean()&&clear(n,along,-first,size)?-first:first};
    }
    private boolean clear(int n,float along,float side,float size){
        float[] q=spot(n,along,side*2*size);
        return q[0]>18*k&&q[0]<w-18*k&&q[1]>18*k&&q[1]<h-18*k;
    }
    /** Settles who is behind whom and who hits whom, and when. The outcome itself was rolled with the run. */
    private void dogfight(float[] home,Random r){
        float[] hitAt=new float[AirRules.FLIGHT], foeAt=new float[AirRules.FLIGHT];
        Arrays.fill(hitAt,Float.MAX_VALUE);Arrays.fill(foeAt,Float.MAX_VALUE);
        List<int[]> falls=new ArrayList<>();
        for(int n=0;n<pass.flown;n++)if((pass.duel&1<<n)!=0)falls.add(new int[]{0,n});
        for(int n=0;n<pass.foes;n++)if((pass.foesDown&1<<n)!=0)falls.add(new int[]{1,n});
        Collections.shuffle(falls,r);
        for(int i=0;i<falls.size();i++){
            float when=meet+FIGHT*(.34f+.56f*(i+.2f+.6f*r.nextFloat())/falls.size());
            (falls.get(i)[0]==0?hitAt:foeAt)[falls.get(i)[1]]=when;
        }
        for(int i=0;i<pass.foes;i++)tracks.add(chase(i,home,hitAt,foeAt[i],r));
        for(int n=0;n<pass.flown;n++)if(hitAt[n]<Float.MAX_VALUE)losses[n]=down(runner(n,hitAt[n]),heading(n,hitAt[n]),hitAt[n]);
        for(int n=0;n<pass.foes;n++)if(foeAt[n]<Float.MAX_VALUE){float[] q=track(n,foeAt[n]);beaten[n]=down(q,new float[]{q[4],q[5]},foeAt[n]);}
        // Every kill has a burst behind it, from whoever is best placed for the shot. The rest is fire that misses.
        for(int n=0;n<pass.flown;n++)if(losses[n]!=null)kill(losses[n],false,r);
        for(int n=0;n<pass.foes;n++)if(beaten[n]!=null)kill(beaten[n],true,r);
        for(int side=0;side<2;side++)for(int n=0;n<(side==0?pass.flown:pass.foes);n++)
            for(float when=meet-.3f+r.nextFloat()*.3f;when<meet+FIGHT-.2f;when+=.32f+r.nextFloat()*.3f){
                float[] q=flyer(side==1,n,when);
                if(q==null||!aims(side==1,q,when))continue;
                for(int i=0;i<4;i++){float[] g=flyer(side==1,n,when+i*.055f);if(g!=null)shoot(when+i*.055f,g,g[0]+g[4]*210*k,g[1]+g[5]*210*k);}
                cues.add(new Cue(when,"upa_air_guns",.95f+r.nextFloat()*.15f,.42f));
            }
    }
    /** x, y, turning, size and heading of an aircraft on either side, or null once it is hit. */
    private float[] flyer(boolean foes,int n,float when){
        Loss l=(foes?beaten:losses)[n];
        if(l!=null&&when>=l.hit)return null;
        if(foes)return track(n,when);
        float[] q=runner(n,when), d=heading(n,when);
        return new float[]{q[0],q[1],0,1,d[0],d[1]};
    }
    private boolean aims(boolean foes,float[] q,float when){
        for(int n=0;n<(foes?pass.flown:pass.foes);n++){
            float[] o=flyer(!foes,n,when);
            if(o==null)continue;
            float dx=o[0]-q[0], dy=o[1]-q[1], d=(float)Math.hypot(dx,dy);
            if(d>20*k&&d<210*k&&(dx*q[4]+dy*q[5])/d>.93f)return true;
        }
        return false;
    }
    private void kill(Loss l,boolean foes,Random r){
        int best=-1;float most=-9;
        for(int n=0;n<(foes?pass.flown:pass.foes);n++){
            float[] q=flyer(!foes,n,l.hit-.2f);
            if(q==null)continue;
            float dx=l.x-q[0], dy=l.y-q[1], d=Math.max(1,(float)Math.hypot(dx,dy)), good=(dx*q[4]+dy*q[5])/d-d/(500*k);
            if(good>most){most=good;best=n;}
        }
        if(best<0)return;
        for(int i=0;i<7;i++){
            float when=l.hit-.44f+i*.055f;
            float[] q=flyer(!foes,best,when);
            if(q!=null)shoot(when,q,l.x+(i<5?(6-i)*5:0)*k*(r.nextFloat()*2-1),l.y+(i<5?(6-i)*5:0)*k*(r.nextFloat()*2-1));
        }
        cues.add(new Cue(l.hit-.44f,"upa_air_guns",1,.55f));cues.add(new Cue(l.hit-.2f,"upa_air_guns",1.05f,.55f));
    }
    private void shoot(float when,float[] from,float x,float y){
        float sx=from[0]+from[4]*16*k, sy=from[1]+from[5]*16*k;
        rounds.add(new Round(when,sx,sy,x,y,Math.max(.05f,(float)Math.hypot(x-sx,y-sy)/(820*k))));
    }
    /** Flies one fighter: in to meet the run, onto a tail, and home again or off the map when it is over. */
    private List<float[]> chase(int i,float[] home,float[] hitAt,float hit,Random r){
        List<float[]> track=new ArrayList<>();
        int prey=i%Math.max(1,pass.flown);
        float[] point=straight(prey,meet);
        float side=(i%2==0?1:-1)*(10+4*i), px=point[0]-s*side*k, py=point[1]+c*side*k, x,y,starts=0;
        if(home!=null){x=home[0];y=home[1];starts=Math.max(0,meet-(float)Math.hypot(px-x,py-y)/k/CHASE)+i*.13f;}
        else{float far=Math.max(CHASE*meet,toEdge(px,py,c,s)/k+34)+i*17;x=px+c*far*k;y=py+s*far*k;}
        double head=Math.atan2(py-y,px-x);
        float over=meet+FIGHT*(.93f+.05f*i), away=clear(0,SPEED*meet-run,1,60)?1:-1, bank=0;
        float outX=point[0]+(-s*away-c*.8f)*4000, outY=point[1]+(c*away-s*.8f)*4000;
        for(int n=0;n*STEP<meet+FIGHT+7;n++){
            float now=n*STEP, size=1;
            if(home!=null){
                float d=(float)Math.hypot(x-home[0],y-home[1])/k;
                size=Math.min(1,.35f+.65f*d/70);
                if(now<starts)size=0;
                if(now>over&&d<14)break;
            }
            track.add(new float[]{x,y,bank,size,(float)Math.cos(head),(float)Math.sin(head)});
            if(now>over&&(x<-40*k||x>w+40*k||y<-40*k||y>h+40*k)||now>hit)break;
            if(now<starts)continue;
            float ax=px,ay=py,speed=CHASE;
            if(now>over){ax=home!=null?home[0]:outX;ay=home!=null?home[1]:outY;}
            else if(now>meet-.12f){
                // Its own quarry while that flies, then whoever is left.
                for(int q=0;q<pass.flown&&now>hitAt[prey];q++)if(now<hitAt[q])prey=q;
                float[] tail=runner(prey,now-.2f);ax=tail[0];ay=tail[1];
                speed=Math.max(165,Math.min(300,165+(float)Math.hypot(ax-x,ay-y)/k*1.1f));
            }
            double turn=Math.atan2(ay-y,ax-x)-head;turn=Math.atan2(Math.sin(turn),Math.cos(turn));
            double most=TURN*STEP, by=Math.max(-most,Math.min(most,turn));
            head+=by;bank+=((float)Math.abs(by/most)-bank)*.12f;
            x+=(float)Math.cos(head)*speed*STEP*k;y+=(float)Math.sin(head)*speed*STEP*k;
        }
        return track;
    }
    private float[] track(int n,float when){
        List<float[]> track=tracks.get(n);
        float f=Math.max(0,when/STEP);int i=(int)f;
        if(i>=track.size()-1)return track.get(track.size()-1);
        float[] a=track.get(i), b=track.get(i+1), q=new float[6];
        for(int j=0;j<6;j++)q[j]=a[j]+(b[j]-a[j])*(f-i);
        return q;
    }

    /** Size of an aircraft that is still climbing out of its base; 1 once it is up. */
    private float climb(int n){
        if(!launched)return 1;
        float u=Math.max(0,Math.min(1,(t+at(n)[1]/SPEED)/.6f));
        return .35f+.65f*u*(2-u);
    }
    private void sounds(Random r){
        if(pass.bombs)for(Hit x:hits)cues.add(new Cue(x.lands,"upa_air_bomb",1+r.nextFloat()*.3f,.32f));
        // One report for each burst of the three guns, not one for each round on the ground.
        else{int first=longest();for(Hit x:hits)if(x.craft==first)cues.add(new Cue(x.released,"upa_air_guns",.94f+r.nextFloat()*.12f,.55f));}
        for(Flak f:flak){
            cues.add(new Cue(Math.max(0,f.at-f.flight),f.heavy?"upa_air_battery":"upa_air_flak",.92f+r.nextFloat()*.16f,f.heavy?.95f:.3f));
            cues.add(new Cue(f.at,f.heavy?"upa_air_battery_burst":"upa_air_burst",.9f+r.nextFloat()*.2f,f.heavy?.85f:.45f));
        }
        for(Loss[] side:new Loss[][]{losses,beaten})for(Loss l:side)if(l!=null){
            cues.add(new Cue(l.hit,"upa_air_hit",1,.7f));
            cues.add(new Cue(l.crash(),"upa_air_crash",1.05f,.85f));
        }
        cues.sort(Comparator.comparingDouble(Cue::at));
    }
    private int longest(){
        int best=0;float most=-1;
        for(int n=0;n<pass.flown;n++){float until=losses[n]==null?Float.MAX_VALUE:losses[n].hit;if(until>most){most=until;best=n;}}
        return best;
    }

    /** Where an aircraft of the run is: on its own straight line over the site, or in its turns while the dogfight lasts. */
    private float[] runner(int n,float time){
        if(time<meet)return straight(n,time);
        if(time>=meet+fight)return straight(n,time-fight);
        float u=(time-meet)/fight*2, a=(float)(u*Math.PI*2), size=loops[n][0], side=loops[n][u<1?1:2];
        return spot(n,SPEED*meet+at(n)[1]-run+size*(float)Math.sin(a),side*size*(1-(float)Math.cos(a)));
    }
    private float[] straight(int n,float time){return spot(n,SPEED*time+at(n)[1]-run,0);}
    /** A point on that aircraft's line, {@code along} from the middle of the site. */
    private float[] spot(int n,float along,float aside){
        float o=at(n)[0]+aside;
        return new float[]{tx+(c*along-s*o)*k,ty+(s*along+c*o)*k};
    }
    private float[] heading(int n,float time){
        if(time<meet||time>=meet+fight)return new float[]{c,s};
        float[] a=runner(n,time-.008f), b=runner(n,time+.008f);
        float dx=b[0]-a[0], dy=b[1]-a[1], d=Math.max(.0001f,(float)Math.hypot(dx,dy));
        return new float[]{dx/d,dy/d};
    }
    /** How far over an aircraft of the run is banked, 0 to 1. */
    private float bank(float time){
        if(time<meet||time>meet+fight)return 0;
        float u=(time-meet)/fight;
        return Math.min(1,Math.min(u,1-u)*9);
    }
    /** An aircraft on fire keeps its heading all the way down. */
    private float[] burning(Loss l,float u){
        float d=l.reach*(1.16f*u-.16f*u*u)*k;
        return new float[]{l.x+l.dx*d,l.y+l.dy*d};
    }

    /** False when the run is over. */
    boolean step(float dt){
        t+=dt;pass.shown=t;
        var player=Global.getSoundPlayer();
        while(cue<cues.size()&&cues.get(cue).at<=t){Cue q=cues.get(cue++);player.playUISound(q.sound,q.pitch,q.volume);}
        // Heard from the moment they are on the map; the engines swell as they pass overhead and drop in pitch as they leave.
        float off=t-clock(run/SPEED), near=(float)Math.exp(-(off/.8f)*(off/.8f)), there=Math.min(1,t/.3f)*Math.max(0,Math.min(1,(leaves+.3f-t)/.9f));
        float loud=Math.max(near,.5f*there);
        if(pass.foes>0){
            // Two flights at full throttle; the fighters that are left can be heard on their way home.
            float brawl=Math.max(0,Math.min(1,(t-meet+.8f)/.8f))*Math.max(0,Math.min(1,(meet+fight+.5f-t)/.9f));
            loud=Math.max(loud,.85f*brawl);
        }
        if(loud>.02f)player.playUILoop("upa_air_engine",1.18f-.30f/(1+(float)Math.exp(-off*5))+(t>meet&&t<meet+fight?.07f*(float)Math.sin(t*5):0),loud);
        if(t<ends)return true;
        pass.seen=true;
        return false;
    }

    void draw(float x,float y,float a){
        ox=x;oy=y;alpha=a;
        for(Hit q:hits){
            float u=t-q.lands;float[] p=spot(q.craft,q.along,q.side);
            if(pass.bombs)burst(u,p[0],p[1],q.turn,q.size,.5f,1);
            else{
                if(u>=0&&u<.7f){float f=u/.7f;put(smoke,p[0],p[1]-3*f*k,7+9*f,q.turn,DUST,.8f*(1-f),false);}
                if(u>=0&&u<.10f)put(flash,p[0],p[1],15,q.turn,FLASH,1-u*6,true);
            }
        }
        for(Loss[] side:new Loss[][]{losses,beaten})for(Loss l:side)if(l!=null&&t>=l.crash())wreck(l);
        List<float[]> up=new ArrayList<>();
        for(int n=0;n<pass.flown;n++)if(up(n)){float[] p=runner(n,t), d=heading(n,t);up.add(new float[]{p[0],p[1],bank(t),climb(n),d[0],d[1]});}
        int ours=up.size();
        for(int n=0;n<tracks.size();n++)if((beaten[n]==null||t<beaten[n].hit)&&t<tracks.get(n).size()*STEP){float[] q=track(n,t);if(q[3]>0)up.add(q);}
        for(int i=0;i<up.size();i++){float[] q=up.get(i);float z=q[3];craft(i<ours?ship:foe,q[0]+9*z*z*k,q[1]+14*z*z*k,z,q[4],q[5],q[2],Color.BLACK,.42f);}
        for(Hit q:hits)if(t>=q.released&&t<q.lands)falling(q);
        for(Flak f:flak)if(f.heavy)heavy(f);else shell(f);
        for(int i=0;i<up.size();i++){
            float[] q=up.get(i);
            for(int j=0;j<12;j++){float f=1-j/12f, d=(15+j*3.2f)*q[3];put(glow,q[0]-q[4]*d*k,q[1]-q[5]*d*k,((j==0?11:8)*f+2)*q[3],0,GLOW,.55f*f*(j==0?1.5f:1),true);}
            craft(i<ours?ship:foe,q[0],q[1],q[3],q[4],q[5],q[2],Color.WHITE,1);
        }
        if(!pass.bombs)for(int n=0;n<pass.flown;n++)if(up(n))muzzle(n,runner(n,t));
        for(Round q:rounds){
            float u=(t-q.at)/q.flight;
            if(u<0||u>=1)continue;
            float dx=q.toX-q.x, dy=q.toY-q.y, d=Math.max(1,(float)Math.hypot(dx,dy));
            if(t-q.at<.05f)put(glow,q.x,q.y,15,0,MUZZLE,.9f,true);
            bullet(q.x+dx*u,q.y+dy*u,dx/d,dy/d);
        }
        for(int n=0;n<losses.length;n++){
            if(losses[n]!=null&&t>=losses[n].hit&&t<losses[n].crash())goingDown(losses[n],ship);
            if(beaten[n]!=null&&t>=beaten[n].hit&&t<beaten[n].crash())goingDown(beaten[n],foe);
        }
    }
    /** In the air: past the doors, for one that launches here, and not yet hit. */
    private boolean up(int n){return (losses[n]==null||t<losses[n].hit)&&(!launched||SPEED*t+at(n)[1]>0);}

    private void muzzle(int n,float[] p){
        float from=clock((run-88-LEAD-at(n)[1])/SPEED)-.11f, to=clock((run+84-LEAD-at(n)[1])/SPEED);
        if(t<from||t>to||t>=meet&&t<meet+fight||(int)(t*26)%2==0)return;
        for(int g=-1;g<=1;g+=2)put(glow,p[0]+(c*15-s*g*5)*k,p[1]+(s*15+c*g*5)*k,12,0,MUZZLE,.9f,true);
    }
    private static float angle(float dx,float dy){return (float)Math.toDegrees(Math.atan2(-dy,dx));}
    private void bullet(float x,float y,float dx,float dy){
        float a=angle(dx,dy);
        stretch(streak,x-dx*10*k,y-dy*10*k,21,5,a,STREAK,.9f,true);
        stretch(core,x-dx*10*k,y-dy*10*k,21,4,a,CORE,.8f,true);
        stretch(round,x,y,4,5.5f,a-90,Color.WHITE,1,false);
    }
    private void falling(Hit q){
        float u=(t-q.released)/(q.lands-q.released);
        float[] from=runner(q.craft,q.released), to=spot(q.craft,q.along,q.side);
        float x=from[0]+(to[0]-from[0])*u, y=from[1]+(to[1]-from[1])*u;
        if(pass.bombs)stretch(bomb,x,y,8.5f-3.5f*u,12-5*u,angle(c,s)-90,Color.WHITE,1,false);
        else bullet(x,y,c,s);
    }
    /** A shell climbs from the guns and bursts black among the aircraft. */
    private void shell(Flak f){
        float u=t-f.at;
        if(u>=-f.flight&&u<0){
            float g=1+u/f.flight, dx=f.x-f.fromX, dy=f.y-f.fromY, d=Math.max(1,(float)Math.hypot(dx,dy));
            float x=f.fromX+dx*g, y=f.fromY+dy*g;
            for(int i=3;i>=0;i--){float back=i*7*k;if(back<d*g)put(glow,x-dx/d*back,y-dy/d*back,17-3*i,0,EMBER,.8f-.17f*i,true);}
            stretch(core,x,y,20,5.5f,angle(dx/d,dy/d),SHELL,1,true);
            float fired=u+f.flight;
            if(fired<.1f){put(glow,f.fromX,f.fromY,46,0,GLOW,.9f*(1-fired/.1f),true);put(flash,f.fromX,f.fromY,24,f.turn,FLASH,1-fired/.1f,true);}
        }
        if(u>=0&&u<1.2f){float g=u/1.2f;put(smoke,f.x,f.y-4*g*k,(21+20*g)*f.size,f.turn+15*g,SOOT,.95f*(1-g),false);}
        if(u>=0&&u<.26f){float g=u/.26f;put(fire,f.x,f.y,(17+17*g)*f.size,f.turn,blend(EMBER,GLOW,g),1-g,true);}
        if(u>=0&&u<.14f)put(flash,f.x,f.y,36*f.size,f.turn,FLASH,1-u/.14f,true);
    }
    /** One of the big guns: a flash and smoke at the site, a shell that can be followed, and a burst that fills the sky around it. */
    private void heavy(Flak f){
        float u=t-f.at, fired=u+f.flight;
        float dx=f.x-f.fromX, dy=f.y-f.fromY, d=Math.max(1,(float)Math.hypot(dx,dy));dx/=d;dy/=d;
        if(fired>=0&&fired<1.1f){float g=fired/1.1f;for(int i=0;i<3;i++)put(smoke,f.fromX+dx*(10+i*13+20*g)*k,f.fromY+(dy*(10+i*13+20*g)-9*g)*k,(17+21*g)*(1-i*.16f),f.turn+i*80+20*g,SOOT,.62f*(1-g),false);}
        if(fired>=0&&fired<.17f){
            float g=1-fired/.17f;
            put(glow,f.fromX,f.fromY,105,0,GLOW,.9f*g,true);
            stretch(fire,f.fromX+dx*17*k,f.fromY+dy*17*k,52,24,angle(dx,dy),EMBER,g,true);
            put(flash,f.fromX+dx*7*k,f.fromY+dy*7*k,42,f.turn,FLASH,g,true);
        }
        if(u>=-f.flight&&u<0){
            float g=fired/f.flight*d, x=f.fromX+dx*g, y=f.fromY+dy*g;
            for(int i=0;i<9;i++){float back=(7+i*7)*k;if(back<g)put(glow,x-dx*back,y-dy*back,21-1.8f*i,0,GLOW,.62f*(1-i/9f),true);}
            put(glow,x,y,38,0,EMBER,.8f,true);
            stretch(shell,x,y,11,22,angle(dx,dy)-90,Color.WHITE,1,false);
        }
        if(u<0)return;
        if(u<1.7f){float g=u/1.7f;for(int i=0;i<4;i++){double a=f.turn+i*1.7;float o=(4+15*g)*f.size*k*(i==0?0:1);
            put(smoke,f.x+(float)Math.cos(a)*o,f.y+(float)Math.sin(a)*o-7*g*k,(31+29*g)*f.size,f.turn+i*95+16*g,SOOT,.72f*(float)Math.pow(1-g,1.2),false);}}
        if(u<.42f){float g=u/.42f;put(fire,f.x,f.y,(24+46*(float)Math.sqrt(g))*f.size,f.turn,blend(EMBER,GLOW,g),1-g,true);}
        if(u<.38f){float g=u/.38f;put(ring,f.x,f.y,(22+100*(float)Math.sqrt(g))*f.size,0,FLASH,.55f*(1-g),true);}
        if(u<.16f){float g=1-u/.16f;put(flash,f.x,f.y,62*f.size,f.turn,FLASH,g,true);put(glow,f.x,f.y,125*f.size,0,GLOW,.75f*g,true);}
    }
    private void goingDown(Loss l,SpriteAPI craft){
        float u=(t-l.hit)/BURN, z=1-.34f*(float)Math.pow(u,1.5), high=(float)Math.pow(1-u,.8);
        float took=Math.min(1,(t-l.hit)/.35f);
        float[] p=burning(l,u);
        // The shadow closes in on it as it loses height.
        craft(craft,p[0]+9*high*k,p[1]+14*high*k,z,l.dx,l.dy,0,Color.BLACK,.30f+.30f*u);
        for(int q=40;q>0;q--){
            float then=t-q*.026f;
            if(then<l.hit)continue;
            float[] b=burning(l,(then-l.hit)/BURN);float f=q/40f;
            put(smoke,b[0]-(l.dx*8-2*f)*k,b[1]-(l.dy*8+9*f)*k,(12+20*f)*(.7f+.3f*took),q*37,SOOT,.75f*(1-f),false);
        }
        craft(craft,p[0],p[1],z,l.dx,l.dy,0,Color.WHITE,1);
        for(int q=0;q<9;q++){
            float f=q/9f, sway=(float)Math.sin(t*41+q*2.1)*2.2f*f, d=q*4.6f-3;
            put(fire,p[0]-(l.dx*d+l.dy*sway)*z*k,p[1]-(l.dy*d-l.dx*sway)*z*k,(19*(1-f)+5)*took*z,q*70+t*790,blend(EMBER,GLOW,f),.95f*(1-f*.8f),true);
        }
        put(glow,p[0]-l.dx*6*k,p[1]-l.dy*6*k,46*z,0,GLOW,.5f*took*(.8f+.2f*(float)Math.sin(t*55)),true);
        burst(t-l.hit,l.x,l.y,15,.8f,.5f,1);
    }
    private void wreck(Loss l){
        float u=t-l.crash(), left=Math.max(0,1-u/TAIL);
        float[] p=burning(l,1);
        for(int i=0;i<6;i++){
            float f=(u*.7f+i/6f)%1;
            put(smoke,p[0]+16*f*k,p[1]-40*f*k,12+26*f,i*60+f*40,SOOT,.7f*(1-f)*Math.min(1,u*3)*(float)Math.sqrt(left),false);
        }
        for(int i=0;i<3;i++)put(fire,p[0]+(i-1)*6*k,p[1]+2*(float)Math.sin(t*14+i)*k,15+3*(float)Math.sin(t*22+i*2),t*400+i*120,EMBER,.75f*left,true);
        burst(u,p[0],p[1],70,1.6f,.75f,1.2f);
    }
    /** Smoke, then fire, then the flash on top. */
    private void burst(float u,float x,float y,float turn,float size,float life,float linger){
        if(u<0)return;
        float smoky=1.5f*linger;
        if(u<smoky){float f=u/smoky;put(smoke,x+3*f*k,y-8*f*k,(32+30*f)*size,turn+20*f,SOOT,.8f*(float)Math.pow(1-f,1.2),false);}
        if(u<life){float f=u/life;put(fire,x,y,(18+36*(float)Math.sqrt(f))*size,turn,blend(EMBER,GLOW,f),1-f,true);}
        if(u<.15f){float f=u/.15f;put(flash,x,y,(50-10*f)*size,turn,FLASH,1-f,true);put(glow,x,y,74*size,0,GLOW,.55f*(1-f),true);}
    }

    // ---- Drawing in map units ----
    /** Aircraft fade in and out at the frame instead of flying over the rest of the screen. */
    private float edge(float x,float y){
        float in=Math.min(Math.min(x,w-x),Math.min(y,h-y));
        return Math.max(0,Math.min(1,in/(22*k)));
    }
    private void craft(SpriteAPI p,float x,float y,float z,float dx,float dy,float bank,Color tint,float a){
        if(p==null)return;
        float fw=p.getWidth(), fh=p.getHeight();
        p.setSize(fw*z*k*(1-.24f*bank),fh*z*k);
        p.setAngle(angle(dx,dy)-90);
        p.setColor(tint);p.setNormalBlend();p.setAlphaMult(alpha*a*edge(x,y));
        p.renderAtCenter(ox+x,oy+h-y);
        p.setSize(fw,fh);
    }
    private void put(SpriteAPI p,float x,float y,float size,float turn,Color tint,float a,boolean add){
        stretch(p,x,y,size,size,turn,tint,a,add);
    }
    private void stretch(SpriteAPI p,float x,float y,float wide,float tall,float turn,Color tint,float a,boolean add){
        if(p==null||!(a>0)||!(wide>0)||!(tall>0))return;
        p.setSize(wide*k,tall*k);p.setAngle(turn);p.setColor(tint);
        if(add)p.setAdditiveBlend();else p.setNormalBlend();
        p.setAlphaMult(alpha*Math.min(1,a)*edge(x,y));
        p.renderAtCenter(ox+x,oy+h-y);
    }
    private static Color blend(Color a,Color b,float f){
        float g=Math.max(0,Math.min(1,f));
        return new Color(Math.round(a.getRed()+(b.getRed()-a.getRed())*g),Math.round(a.getGreen()+(b.getGreen()-a.getGreen())*g),
            Math.round(a.getBlue()+(b.getBlue()-a.getBlue())*g));
    }
    /** A fighter's own picture, which the game loads with the ship it belongs to. */
    private static SpriteAPI file(String path){
        try{return Global.getSettings().getSprite(path);}
        catch(RuntimeException ex){LocalBattle.LOG.warn("Rebels: no picture "+path+" for the air run",ex);return null;}
    }
    /** From this mod's own settings, so the game has loaded the picture before anyone fights. A missing one is left out. */
    private static SpriteAPI sprite(String id){
        try{return Global.getSettings().getSprite("rebels",id);}
        catch(RuntimeException ex){LocalBattle.LOG.warn("Rebels: no picture "+id+" for the air run",ex);return null;}
    }
}
