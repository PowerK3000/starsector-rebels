package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import exerelin.campaign.intel.groundbattle.IndustryForBattle;
import exerelin.campaign.intel.groundbattle.plugins.MarketMapDrawer;
import java.awt.Color;
import java.util.*;
import org.lwjgl.opengl.GL11;

/**
 * Marks open ground on the battle map: a grey frame and "Neutral" on a place nobody holds, then the taker's colour and
 * "Won over" while that side keeps it. Everything lives on the map panel, which is built anew each time the screen is
 * drawn and not at all once the battle is over, so there is nothing to put back.
 */
final class GroundMarks {
    static final Color NEUTRAL=new Color(178,178,170);
    private static final float TAG=18;
    /** Where one card sits on the map, measured from the map's top left as the game places it. */
    private record Frame(float x,float y,Color color){}
    private final List<Frame> frames=new ArrayList<>();

    /** Call once the cards are on the map, so the labels lie above them. A map is never lost for want of a label. */
    static GroundMarks add(LocalBattle b,CustomPanelAPI map){
        GroundMarks out=new GroundMarks();
        try{
            for(IndustryForBattle site:b.getIndustries()){
                Integer mark=NeutralGround.mark(b.open==null?null:b.open.get(site.getIndustry().getId()),site.heldByAttacker);
                var at=site.getPosOnMap();
                if(mark==null||at==null)continue;
                Color color=mark==NeutralGround.OPEN?NEUTRAL:b.getSide(mark==NeutralGround.RISING).getFaction().getBaseUIColor();
                out.frames.add(new Frame(at.x,at.y,color));
                tag(map,at.x,at.y,mark==NeutralGround.OPEN?"Neutral":"Won over",color);
            }
        }catch(RuntimeException ex){LocalBattle.LOG.error("Rebels: open ground could not be marked on the map",ex);}
        return out;
    }
    /** A dark strip along the foot of the site's picture, small enough to leave the card's troops and tooltip alone. */
    private static void tag(CustomPanelAPI map,float x,float y,String text,Color color){
        float width=MarketMapDrawer.getIndustryImageWidth()-8, picture=MarketMapDrawer.getIndustryImageWidth()/2;
        CustomPanelAPI strip=map.createCustomPanel(width,TAG,new BaseCustomUIPanelPlugin(){
            private PositionAPI at;
            @Override public void positionChanged(PositionAPI p){at=p;}
            @Override public void renderBelow(float alpha){
                if(at!=null)box(at.getX(),at.getY(),at.getWidth(),at.getHeight(),Color.black,.8f*alpha,true);
            }
        });
        TooltipMakerAPI words=strip.createUIElement(width,TAG,false);
        words.addPara(text,color,0).setAlignment(Alignment.MID);
        strip.addUIElement(words).inTL(0,1);
        map.addComponent(strip).inTL(x,y+picture-TAG);
    }
    /** Borders round the marked cards; at is the map's own place on screen. */
    void render(PositionAPI at,float alpha){
        if(at==null||frames.isEmpty())return;
        float w=MarketMapDrawer.getIndustryPanelWidth(), h=MarketMapDrawer.getIndustryPanelHeight();
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try{
            for(Frame f:frames){
                float left=at.getX()+f.x, bottom=at.getY()+at.getHeight()-f.y-h;
                box(left-2,bottom-2,w+4,h+4,f.color,alpha,false);
                box(left-3,bottom-3,w+6,h+6,f.color,alpha,false);
            }
        }finally{GL11.glPopAttrib();}
    }
    private static void box(float x,float y,float w,float h,Color c,float alpha,boolean filled){
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(c.getRed()/255f,c.getGreen()/255f,c.getBlue()/255f,Math.max(0,Math.min(1,alpha)));
        GL11.glBegin(filled?GL11.GL_QUADS:GL11.GL_LINE_LOOP);
        GL11.glVertex2f(x,y);GL11.glVertex2f(x+w,y);GL11.glVertex2f(x+w,y+h);GL11.glVertex2f(x,y+h);
        GL11.glEnd();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }
}
