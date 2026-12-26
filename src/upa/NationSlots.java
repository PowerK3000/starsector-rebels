package upa;

import java.util.Set;

/** Pure twelve-slot allocation rule, kept separate for a fast trial without campaign state. */
final class NationSlots {
    static final int COUNT=12;
    static String id(int n){return "rebels_nation_"+(n<10?"0":"")+n;}
    static boolean contains(String candidate){return number(candidate)>0;}
    /** 1 to 12, or 0 for anything that is not a slot. */
    static int number(String candidate){
        if(candidate!=null)for(int n=1;n<=COUNT;n++)if(id(n).equals(candidate))return n;
        return 0;
    }
    static String choose(Set<String> occupied,String preferred){return choose(occupied,preferred,Set.of());}
    /** Slots a fallen nation may still come back to (remembered) go last, so few nations ever change colour. */
    static String choose(Set<String> occupied,String preferred,Set<String> remembered){
        if(contains(preferred)&&!occupied.contains(preferred))return preferred;
        for(int n=1;n<=COUNT;n++)if(!occupied.contains(id(n))&&!remembered.contains(id(n)))return id(n);
        for(int n=1;n<=COUNT;n++)if(!occupied.contains(id(n)))return id(n);
        return null;
    }
    /**
     * The slot a freed world takes, or null when all are full. A nation whose other worlds outlived the loss of its
     * home still flies its slot and takes the home back, unless the slot has since gone to a different nation.
     */
    static String claim(String old,Set<String> occupied,boolean reassigned,Set<String> remembered){
        if(contains(old)&&occupied.contains(old)&&!reassigned)return old;
        return choose(occupied,old,remembered);
    }
}
