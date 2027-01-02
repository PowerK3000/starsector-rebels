package upa;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.util.*;
import static upa.Rebels.*;

/**
 * Peace talks in a war neither side is winning. Unlike the Reform ending, signing an armistice settles nothing: both
 * sides keep their people and arms and the war stops for a few months. What happens in those months decides it. If
 * Loyalty climbs far enough the peace lasts; otherwise the war starts again from the same Control. A steady world,
 * luck and the player's money for rebuilding move it. The player can also host the talks, wreck them, or break the
 * armistice.
 * Saved in War.Book, one record per world.
 */
final class Talks {
    /** Months of war before anyone will sit down, and the Damage that brings them to the table. */
    static final int AGE=5, DAMAGE=35;
    static final float LOW=30, HIGH=70, CHANCE=.08f;
    /** Months the delegations talk, months the armistice lasts, and months before a failed table is set again. */
    static final int LENGTH=2, ARMISTICE=6, REST=6;
    static final int SIGN=50, HOSTED=25;
    static final int FEE=5000;
    /** Share of the movement's support still there the day the armistice is signed. */
    static final float COOLING=.85f;
    /** Points of Loyalty an armistice has to win back before the peace lasts. */
    static final float GAIN=8;
    /** A month's luck runs from LUCK_LOW up to LUCK_LOW+LUCK_SPAN points: trouble in the street against good news. */
    static final float LUCK_LOW=-3, LUCK_SPAN=8;
    /** What the player's hosting is worth each month, and one month's payment for rebuilding. */
    static final float HOSTED_MEND=1, REBUILD=3;

    String world, owner;
    int epoch, months, progress, left, rest;
    /** The armistice is in force. Otherwise, with months counting, the talks are open. */
    boolean open, signed, hosted, official;
    /** Control when the fighting stopped: where it starts again. */
    float control;
    /** Support has to be down to this when the armistice ends. 0 in a save from before the rule, until first needed. */
    float target;
    /** The month the player last paid for rebuilding. */
    int aided;
    WarNote note;

    static int fee(int size){return FEE*Math.max(1,size-2);}
    /** Which worlds talks can be about. A trial swaps it, since the real question needs Nexerelin's config loaded. */
    static java.util.function.Predicate<MarketAPI> ground=Rebels::target;

    /** Whether delegations could meet. Pure. */
    static boolean possible(boolean war,int age,float damage,float control){
        return war&&age>=AGE&&(damage>=DAMAGE||age>=AGE+4)&&control>LOW&&control<HIGH;
    }
    /** A month at the table: exhaustion and an even fight help, a backer and somebody pulling ahead hurt. Pure. */
    static int drift(float damage,float control,boolean backed){
        return (damage>=Bars.TALKS?12:4)+(Math.abs(control-50)<=10?8:0)-(backed?10:0)-(control<=35||control>=65?8:0);
    }
    /** What a month of armistice does to support: a steady world forgets its quarrel, a shaky one remembers it. Pure. */
    static float cooled(float support,float stability){
        return Politics.cap(support+(stability>5?-(stability-5)*1.5f:stability<4?2:0));
    }
    /** The war comes back when the movement still has the people for it. Pure. */
    static boolean resumes(float support){return support>=Politics.ORGANIZED;}

    /** The support an armistice must get down to: a real gain on where it began, and below the line where wars start. Pure. */
    static float goal(float support){return Math.max(0,Math.min(support-GAIN,Politics.BOILING-1));}
    /** Support after one month of armistice. roll, from 0 to 1, is that month's luck. Pure. */
    static float mended(float support,float stability,boolean hosted,float roll){
        return Politics.cap(cooled(support,stability)-(LUCK_LOW+LUCK_SPAN*roll)-(hosted?HOSTED_MEND:0));
    }
    /** Whether the peace lasts when the months run out. Pure. */
    static boolean holds(float support,float target){return support<=target||!resumes(support);}
    /** Chances in ten that the peace lasts if nothing else is done. The same question always gets the same answer. Pure. */
    static int odds(float support,float target,int months,float stability,boolean hosted){
        var dice=new Random(1);
        int held=0, tries=4000;
        for(int i=0;i<tries;i++){
            float s=support;
            for(int m=0;m<months;m++)s=mended(s,stability,hosted,dice.nextFloat());
            if(holds(s,target))held++;
        }
        return Math.round(10f*held/tries);
    }

