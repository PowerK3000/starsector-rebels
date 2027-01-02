package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import static upa.Rebels.*;

/**
 * Working for both sides of one world: the government's jobs on a world where the player keeps a cell. Each side grows
 * doubtful when the other is served. At {@link #ASK} it puts a question to the player: the truth costs six months of
 * its work, a lie buys one more chance, and a second lie loses both. Kept in the world's own memory, so it saves with
 * the world and reads as nothing in older saves. The key names are in saves, so they are permanent.
 */
public final class DoubleAgent {
    enum Side{CELL,GOV}
    enum Outcome{SHUNNED,FORGIVEN,CAUGHT}
    static final int ASK=3, AFTER_LIE=2;
    static final float SHUN_DAYS=180;
    /** Set once government work has been taken where the player keeps a cell. Without it nobody is doubtful. */
    static final String TWO_FACED="$upa_dbl";
    private static final String RULER="$upa_dbl_ruler";
    private DoubleAgent(){}

    private static String key(Side s,String what){return "$upa_dbl_"+s.name().toLowerCase(java.util.Locale.ROOT)+"_"+what;}
    static int doubt(MemoryAPI m,Side s){return m.getInt(key(s,"doubt"));}
    static boolean asked(MemoryAPI m,Side s){return m.getBoolean(key(s,"asked"));}
    static boolean warned(MemoryAPI m,Side s){return m.getBoolean(key(s,"warned"));}
    static boolean shunned(MemoryAPI m,Side s){return m.getBoolean(key(s,"shun"));}
    static boolean blocked(MemoryAPI m,Side s){return asked(m,s)||shunned(m,s);}

    /** One more reason to wonder. False when this side has already stopped dealing with the player. */
    static boolean raise(MemoryAPI m,Side s,int turn){
        if(shunned(m,s))return false;
        int now=Math.min(ASK,doubt(m,s)+1);
        m.set(key(s,"doubt"),now);
        m.set(key(s,"raised"),turn);
        if(now>=ASK)m.set(key(s,"asked"),true);
        return true;
    }
    /** At a month end: a whole month without a new reason is forgotten by one. A question that has been put stays. */
    static void cool(MemoryAPI m,Side s,int turn){
        if(asked(m,s)||doubt(m,s)<=0||m.getInt(key(s,"raised"))>=turn-1)return;
        int now=doubt(m,s)-1;
        m.set(key(s,"doubt"),now);
        if(now==0)m.unset(key(s,"warned"));
    }
    /** What the answer to a question does. The caller adds what it costs in standing. */
    static Outcome answer(MemoryAPI m,Side s,boolean truth){
        Outcome out=truth?Outcome.SHUNNED:warned(m,s)?Outcome.CAUGHT:Outcome.FORGIVEN;
        switch(out){
            case SHUNNED -> shun(m,s);
            case CAUGHT -> {shun(m,Side.CELL);shun(m,Side.GOV);}
            case FORGIVEN -> {
                m.unset(key(s,"asked"));
                m.set(key(s,"doubt"),AFTER_LIE);
                m.set(key(s,"warned"),true);
            }
        }
        return out;
    }
    private static void shun(MemoryAPI m,Side s){
        clear(m,s);
        m.set(key(s,"shun"),true,SHUN_DAYS);
    }
    private static void clear(MemoryAPI m,Side s){
        for(String what:new String[]{"doubt","asked","warned","raised"})m.unset(key(s,what));
    }
    /** A new government knows nothing of what the old one suspected. */
    static void newRulers(MemoryAPI m,String owner){
        if(m.contains(RULER)&&!m.getString(RULER).equals(owner)){clear(m,Side.GOV);m.unset(key(Side.GOV,"shun"));m.unset(TWO_FACED);m.unset(RULER);}
    }
    static boolean nothing(MemoryAPI m){
        for(Side s:Side.values())if(doubt(m,s)>0||blocked(m,s))return false;
        return true;
    }
    /** The talk key for what this side says when the player calls, or null when it has nothing to say. */
    static String remark(MemoryAPI m,Side s){
        String base="doubt_"+s.name().toLowerCase(java.util.Locale.ROOT)+"_";
        if(shunned(m,s))return base+"shunned";
        if(asked(m,s))return base+(warned(m,s)?"again":"ask");
        int n=doubt(m,s);
        return n<=0?null:base+Math.min(2,n);
    }
    /** The plain line in intel. */
    static String line(MemoryAPI m,Side s){
        String who=s==Side.CELL?"The Cell Leader":"The Commissioner";
        if(shunned(m,s))return who+" won't give you work for now.";
        if(asked(m,s))return who+" wants an answer from you. There's no work until you give one.";
        return switch(Math.min(2,doubt(m,s))){
            case 0 -> who+" doesn't suspect anything.";
            case 1 -> who+" has started to wonder about you.";
            default -> who+" is asking questions. One more job for the other side and you'll be asked outright.";
        };
    }

