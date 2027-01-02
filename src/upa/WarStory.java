package upa;

import java.util.*;
import java.util.function.Predicate;

/**
 * One story from data/config/war_events.csv and the rule that picks which one a month of war gets. The month's dice in
 * Politics.step decide how far the bars move; the story is chosen afterwards to match them, so the texts can be
 * added to or cut without touching the balance of the war. No engine references, so tests can drive it directly.
 */
record WarStory(String id,char side,int size,boolean wreck,String where,boolean ground,String title,String line,
                String effect,String effectText,String stores){
    /** Months before a story may be told again anywhere in the sector. */
    static final int REST=24;
    /** A month whose random Damage reaches this gets a story in which something is destroyed. */
    static final int WRECK=4;
    /** How much likelier a story written for this kind of world is than one that fits anywhere. */
    static final int LOCAL=3;
    /** Share of the network one story moves, by size: a small, a medium and a large swing. */
    static final float[] SHARE={0,.03f,.05f,.10f};

    /** Size class of a Control swing: 0 none, 1 up to four points, 2 up to nine, 3 above. */
    static int size(int swing){int n=Math.abs(swing);return n==0?0:n<5?1:n<10?2:3;}

    static WarStory parse(String id,String side,String size,String wreck,String where,String ground,String title,String line,
                          String effect,String effectText,String stores){
        if(id==null||id.isBlank()||title.isBlank()||line.isBlank()||side.length()!=1||"RGN".indexOf(side.charAt(0))<0)
            throw new IllegalArgumentException("war_events.csv: bad row "+id);
        int n="0sml".indexOf(size);
        if(n<0||size.length()!=1||(n==0)!=(side.charAt(0)=='N'))throw new IllegalArgumentException("war_events.csv: bad size in "+id);
        return new WarStory(id,side.charAt(0),n,"1".equals(wreck),where,"1".equals(ground),title,line,effect,effectText,stores);
    }

    /**
     * The story for a month in which chance moved Control by swing and Damage by harm. held is Control after the
     * month: a bar stuck at either end did not move, but the side holding it still had the month. A story that
     * destroys something is only told when Damage really rose. Null only when nothing in the table fits.
     */
    static WarStory pick(Collection<WarStory> all,int swing,int harm,float held,Predicate<WarStory> fits,Map<String,Integer> told,int turn,Random r){
        char side=swing>0?'R':swing<0?'G':held>=100?'R':held<=0?'G':'N';
        int size=side=='N'?0:Math.max(1,size(swing));
        boolean wreck=harm>=WRECK;
        // Loosened one step at a time: a neighbouring size before a repeat, a repeat before the wrong kind of story.
        List<WarStory> pool=new ArrayList<>();
        for(int off=0;off<=2&&pool.isEmpty();off++)for(WarStory s:all)
            if(s.side==side&&s.wreck==wreck&&Math.abs(s.size-size)==off&&fresh(s,told,turn)&&fits.test(s))pool.add(s);
        if(pool.isEmpty()){
            WarStory oldest=null;
            for(WarStory s:all)if(s.side==side&&s.wreck==wreck&&fits.test(s)
                &&(oldest==null||told.getOrDefault(s.id,-REST)<told.getOrDefault(oldest.id,-REST)))oldest=s;
            if(oldest==null)for(WarStory s:all)if(s.side==side&&!s.wreck&&fits.test(s)&&(oldest==null
                ||told.getOrDefault(s.id,-REST)<told.getOrDefault(oldest.id,-REST)))oldest=s;
            return oldest;
        }
        int total=0;for(WarStory s:pool)total+=s.weight();
        int at=r.nextInt(total);
        for(WarStory s:pool)if((at-=s.weight())<0)return s;
        return pool.get(pool.size()-1);
    }
    private int weight(){return "any".equals(where)?1:LOCAL;}
    private static boolean fresh(WarStory s,Map<String,Integer> told,int turn){Integer t=told.get(s.id);return t==null||turn-t>=REST;}

    /**
     * Posts what the rebels won or lost to the books of the network leading the war. room is how many more people on
     * this world would fight: a story never enlists more than that. Returns signed amounts by kind, empty when the
     * stores had nothing to lose or no space to gain.
     */
    Map<String,Integer> settle(Underground u,int room){
        Map<String,Integer> out=new LinkedHashMap<>();
        if(u==null||stores.isEmpty())return out;
        float share=SHARE[Math.max(1,size)];
        for(String token:stores.trim().split("\\s+")){
            boolean gain=token.charAt(0)=='+';
            String kind=token.substring(1);
            int n=switch(kind){
                case "fighters" -> gain?Ledger.join(u,Math.min(Math.max(0,room),part(share,u.enlisted())),false,title):Ledger.leave(u,part(share,u.personnel.reserve),false,title);
                case "marines" -> Ledger.join(u,Math.min(Math.max(0,room),part(share/2,u.enlisted())),true,title);
                case "leavers" -> Ledger.leave(u,part(share,u.personnel.reserve),true,title);
                case "drill" -> u.personnel.promote(part(share,u.personnel.militia()));
                // Stores turn over faster than people do, so goods and money move three times the share.
                case "supplies" -> gain?Ledger.depositSupplies(u,Ledger.Source.STORY,part(3*share,u.storage()),title)
                    :take(u.supplies,part(3*share,u.supplies),x->Ledger.spendSupplies(u,Ledger.Use.SEIZURE,x,title));
                case "credits" -> gain?Ledger.depositCredits(u,Ledger.Source.STORY,Math.max(500*Underground.scale(u.size),part(5*share,u.upkeep())),title)
                    :take(u.credits,part(3*share,u.credits),x->Ledger.spendCredits(u,Ledger.Use.SEIZURE,x,title));
                case "weapons" -> gain?arm(u,share):disarm(u,share);
                default -> throw new IllegalArgumentException("war_events.csv: unknown stores "+token+" in "+id);
            };
            if(n>0)out.merge(kind,gain||"drill".equals(kind)?n:-n,Integer::sum);
        }
        return out;
    }
    private static int part(float share,int of){return of<=0?0:Math.max(1,Math.round(share*of));}
    private static int take(int held,int n,java.util.function.IntPredicate post){n=Math.min(held,n);return n>0&&post.test(n)?n:0;}
    /** Counted in heavy armaments, one crate each, the way the hidden stores show them. */
    private int arm(Underground u,float share){
        int crates=Math.max(1,Math.round(share*Math.max(u.kits,u.enlisted()/10f)/2));
        Ledger.equip(u,Ledger.Source.STORY,crates,title);return crates;
    }
    private int disarm(Underground u,float share){
        int crates=Math.min(u.kits/2,Math.max(1,Math.round(2*share*u.kits/2)));
        Ledger.loseKits(u,Ledger.Use.SEIZURE,2*crates,title);return crates;
    }

    private static final Map<String,String> NAMES=Map.of("fighters","fighters","leavers","fighters","marines","marines","supplies","supplies",
        "credits","credits","weapons","heavy armaments");
    /** What the network gained or lost. Exact figures only for the player's own books; a stranger's are anyone's guess. */
    static String told(Map<String,Integer> moved,boolean own){
        List<String> up=new ArrayList<>(),down=new ArrayList<>();
        Integer drill=moved.get("drill");
        for(var e:moved.entrySet()){
            if("drill".equals(e.getKey()))continue;
            String what=NAMES.get(e.getKey());
            int n=Math.abs(e.getValue());
            (e.getValue()>0?up:down).add(!own?what:String.format(Locale.US,"%,d ",n)+(n==1&&what.endsWith("s")&&!"supplies".equals(what)?what.substring(0,what.length()-1):what));
        }
        StringBuilder b=new StringBuilder();
        String who=own?"Your network":"The rebels";
        if(!up.isEmpty())b.append(who).append(own?" gains ":" gain ").append(join(up)).append('.');
        if(!down.isEmpty())b.append(b.length()>0?" ":"").append(who).append(own?" loses ":" lose ").append(join(down)).append('.');
        if(drill!=null)b.append(b.length()>0?" ":"").append(own?String.format(Locale.US,"%,d of your fighters finish",drill):"Some of the rebels finish").append(" marine training.");
        return b.toString();
    }
    private static String join(List<String> l){
        return l.size()==1?l.get(0):String.join(", ",l.subList(0,l.size()-1))+" and "+l.get(l.size()-1);
    }
}