    static Talks of(MarketAPI m){return m==null||data()==null?null:War.book().talks().get(m.getId());}
    /** Delegations are meeting: nobody starts a battle while they do. */
    static boolean holding(MarketAPI m){
        if(m==null||data()==null||p==null||!p.on("peaceTalks"))return false;
        Talks t=of(m);
        return t!=null&&t.open;
    }

    static void monthAll(){
        // Switched off, nothing new is agreed. An armistice already signed still runs its course.
        boolean on=p.on("peaceTalks");
        Map<String,Talks> all=War.book().talks();
        // Over a copy: an armistice ending takes its own record out of the map.
        for(Talks t:new ArrayList<>(all.values())){
            MarketAPI m=War.market(t.world);
            Politics v=data().worlds.get(t.world);
            // Conquest, a new war on the record or a world gone: whatever was agreed belongs to somebody else's war.
            if(m==null||v==null||!t.owner.equals(m.getFactionId())||v.epoch!=t.epoch||!ground.test(m)&&(t.open||!stands(m))){
                WarNote.close(t.note,"This is over.");
                all.remove(t.world);continue;
            }
            // Somebody else's battle here only holds an armistice up: what was signed still stands when it is over.
            if(!ground.test(m)){if(t.signed)v.truce=Math.max(v.truce,t.left);continue;}
            if(t.open&&!on){WarNote.close(t.note,"This is over.");all.remove(t.world);}
            else if(t.open)t.talking(m,v);
            else if(t.signed)t.quiet(m,v);
            else if(--t.rest<=0)all.remove(t.world);
        }
        if(!on)return;
        for(MarketAPI m:markets()){
            Politics v=data().worlds.get(m.getId());
            if(v==null||all.containsKey(m.getId())||!ground.test(m)||Uprising.engaged(m)
                // An orbital attack already on its way will start the rising when it wins, so nobody sits down.
                ||mem(m).getBoolean(OrbitBattle.KEY)||!possible(v.war,v.age,v.damage,v.control))continue;
            var dice=SpaceRules.dice(m.getId(),data().turn,20);
            if(dice.nextFloat()>=CHANCE)continue;
            Talks t=new Talks();
            // Any battle warned of before the table opened has to be warned of again.
            v.finalWarningTurn=0;
            t.world=m.getId();t.owner=v.owner;t.epoch=v.epoch;t.open=true;t.progress=30+dice.nextInt(16);
            all.put(t.world,t);
            Dispatch.event(v,"Peace talks",m.getName()+" - The government and the rebels have agreed to talk. No new battle starts while they do.");
            String news=m.getName()+" - Peace talks have opened. The cell leader and the administrator will hear you about them.";
            data().note(news);
            t.note=WarNote.post("Peace talks",news+" They are expected to take "+LENGTH+" months.",m,null);
        }
    }
    private static boolean stands(MarketAPI m){return m.isInEconomy()&&!m.hasCondition(com.fs.starfarer.api.impl.campaign.ids.Conditions.DECIVILIZED);}
    private void talking(MarketAPI m,Politics v){
        // A war that ended some other way, or a battle that started regardless, takes the table with it.
        if(!v.war||Uprising.engaged(m)){fail(v,m,"The fighting has ended the peace talks.");return;}
        months++;
        progress+=drift(v.damage,v.control,v.sponsor!=null);
        if(months<LENGTH)return;
        if(progress>=SIGN)sign(m,v);
        else fail(v,m,"The peace talks have broken down. Both delegations went home.");
    }
    private void fail(Politics v,MarketAPI m,String line){
        open=false;signed=false;rest=REST;
        WarNote.close(note,line);
        Dispatch.event(v,"Talks broken down",m.getName()+" - "+line);
    }
    /** The fighting stops. Nobody has won, so none of the things a settlement does happen here. */
    void sign(MarketAPI m,Politics v){
        open=false;signed=true;left=ARMISTICE;control=v.control;
        Dispatch.event(v,"Armistice",m.getName()+" - An armistice has been signed.");
        Dispatch.close(v);Mobilization.release(m,v);
        v.war=false;v.truce=ARMISTICE;v.result="Armistice";v.victor="Ceasefire";v.response="Ceasefire";
        v.hot=0;v.strain=0;v.finalWarningTurn=0;v.coalition=false;
        v.support=Politics.cap(v.support*COOLING);
        target=goal(v.support);
        data().settled++;
        sync(m,v);
        String news=m.getName()+" - Armistice. The war stops for "+ARMISTICE+" months. Neither side has given anything up.";
        data().note(news);
        WarNote.update(note,news+" Both keep their people and their arms. Loyalty has to reach "+Bars.loyaltyPct(target)+" before it runs out, or the war starts again.");
        reward(m,v);
    }
    private void reward(MarketAPI m,Politics v){
        if(!hosted)return;
        War.standing(v.owner,official?.08f:.04f);
        if(official){
            int back=2*fee(m.getSize());
            War.earn(back);
            say("The administration on "+m.getName()+" pays you "+War.money(back)+" credits for hosting the talks.");
            return;
        }
        Underground u=Underground.player(m);
        if(u==null)return;
        int n=Ledger.join(u,SpaceRules.prisoners(m.getSize())/2,false,"Prisoners released under the armistice");
        if(n>0)say("The armistice frees rebel prisoners on "+m.getName()+". "+n+" of them join your cell.");
    }
    private void quiet(MarketAPI m,Politics v){
        if(target<=0)target=goal(v.support);
        v.support=mended(v.support,m.getStabilityValue(),hosted,SpaceRules.dice(m.getId(),data().turn,22).nextFloat());
        if(--left>0){v.truce=left;sync(m,v);return;}
        if(!holds(v.support,target)){resume(m,v,"The armistice has run out, and the fighting has started again.");return;}
        War.book().talks().remove(world);
        // A peace that lasts is left alone as long as any other settlement.
        v.truce=(int)p.n("truce");sync(m,v);
        String news=m.getName()+" - The armistice has held. Enough people have gone back to their lives, and the war is over."
            +(v.network?" Your cell is still there.":"");
        data().note(news);
        Dispatch.event(v,"Peace holds",news);
        WarNote.close(note,news);
    }
    /** The war again, at the Control it stopped at. */
    void resume(MarketAPI m,Politics v,String line){
        War.book().talks().remove(world);
        v.truce=0;
        v.open(control);
        Mobilization.start(m,v);
        Chronicle.resume(m,v);
        data().wars++;
        sync(m,v);
        data().note(m.getName()+" - "+line);
        WarNote.close(note,m.getName()+" - "+line);
    }

