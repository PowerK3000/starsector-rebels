package upa;

import static upa.NationCharacter.*;

import java.util.List;

/**
 * Engine-free: the forty names a nation can take, eight to a character. Each stands alone,
 * as the base game's factions do, and brings the sentence of its page that says where it came from. The sentences hold
 * for any war, because a character that has run out borrows a name from another.
 */
final class NationNames {
    private NationNames(){}

    /** @param article "the " or nothing: companies and place names stand alone, as Tri-Tachyon does */
    record Name(NationCharacter character,String name,String article,boolean plural,String origin){
        String titled(){return article+name;}
    }

    static final List<Name> ALL=List.of(
        the(AVENGER,"Varrine Dominion","It is named for Ansa Varr, a dockworker who led the first strike and did not live to see the last one."),
        the(AVENGER,"Tarsian Front","It is named for Tarsis Yard, where its first column was raised, and of which little else is remembered."),
        the(AVENGER,"Ascendancy","The name was chosen early in the war, before anything had been won."),
        the(AVENGER,"Dominion","The word was chosen in place of republic by a narrow vote of the officers present."),
        the(AVENGER,"Vanguard","It takes its name from the first column to take up arms, which is still honored above the rest of the forces."),
        the(AVENGER,"Iron Vanguard","The iron is the hull plating its first volunteers cut from cargo haulers, a piece of which is issued to every new officer."),
        the(AVENGER,"Crimson Oath","The oath was sworn during the war and binds its citizens until the last of the old rulers has answered for it."),
        many(AVENGER,"Sons of the Siege","The name belonged to a company that held out through the worst of the war, and many more people now claim to have served in it than did."),

        the(LIBERATOR,"Merovan Free State","It is named for Ido Merova, whose arrest began the uprising and whose release was its first demand."),
        the(LIBERATOR,"Askari Union","It takes its name from an old word for a soldier, which the authorities used for its members before its members did."),
        the(LIBERATOR,"Syndicate","It began as a dockworkers' syndicate with a strike fund, and the treasury is still called the strike fund."),
        the(LIBERATOR,"Ember Guard","It is named for the watch kept over the last working generator of the uprising, which is said to have been guarded day and night."),
        the(LIBERATOR,"Red Banner","The banner was a cargo tarpaulin, red because that was the color in stock. It is kept under glass."),
        the(LIBERATOR,"Broken Chain","It took its name from the sign its cells painted on doors that were safe to knock on."),
        many(LIBERATOR,"Free Stars","Its founders meant the name to cover any other world that joined them."),
        the(LIBERATOR,"Stellar Freehold","Its first decree gave every resident the air, water and deck they were already living on, and canceled all rents."),

        the(FEDERALIST,"Calderan Compact","It is named for Calder Hall, where the rival parties of the uprising agreed to settle their differences after the war. The hall remains in use."),
        the(FEDERALIST,"Ostran Republic","It is named for Lena Ostra, who drafted the constitution and lost the first election held under it."),
        the(FEDERALIST,"Solenne Covenant","It is named for Mara Solenne, its first speaker, who promised that no citizen would be governed unheard. Citizens may still ask to address the assembly in person."),
        the(FEDERALIST,"Corvane Assembly","It is named for Corvane Deck, where its first assembly met because it was the only room large enough."),
        the(FEDERALIST,"Concord","Its founders expected other worlds to join at once, and saw no reason to change the name when only one had."),
        the(FEDERALIST,"Covenant","The covenant itself is a single page, and its interpretation is still argued over."),
        the(FEDERALIST,"Coalition","It was formed by eleven parties that agreed on independence and have disagreed on much since."),
        the(FEDERALIST,"Dawn Accord","The accord was signed at dawn, after a night of talks. Several signatories later said they had not read the final text closely."),

        the(MERCHANT,"Helion Combine","Helion was a shipping line of four freighters before the war, and now holds most of the ministries."),
        alone(MERCHANT,"Novaline","Novaline was a passenger line before the war, and its ministers are still appointed as station managers."),
        the(MERCHANT,"Blackwake Consortium","Blackwake began as four insurers with a shared interest in the outcome of the war, and has never said which side it favored."),
        alone(MERCHANT,"Red Meridian","Red Meridian was the trading name of a freight exchange, and was kept so that existing contracts would stay valid."),
        the(MERCHANT,"Axiom Group","Axiom was retained to advise the uprising on its finances, and took control of the treasury when its fees could not be paid."),
        alone(MERCHANT,"Twin Star Trading","Twin Star ran cargo through the war at twice the usual rate, and bought most of the docks with the proceeds."),
        alone(MERCHANT,"Corona Freight","Corona carried the mail before the war and went on carrying it throughout, which left it one of the few institutions people still trusted."),
        alone(MERCHANT,"Triton-Vance","Triton and Vance were rival shipping houses that merged during the war. The order of the names is still disputed."),

        the(RECLUSE,"Halden Protectorate","It is named for Piet Halden, a harbor pilot who took charge when nobody else would and asked to be relieved within the month. He has not yet been replaced."),
        the(RECLUSE,"Oridian Enclave","It is named for the Oridian survey, the last expedition to visit and leave a favorable report."),
        the(RECLUSE,"Bastion","The name was given to its main fortification, and was extended to the government that moved into it."),
        the(RECLUSE,"Mandate","Its mandate was to keep order until a permanent government could be chosen, and no date was given."),
        the(RECLUSE,"Directorate","It began as the directorate that rationed air and water during the war, and the rationing has never been formally ended."),
        the(RECLUSE,"Silent Frontier","It takes its name from its first order, which shut down the navigation beacons at the edge of the system."),
        alone(RECLUSE,"Black Harbor","The harbor was blacked out during the war as a precaution, and the lights have not been turned back on."),
        the(RECLUSE,"Deepwell Collective","It is named for the well that kept its people supplied through the war, and membership is still reckoned by who drew from it."));

    private static Name the(NationCharacter c,String name,String origin){return new Name(c,name,"the ",false,origin);}
    private static Name alone(NationCharacter c,String name,String origin){return new Name(c,name,"",false,origin);}
    private static Name many(NationCharacter c,String name,String origin){return new Name(c,name,"the ",true,origin);}

    /** The entry behind a name, or null for one the player chose or an older version gave. */
    static Name of(String name){
        for(Name n:ALL)if(n.name.equals(name))return n;
        return null;
    }
    /** Two names that share a word, such as the Dominion and the Varrine Dominion, are easily mistaken for each other. */
    static boolean alike(String a,String b){
        for(String word:a.split("[ -]"))if(word.length()>3)
            for(String other:b.split("[ -]"))if(word.equalsIgnoreCase(other))return true;
        return false;
    }
}
