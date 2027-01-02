package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;
import java.util.regex.Pattern;

/**
 * The movement's words on the game's faction window, for as long as {@link Founding} holds it open. The window is the
 * game's own, so a real colony's copy of it is never touched: nothing calls this while the player opens it there. Its
 * wording is hardcoded in the core (0.98.5a, marketinfo.W), and it rebuilds the example sentence after every keypress,
 * so this has to run every frame. Anything that does not match keeps the game's words.
 */
final class FoundingWords {
    private FoundingWords(){}

    static final String FIELD="Faction name:", RENAMED="Movement:";
    private static final String WINDOW="com.fs.starfarer.campaign.ui.marketinfo.W";
    private static final int MAX_DEPTH=30;
    /** Ship, a or an, name, "the " or nothing, the name again, is or are. */
    private static final Pattern EXAMPLE=Pattern.compile("The (.+?), (a|an) (.+?) courier ship, reports that after heavy fighting, "
        +"(the )?\\3 (is|are) now in control of the Corvus star system\\.");
    private static boolean warned;

    /** The new sentence and the words to highlight in it, in the order they appear. Vanilla passes empty ones too. */
    record Line(String text,String[] highlights){}

    /** The movement's version of the example sentence, or null when the line is not that sentence. */
    static Line rising(String vanilla){
        if(vanilla==null)return null;
        var m=EXAMPLE.matcher(vanilla);
        if(!m.matches())return null;
        String ship=m.group(1), a=m.group(2), name=m.group(3), the=m.group(4)==null?"":"the";
        String holds="are".equals(m.group(5))?"hold":"holds";
        String prefix=ship.endsWith(" Intrepid")?ship.substring(0,ship.length()-" Intrepid".length()).trim():"";
        String text="Word from Corvus: "+(the.isEmpty()?"":the+" ")+name+" "+holds+" the streets. The "+ship+", "+a+" "+name
            +" courier, has the news.";
        return new Line(text,new String[]{the,holds,prefix,a});
    }

    /** Relabels the faction window if it is on screen. Never throws into the campaign loop. */
    static void apply(){
        try{find(UndergroundLabels.root(),0);}
        catch(RuntimeException|LinkageError e){
            if(!warned){warned=true;Global.getLogger(FoundingWords.class).warn("Rebels: the faction window keeps the game's words",e);}
        }
    }
    private static void find(UIComponentAPI node,int depth){
        if(node==null||depth>MAX_DEPTH)return;
        if(node.getClass().getName().equals(WINDOW)){relabel(UndergroundLabels.contents(node),0);return;}
        if(node instanceof UIPanelAPI panel)for(UIComponentAPI child:panel.getChildrenCopy2())find(child,depth+1);
    }
    private static void relabel(UIComponentAPI node,int depth){
        if(node==null||depth>MAX_DEPTH)return;
        if(node instanceof LabelAPI label&&label.getText()!=null){
            if(label.getText().trim().equals(FIELD)){
                label.setText(RENAMED);
                label.autoSizeToWidth(label.computeTextWidth(RENAMED)+2f);
                return;
            }
            Line line=rising(label.getText());
            if(line!=null){
                label.setText(line.text());
                // setText drops the highlights the window had set.
                label.setHighlight(line.highlights());
                Color color=Misc.getHighlightColor();
                label.setHighlightColors(color,color,color,color);
                return;
            }
        }
        if(node instanceof UIPanelAPI panel)for(UIComponentAPI child:panel.getChildrenCopy2())relabel(child,depth+1);
    }
}
