package upa;

import com.fs.starfarer.api.impl.campaign.ids.Factions;

/** What each side of a civil war is fighting for, told the way the base game tells it for Hector and Achilles Andrada. */
final class WarGoals{
    private WarGoals(){}
    /** power: the faction's name with its article. reformed: the Diktat after Achilles Andrada took it over. */
    static String government(String faction,String power,String place,boolean reformed){
        String backed=" The administration is backed by ";
        return switch(faction==null?"":faction){
            case Factions.PERSEAN -> "The Persean League seeks to keep "+place+" under its authority."+backed+"the leading gens, who believe the League can only stand up to the Hegemony if its worlds stand together.";
            case Factions.HEGEMONY -> "The Hegemony seeks to restore order on "+place+"."+backed+"the garrison command, who believe in martial law and in the Hegemony's right to rule in the Domain's name.";
            case Factions.TRITACHYON -> "Tri-Tachyon seeks to protect its holdings on "+place+"."+backed+"the colony's executives, who believe in progress without limits and in the company's right to run what it paid for.";
            case Factions.LUDDIC_CHURCH -> "The Luddic Church seeks to bring "+place+" back to the faith."+backed+"the local clergy, who believe in a simple life under the Church's guidance and see the uprising as the work of Moloch.";
            case Factions.LUDDIC_PATH -> "The Luddic Path seeks to purge "+place+" of the uprising."+backed+"the sworn faithful, who believe technology ruined the Sector and that anyone who defends it is an enemy of Ludd.";
            case Factions.DIKTAT -> reformed
                ?"The Sindrian Diktat seeks to restore order on "+place+"."+backed+"the Reformers, who believe in strict discipline at home and closer ties with the rest of the Sector."
                :"The Sindrian Diktat seeks to crush the uprising on "+place+"."+backed+"the Lion's Guard, who believe in the absolute power of the Supreme Executor and in swift punishment for traitors.";
            case Factions.INDEPENDENT -> "The local government seeks to stay in power on "+place+". It is backed by the merchants and port authorities, who believe in open trade and in keeping the larger powers out.";
            default -> first(power)+" seeks to keep control of "+place+"."+backed+"the garrison and the civil service, who believe in the rule of law and in the government's right to enforce it.";
        };
    }
    static String opposition(String leader,String faction,String power,String place,boolean reform,boolean common){
        if(common)return leader+" leads a common front on "+place+". Reformers and Separatists have put their differences aside until the government falls.";
        String backed=" The movement is backed by ";
        if(reform)return leader+" seeks a new charter for "+place+"."+backed+"the Reformers, who believe in elected councils and fair taxes"+(Factions.INDEPENDENT.equals(faction)?".":", and in remaining part of "+power+".");
        return leader+" seeks independence for "+place+"."+backed+"the Separatists, who believe in self-rule and in keeping the colony's wealth at home.";
    }
    private static String first(String s){return s==null||s.isEmpty()?"The government":Character.toUpperCase(s.charAt(0))+s.substring(1);}
}