    // ---- What the player can do ----
    /** The line said before the choices, or null when this world has nothing to say about talks. */
    static String brief(MarketAPI m){
        Talks t=of(m);
        if(t==null||p==null||!p.on("peaceTalks")&&!t.signed)return null;
        if(t.open)return "Peace talks are open. They end within "+Words.count(Math.max(1,LENGTH-t.months),"month","months")+". "
            +(t.progress>=SIGN-10?"The delegations are still in the room.":"The delegations are far apart.")+(t.hosted?" You are hosting them.":"");
        if(t.signed){
            float now=data().worlds.get(m.getId()).support, need=t.target>0?t.target:goal(now);
            return "An armistice holds for "+Words.count(Math.max(1,t.left),"more month","more months")+". Loyalty is "+Bars.loyaltyPct(now)
                +". The peace will last if it is "+Bars.loyaltyPct(need)+" or better at the end. As things stand, the chance is about "
                +odds(now,need,Math.max(1,t.left),m.getStabilityValue(),t.hosted)+" in 10. A stable world helps, and so does money for rebuilding.";
        }
        return null;
    }
    static List<War.Choice> choices(MarketAPI m,boolean cell){
        List<War.Choice> out=new ArrayList<>();
        Talks t=of(m);
        if(t==null||brief(m)==null)return out;
        int fee=fee(m.getSize());
        if(t.open){
            if(!t.hosted)out.add(new War.Choice("host","Host the talks ("+War.money(fee)+" credits)",
                "Pays for the hall, the guards and both delegations' passage. The talks are much more likely to end in an armistice."
                +(cell?" If they do, prisoners are released to your cell.":" If they do, the administration pays you back twice over."),War.afford(fee)));
            // Having brought them there under guard, the player cannot then arrest them.
            if(cell||!t.hosted)out.add(cell
                ?new War.Choice("strike","Strike the government delegation","The talks end at once and the rebels gain Control. It may be traced to you.",null)
                :new War.Choice("arrest","Arrest the rebel delegates","The talks end at once and the government gains Control. People will be angry and Loyalty will fall.",null));
        }else if(t.signed){
            out.add(new War.Choice("rebuild","Pay for rebuilding ("+War.money(fee)+" credits)",
                "Raises Loyalty by "+(int)REBUILD+" points and makes a lasting peace more likely. You can do this once a month.",
                t.aided==data().turn?"You have already paid this month.":War.afford(fee)));
            if(cell)out.add(new War.Choice("break","Break the armistice","The war starts again today. The government will hear who did it.",null));
        }
        return out;
    }
    static String act(MarketAPI m,boolean cell,String id){
        Talks t=of(m);
        Politics v=data().worlds.get(m.getId());
        if(t==null||v==null||choices(m,cell).stream().noneMatch(c->c.id().equals(id)&&c.refusal()==null))return "That is no longer possible.";
        switch(id){
            case "host" -> {
                War.pay(fee(m.getSize()));
                t.hosted=true;t.official=!cell;t.progress+=HOSTED;
                return "You arrange a hall and guards. Both delegations accept.";
            }
            case "rebuild" -> {
                War.pay(fee(m.getSize()));
                t.aided=data().turn;
                if(t.target<=0)t.target=goal(v.support);
                v.support=Politics.cap(v.support-REBUILD);
                sync(m,v);
                return "Work crews start on the worst of the damage. Loyalty is now "+Bars.loyaltyPct(v.support)+".";
            }
            case "strike" -> {
                v.control=Politics.cap(v.control+4);v.damage=Politics.cap(v.damage+5);v.support=Politics.cap(v.support-4);
                t.fail(v,m,"Rebels attacked the government delegation. The talks are over.");
                if(SpaceRules.dice(m.getId(),data().turn,21).nextBoolean()){
                    War.standing(v.owner,-.1f);Wrath.add(v.owner,SpaceRules.WRATH_JOB);
                    return "The delegation never reaches the hall. Somebody talked, and the government knows your name.";
                }
                return "The delegation never reaches the hall. Nobody can say who arranged it.";
            }
            case "arrest" -> {
                v.control=Politics.cap(v.control-6);v.support=Politics.cap(v.support+6);
                t.fail(v,m,"The government has arrested the rebel delegates.");
                War.standing(v.owner,.04f);
                War.earn(fee(m.getSize()));
                return "The delegates are taken in the hall. The administration pays you "+War.money(fee(m.getSize()))+" credits. People are angry.";
            }
            case "break" -> {
                War.standing(v.owner,-.1f);Wrath.add(v.owner,SpaceRules.WRATH_JOB);
                t.resume(m,v,"The armistice is broken. The war has started again.");
                return "Your people open fire before dawn.";
            }
            default -> {return "That is no longer possible.";}
        }
    }
}
