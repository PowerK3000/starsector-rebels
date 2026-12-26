package upa;

import java.util.Collection;
import java.util.Set;

/** Engine-free decisions for freed nations: names, flags, the garrison and what the strategic AI should want. */
final class NationRules {
    private NationRules(){}

    // ---- Names ----
    /** A number below limit, hashed from an id, so it is the same in every campaign and after every load. */
    static int spread(String id,int limit){
        // String.hashCode leaves neighbouring ids in neighbouring buckets; the multiplier spreads them.
        return id==null?0:((id.hashCode()*0x9E3779B9)>>>16)%limit;
    }
    /** What the game's faction list shows of a name before cutting it off. */
    static final int WIDTH=20;
    /**
     * A name for a nation of this kind. None comes back until all forty have been used: a kind that has run out of its
     * own borrows an unused one. A name too like one already taken waits until its kind has nothing else.
     *
     * @param taken the names of every nation the campaign has had, and of every other faction in the game
     */
    static String name(String world,String id,NationCharacter character,Collection<String> taken){
        int count=NationNames.ALL.size(), first=spread(id,count);
        for(boolean own:new boolean[]{true,false}){
            String near=null;
            for(int i=0;i<count;i++){
                NationNames.Name n=NationNames.ALL.get((first+i)%count);
                if(own!=(n.character()==character)||has(taken,n.name()))continue;
                boolean alike=false;
                for(String other:taken)if(other!=null&&NationNames.alike(n.name(),other)){alike=true;break;}
                if(!alike)return n.name();
                if(near==null)near=n.name();
            }
            if(near!=null)return near;
        }
        // The forty-first nation of a campaign: unique, because a world founds only one.
        return NationNames.ALL.get(first).name()+" of "+world;
    }
    private static boolean has(Collection<String> names,String name){
        for(String other:names)if(name.equalsIgnoreCase(other))return true;
        return false;
    }
    static String titled(String name){
        NationNames.Name n=NationNames.of(name);
        return n==null?article(name):n.titled();
    }
    /** Which of the two pages of its kind a new nation gets: the one no living nation of that kind has. */
    static int page(String id,int firsts,int seconds){return firsts==seconds?1+spread(id,2):firsts<seconds?1:2;}
    /** The player's own movement gives its name to the first world it frees; later ones add the world to it. */
    static String chosen(String movement,String world,Collection<String> taken){
        return taken.contains(movement)?movement+" of "+world:movement;
    }
    static String article(String name){
        return name.regionMatches(true,0,"the ",0,4)?"the "+name.substring(4):"the "+name;
    }

    // ---- Flags ----
    /** The base game's own player flags, player_logo00 to player_logo17. Numbered from 1; 0 is none. */
    static final int FLAGS=18;
    private static final String FLAG_FILE="graphics/factions/custom/player_logo";
    static String art(int flag,boolean crest){
        if(flag<1||flag>FLAGS)throw new IllegalArgumentException("No nation flag "+flag);
        return FLAG_FILE+String.format(java.util.Locale.ROOT,"%02d",flag-1)+(crest?"_crest.png":"_flag.png");
    }
    /** The number of the flag with this logo, or 0 if it is not one of ours to give. */
    static int flagOf(String logo){
        for(int n=1;n<=FLAGS;n++)if(art(n,false).equals(logo))return n;
        return 0;
    }
    /**
     * A random flag nobody has: first one no nation ever flew, then one whose nation is gone. Living holds the player's
     * flag as well. Twelve nations and a player never fill eighteen flags, so the second list is never empty.
     */
    static int flag(java.util.Random rng,Set<Integer> used,Set<Integer> living){
        for(boolean fresh:new boolean[]{true,false}){
            java.util.List<Integer> free=new java.util.ArrayList<>();
            for(int n=1;n<=FLAGS;n++)if(!living.contains(n)&&!(fresh&&used.contains(n)))free.add(n);
            if(!free.isEmpty())return free.get(rng.nextInt(free.size()));
        }
        return 0;
    }

    // ---- Occupation ----
    /**
     * Is a world that once had its own nation under someone else's rule? Not under its own flag, and not with the
     * Independents, who take a freed world in when every slot is full.
     */
    static boolean occupied(String slot,String owner){
        return owner!=null&&!owner.equals(slot)&&!"independent".equals(owner)&&!"player".equals(owner);
    }

    // ---- Garrison ----
    /** Fighters who leave the network for the garrison, and the share of garrison damage they make good. */
    record Join(int fighters,float relief){}
    /** At most this share of the network's reserve joins; the rest stay as its cadre, as after a Reform. */
    static final float JOIN=.5f;
    /**
     * After a won ground battle Nexerelin already counts half the surviving column as the new garrison, so those
     * fighters (counted) must leave the books or they would serve twice. If the garrison is still short, more follow
     * until it is whole or the limit is reached. Nobody makes a garrison stronger than full.
     *
     * @param gap       share of the garrison missing, 0 to 1
     * @param garrison  strength of the full garrison
     * @param fighter   strength of one fighter on the same scale
     */
    static Join join(int reserve,int counted,float gap,float garrison,float fighter){
        int limit=(int)(Math.max(0,reserve)*JOIN), first=Math.min(Math.max(0,counted),limit);
        if(!(gap>0)||!(garrison>0)||!(fighter>0)||!Float.isFinite(garrison)||!Float.isFinite(fighter))return new Join(first,0);
        gap=Math.min(1,gap);
        int more=(int)Math.min(limit-first,Math.ceil((double)gap*garrison/fighter));
        return new Join(first+more,Math.min(gap,more*fighter/garrison));
    }

    // ---- The strategic AI's concern: our former rulers want us back ----
    /** Concerns of this kind a nation holds at once. The AI acts on two concerns a meeting; these must not crowd it. */
    static final int PARTNERS=2;
    /** Relation at or below which a weaker power fears a stronger one: the edge of Inhospitable. */
    static final float WARY=-.25f;
    /**
     * Does this power fear the ruler? It broke from the same ruler, or is at war with it, or is weaker and on bad terms.
     * The ruler's own ally never does.
     */
    static boolean fears(boolean sameRuler,boolean allied,boolean hostile,float relation,float theirs,float ruler){
        return !allied&&(sameRuler||hostile||relation<=WARY&&ruler>theirs);
    }
    /** How likely this partner is to be picked: the strong first, and those who broke from the same ruler twice over. */
    static float weight(boolean sameRuler,float strength){
        return Math.max(1,Politics.fin(strength))*(sameRuler?2:1);
    }
    /**
     * Priority before Nexerelin's own modifiers. It acts on a concern from 75, and gives 100 to helping an ally at
     * war, so this starts level with that and rises by up to 40 as the ruler outgrows us.
     */
    static float priority(float ours,float ruler){
        ours=Math.max(0,Politics.fin(ours));ruler=Math.max(0,Politics.fin(ruler));
        return 100+(ruler>0?40*ruler/(ruler+ours):0);
    }
}
