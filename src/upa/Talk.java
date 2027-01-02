package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import org.json.*;
import static upa.Rebels.*;

/**
 * What a cell leader says. The lines are in data/config/cell_talk.json, by occasion; this class picks the occasion from
 * what is happening on the world, and never the same line twice running. The leader's own memory holds what was said.
 */
public final class Talk {
    static final String FILE="data/config/cell_talk.json";
    /** Lines added after the first release's set, kept apart so the two can be edited without colliding. */
    static final String JOBS_FILE="data/config/jobs_talk.json";
    private static final String FRIEND="$upa_talk_friend",MET="$upa_talk_met",MONTH="$upa_talk_month",WAR="$upa_talk_war",SAID="$upa_talk_said_";
    /** Months without a call before the leader remarks on it. */
    static final int LONG=6;
    private static Map<String,List<String>> lines=Map.of();
    private Talk(){}

    static void load()throws Exception{
        lines=merge(read(Global.getSettings().loadJSON(FILE,"upa_rebels")),read(Global.getSettings().loadJSON(JOBS_FILE,"upa_rebels")));
    }
    static Map<String,List<String>> merge(Map<String,List<String>> first,Map<String,List<String>> second){
        Map<String,List<String>> out=new HashMap<>(first);
        for(var e:second.entrySet())if(out.put(e.getKey(),e.getValue())!=null)throw new IllegalStateException("Rebels: two talk files have lines for "+e.getKey());
        return out;
    }
    static Map<String,List<String>> read(JSONObject json)throws JSONException{
        Map<String,List<String>> out=new HashMap<>();
        for(Iterator<?> keys=json.keys();keys.hasNext();){
            String key=(String)keys.next();
            JSONArray array=json.getJSONArray(key);
            List<String> list=new ArrayList<>();
            for(int i=0;i<array.length();i++)list.add(array.getString(i));
            out.put(key,List.copyOf(list));
        }
        return out;
    }

    /** The leader of a Former Insurgent's old cell knows the player from before. */
    static void friend(PersonAPI leader){if(leader!=null)leader.getMemoryWithoutUpdate().set(FRIEND,true);}

    /** The first thing the leader says on a call. */
    public static String greet(MarketAPI m){
        PersonAPI leader=Chair.of(m);
        if(leader==null)return "The link opens, but nobody is there.";
        MemoryAPI mem=leader.getMemoryWithoutUpdate();
        Politics v=record(m);Underground u=Underground.player(m);CellJob job=CellJob.active(m);
        int turn=data().turn;
        String key=occasion(won(m,v),mem.getBoolean(MET),mem.getBoolean(FRIEND),!v.network,v.war,mem.getBoolean(WAR),v.control,
            job!=null,job!=null&&job.returning(),u!=null&&u.raidTurn>=0&&turn-u.raidTurn<=1,mem.contains(MONTH)?turn-mem.getInt(MONTH):0,roll.nextInt(3)==0);
        mem.set(MET,true);mem.set(MONTH,turn);mem.set(WAR,v.war);
        return say(m,key);
    }
    /** The movement won this world and still has it: its own nation, or the reforms its owner had to accept. */
    private static boolean won(MarketAPI m,Politics v){
        if(v.war||!"Opposition".equals(v.victor))return false;
        return "Reform".equals(v.result)||Nations.isSlot(m.getFactionId());
    }
    /** The occasion for a greeting, most pressing first. away: whole months since the last call. */
    static String occasion(boolean won,boolean met,boolean friend,boolean sleeper,boolean war,boolean knewWar,float control,boolean job,boolean back,boolean raided,int away,boolean personal){
        if(won)return "won";
        if(!met)return friend?"old_friend":"first";
        if(sleeper)return "sleeper";
        if(war&&!knewWar)return "war_begins";
        if(back)return "job_back";
        if(away==0)return "again";
        if(war)return control>=60?"war_winning":control<=35?"war_losing":"war";
        if(raided)return "raided";
        if(away>=LONG)return "long_time";
        if(job)return "job";
        return friend&&personal?"old_friend_again":"calm";
    }
    private static final Random roll=new Random();

    /** A line for this occasion, with its words filled in. extra: pairs of token and value. */
    public static String say(MarketAPI m,String key,String... extra){return say(Chair.of(m),m,key,extra);}
    /** The same from anybody else on this world, such as its official. */
    public static String say(PersonAPI leader,MarketAPI m,String key,String... extra){
        // Officials speak the way their government does. Rebels are rebels everywhere.
        List<String> pool=leader==null||leader.getFaction()==null?null:lines.get(voice(key,leader.getFaction().getId()));
        if(pool==null)pool=lines.get(key);
        if(pool==null||pool.isEmpty()){
            Global.getLogger(Talk.class).error("Rebels: "+FILE+" has no lines for "+key);
            return "The leader waits for you to speak.";
        }
        int last=-1;
        MemoryAPI mem=leader==null?null:leader.getMemoryWithoutUpdate();
        if(mem!=null&&mem.contains(SAID+key))last=mem.getInt(SAID+key);
        int at=pick(pool.size(),last,roll);
        if(mem!=null)mem.set(SAID+key,at);
        return fill(pool.get(at),words(m,leader,extra));
    }
    static String voice(String key,String faction){return key+"@"+faction;}
    /** An index below size, never the last one used unless it is the only one. */
    static int pick(int size,int last,Random r){
        if(size<2||last<0||last>=size)return r.nextInt(Math.max(1,size));
        int at=r.nextInt(size-1);
        return at>=last?at+1:at;
    }
    private static Map<String,String> words(MarketAPI m,PersonAPI leader,String... extra){
        Map<String,String> out=new HashMap<>();
        String name=sector().getPlayerPerson().getName().getFirst();
        if(name==null||name.isBlank())name=sector().getPlayerPerson().getNameString();
        out.put("name",name==null||name.isBlank()?"Captain":name);
        out.put("planet",m.getName());
        out.put("gov",m.getFaction().getPersonNamePrefix());
        String he=leader==null?"they":leader.getHeOrShe();
        out.put("he",he);out.put("He",Misc.ucFirst(he));
        out.put("him",leader==null?"them":leader.getHimOrHer());
        out.put("his",leader==null?"their":leader.getHisOrHer());
        for(int i=0;i+1<extra.length;i+=2)out.put(extra[i],extra[i+1]);
        return out;
    }
    private static final java.util.regex.Pattern TOKEN=java.util.regex.Pattern.compile("\\$([A-Za-z]+)");
    /** An unknown token is left as it is: visible in a test, harmless in a game. */
    static String fill(String line,Map<String,String> words){
        return TOKEN.matcher(line).replaceAll(r->java.util.regex.Matcher.quoteReplacement(words.getOrDefault(r.group(1),r.group())));
    }
}
