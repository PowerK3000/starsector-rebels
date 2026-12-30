package upa;

import static upa.NationCharacter.capital;

/** Engine-free: a nation's page in the faction list, written from its own record in the base game's manner. */
final class NationStory {
    private NationStory(){}
    /** Shown for a slot nobody holds. The same words stand in data/strings/descriptions.csv. */
    static final String NOBODY="A nation founded by a world that won its independence.";
    /** The base game's own faction pages run from 90 to 150 words. Sentences the page can do without stop here. */
    static final int WORDS=150;
    /** A war up to this long counts as a short one, as it does for the Federalist's claim. */
    static final int SHORT=9;

    static String page(Nations.Identity n,NationCharacter c){
        boolean second=n.page==2;
        String opening=opening(n,c.kind(second)), kept="", manner=c.manner(second);
        // A player's own name has no entry, and neither has one from an older version.
        NationNames.Name name=n.led?null:NationNames.of(n.name);
        if(name!=null)opening+=" "+name.origin();
        if(n.led)kept+=" Its name and flag were chosen by a starship captain who led the uprising and holds no office in the state.";
        if(n.regained>0)kept+=" "+conquest(n);
        String extra="";
        for(String line:new String[]{n.unaligned?LOOSE:"",n.months>0?war(n):""})
            if(!line.isEmpty()&&words(opening+extra+" "+line+kept+" "+manner)<=WORDS)extra+=" "+line;
        return opening+extra+kept+"\n\n"+manner;
    }
    private static final String LOOSE="The world had been counted as independent before the war as well, and what it is independent of now remains a matter of discussion.";

    private static String opening(Nations.Identity n,String kind){
        NationNames.Name name=NationNames.of(n.name);
        String is=capital(n.article)+(name!=null&&name.plural()&&!n.led?" are ":" is ")+kind, world=world(n);
        if(n.cycle<=0){
            // Nations founded before their history was kept say only what is known.
            return n.from==null
                ?is+" established on "+world+" after a civil war of which few reliable records remain. Official histories refer to the losing side only as the former administration, and requests for anything more specific are passed to an archive that has not yet opened."
                :is+" established on "+world+" after a civil war against "+ruler(n)+". The war is within living memory, yet no two accounts agree on how long it lasted or what settled it, and independence is celebrated on an approximate date.";
        }
        String war=n.months>0?span(n.months)+" of civil war":"a civil war", when=" in cycle "+n.cycle;
        if(n.page==2)return is+" and the successor on "+world+" to "+ruler(n)+(n.won
            ?", whose garrison was defeated"+when+" after "+war+"."
            :", whose forces left"+when+" after "+war+". There was no surrender, and the two sides have never agreed on who won.");
        return is+" established on "+world+when+", when "+(n.won
            ?war+" ended in the defeat of the garrison kept there by "+ruler(n)+"."
            :ruler(n)+", after "+war+", gave up trying to hold the place, an outcome that one side describes as a victory and the other as a redeployment.");
    }
    private static String world(Nations.Identity n){return n.world==null?"its home world":n.world;}
    private static String ruler(Nations.Identity n){return n.unaligned?"the previous local authorities":n.from==null?"its former rulers":n.from;}

    /** What the war left behind. Months and damage as the record has them. */
    private static String war(Nations.Identity n){
        if(n.months<=SHORT)return n.damage<Bars.DAMAGE_STEP
            ?"The fighting was brief and did little lasting damage, so that visitors who ask to see the battlefields are usually shown the same one."
            :n.damage<Bars.FRACTURE
            ?"The war was a short one, although it did enough damage that repairs took up a large part of the new government's first budget."
            :"The war was short by the standards of the Sector and still left much of the settled area in ruins, and each side has published figures to show that the other was responsible.";
        return n.damage<Bars.DAMAGE_STEP
            ?"The war did remarkably little damage for its length, and both sides have since put this forward as evidence of their own restraint."
            :n.damage<Bars.FRACTURE
            ?"The war left damage behind it, and the bill for repairs passed to the new government along with everything else."
            :"Much of the settled area was in ruins by the end, and a good part of the population was living in temporary shelter.";
    }
    private static String conquest(Nations.Identity n){
        String until="another uprising in cycle "+n.regained+".";
        if(n.conqueror!=null&&n.conqueror.equals(n.from))return capital(n.conqueror)+" later took the world back and held it until "+until;
        return capital(world(n))+" was later conquered by "+(n.conqueror==null?"an outside power":n.conqueror)+" and remained under occupation until "+until;
    }
    /** The line of news when a world wins its freedom, or wins it back. */
    static String news(Nations.Identity n,String world){
        return n.regained>0?world+" has won back its freedom. The government of "+n.article+" has returned."
            :world+" has declared its independence as "+n.article+".";
    }
    static int words(String text){return text.trim().split("\\s+").length;}
    private static final String[] COUNT={"","one month","two months","three months","four months","five months","six months","seven months",
        "eight months","nine months","ten months","eleven months","a year"};
    static String span(int months){
        return months<COUNT.length?COUNT[Math.max(1,months)]:months<17?"more than a year":months<20?"a year and a half":"nearly two years";
    }
}
