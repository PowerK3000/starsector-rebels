package upa;

/** Small grammar helpers for sentences built from numbers and names. */
final class Words {
    private Words(){}
    /** "1 day", "2 days", "1,200 fighters". */
    static String count(int n,String one,String many){return String.format("%,d",n)+" "+(n==1?one:many);}
    /** Makes text safe to use inside a format string. A name from another mod may hold a percent sign, which would close the game.
     *  Only for addPara calls that take highlights: the plain ones print the text as it is, doubled signs included. */
    static String literal(String text){return text==null?"":text.replace("%","%%");}
    /** A commodity id as words, for text the player reads. */
    static String goods(String id){return id==null?"":id.replace('_',' ');}
}