    // ---- In the game ----
    public static boolean blockedAt(MarketAPI m,String side){
        newRulers(mem(m),m.getFactionId());
        return blocked(mem(m),Side.valueOf(side));
    }
    public static boolean askedAt(MarketAPI m,String side){
        if(m==null||Underground.player(m)==null)return false;
        newRulers(mem(m),m.getFactionId());
        return asked(mem(m),Side.valueOf(side));
    }
    /** The Cell Leader is found here; anybody else is whoever the player is talking to. */
    private static PersonAPI speaker(PersonAPI who,MarketAPI m,String side){return who==null&&"CELL".equals(side)?Chair.of(m):who;}
    /** What this side's person says about it on a call, or null. */
    public static String said(PersonAPI who,MarketAPI m,String side){
        if(m==null)return null;
        newRulers(mem(m),m.getFactionId());
        String key=remark(mem(m),Side.valueOf(side));
        return key==null?null:Talk.say(speaker(who,m,side),m,key);
    }
    /** Told before the job is accepted, so nobody walks into this unwarned. Null on an ordinary job. */
    public static String warning(PersonAPI who,MarketAPI m,String side){
        if(m==null||Underground.player(m)==null)return null;
        if(Side.valueOf(side)==Side.GOV)return Talk.say(who,m,"double_warn_gov");
        return mem(m).getBoolean(TWO_FACED)?Talk.say(speaker(who,m,side),m,"double_warn_cell"):null;
    }
    static void tookGovernmentWork(MarketAPI m){
        if(Underground.player(m)==null)return;
        mem(m).set(TWO_FACED,true);
        mem(m).set(RULER,m.getFactionId());
    }
    static void governmentServed(MarketAPI m,boolean reachedTheCell){
        if(Underground.player(m)==null)return;
        tookGovernmentWork(m);
        if(reachedTheCell)exposeCell(m,"search");
        noticed(m,Side.CELL);
    }
    static void cellServed(MarketAPI m){
        newRulers(mem(m),m.getFactionId());
        if(mem(m).getBoolean(TWO_FACED))noticed(m,Side.GOV);
    }
    private static void noticed(MarketAPI m,Side s){
        if(!raise(mem(m),s,data().turn))return;
        say(m.getName()+" - "+line(mem(m),s));
        DoubleIntel.show(m);
    }
    /** The police reach the player's own cell, at half the force of an ordinary sweep. */
    static void exposeCell(MarketAPI m,String cause){
        Underground u=Underground.player(m);
        if(u==null)return;
        try{
            Raids.arm(u);
            if(u.sweep(data().turn+1,cause,.5f,data().rng))say(m.getName()+" - The police have been through some of your cell's safe houses.");
            if(u.dispatch!=null)Raids.report(m,record(m),u);
        }catch(RuntimeException ex){
            Global.getLogger(DoubleAgent.class).error("Rebels: could not sweep the player's cell at "+m.getId(),ex);
        }
    }
    /** The player's answer. Returns what is said back. */
    public static String reply(MarketAPI m,String side,boolean truth,PersonAPI who){
        Side s=Side.valueOf(side);
        if(m==null||!asked(mem(m),s))return "There's nothing to answer.";
        Outcome out=answer(mem(m),s,truth);
        String word=s.name().toLowerCase(java.util.Locale.ROOT);
        String said=Talk.say(speaker(who,m,side),m,"doubt_"+word+"_"+(out==Outcome.SHUNNED?"truth":out==Outcome.FORGIVEN?"lie":"caught"));
        if(out==Outcome.SHUNNED){
            if(s==Side.CELL)leader(m,-.15f);else government(m,-.05f);
        }else if(out==Outcome.CAUGHT){
            leader(m,-.25f);government(m,-.15f);
            Wrath.add(m.getFactionId(),2*SpaceRules.WRATH_JOB);
            exposeCell(m,"caught");
            CellJob cell=CellJob.active(m);
            if(cell!=null)cell.setCurrentStage(CellJob.Stage.FAILED,null,null);
            GovJob gov=GovJob.active(m);
            if(gov!=null)gov.setCurrentStage(GovJob.Stage.FAILED,null,null);
            say(m.getName()+" - Both sides know now. Neither will give you work for six months.");
        }
        DoubleIntel.show(m);
        return said;
    }
    private static void leader(MarketAPI m,float by){
        PersonAPI chair=Chair.of(m);
        if(chair!=null)chair.getRelToPlayer().adjustRelationship(by,null);
    }
    private static void government(MarketAPI m,float by){m.getFaction().adjustRelationship(Factions.PLAYER,by);}

    /** At each month end. */
    static void month(){
        try{
            DoubleIntel.sweep();
            for(MarketAPI m:markets()){
                MemoryAPI memory=mem(m);
                if(!memory.getBoolean(TWO_FACED)&&nothing(memory))continue;
                newRulers(memory,m.getFactionId());
                if(Underground.player(m)==null)clear(memory,Side.CELL);
                for(Side s:Side.values())cool(memory,s,data().turn);
                if(nothing(memory)&&GovJob.active(m)==null){memory.unset(TWO_FACED);memory.unset(RULER);}
                DoubleIntel.show(m);
            }
        }catch(RuntimeException ex){Global.getLogger(DoubleAgent.class).error("Rebels: could not settle who suspects whom",ex);}
    }
}
