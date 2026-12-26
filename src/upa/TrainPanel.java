package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.ui.*;
import java.awt.Color;
import java.util.*;
import org.lwjgl.opengl.GL11;

/**
 * Trains running between the depot and the other facilities on the underground screen, in the gaps between the cards.
 * A picture only: it changes nothing and saves nothing. The idea of a moving line on the colony screen comes from the
 * Maglev in Ashes of the Domain; the drawing and the code are this mod's own.
 *
 * UndergroundLabels meets the cards on its walk each frame. The picture goes on the game's outermost panel, just above
 * the colony screen and below the menus, pickers and tooltips opened from it. It must not go among the cards: with
 * Grand Colonies, which lays them out itself, one more child there leaves the whole screen blank.
 */
final class TrainPanel extends BaseCustomUIPanelPlugin {
    /** The track is the red of the card frames, so it reads as part of the screen. */
    private static final Color TRACK=new Color(142,38,34), SHUT=new Color(62,30,31), GLOW=new Color(210,52,40),
        CAR=new Color(214,138,112), ENGINE=new Color(255,224,194), LAMP=new Color(255,150,96);

    /** Seconds to appear, about as long as the colony screen takes. */
    private static final float FADE=.5f;

    private record Seen(UIComponentAPI card,Facility facility){}
    private final List<Seen> cards=new ArrayList<>();
    private UIPanelAPI holder;
    private CustomPanelAPI panel;
    private Underground books;
    private float t, pace;
    private TrainLine line;
    private List<TrainLine.Card> lineCards;
    private boolean lineTwin;
    private boolean broken,covered;

    void begin(){cards.clear();covered=false;}
    /** The facility picker belongs to the colony screen, so it opens below this picture and would be drawn over. */
    void cover(){covered=true;}
    void meet(UIComponentAPI card){
        Facility f=facility(card,0);
        if(f!=null)cards.add(new Seen(card,f));
    }

    /** After the walk: puts the picture up once there are cards to join. Null when the screen has closed. */
    void end(Underground u){
        books=u;
        if(u==null){if(panel!=null)holder.removeComponent(panel);panel=null;return;}
        if(broken||panel!=null||cards.isEmpty())return;
        holder=UndergroundLabels.root();
        if(holder==null)return;
        t=pace=0;
        // Drawn from the cards' own places, so its size does not matter; a small one never gets in the mouse's way.
        panel=Global.getSettings().createCustom(1,1,this);
        holder.addComponent(panel).inBL(0,0);
    }
    /** The facility a card shows, from the title written on it. */
    private static Facility facility(UIComponentAPI node,int depth){
        if(node instanceof LabelAPI l&&l.getText()!=null){
            String title=l.getText().trim();
            for(Facility f:Facility.BUILT)for(int level=1;level<=f.max;level++)if(title.equals(Art.name(f,level)))return f;
        }
        if(depth<3&&node instanceof UIPanelAPI p)for(UIComponentAPI c:p.getChildrenCopy2()){Facility f=facility(c,depth+1);if(f!=null)return f;}
        return null;
    }

    /** Frame times waver, and a train moved by each one as it comes looks unsteady. This follows them gently, so its steps stay even. */
    @Override public void advance(float amount){
        amount=Math.min(.1f,amount);
        pace=pace==0?amount:pace+(amount-pace)*.05f;
        t+=pace;
    }
    @Override public void render(float alpha){
        if(broken||covered||books==null)return;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try{
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glShadeModel(GL11.GL_SMOOTH);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
            draw(alpha*Math.min(1,t/FADE));
        }catch(RuntimeException ex){
            // A picture that cannot be drawn must never take the screen with it.
            broken=true;
            Global.getLogger(TrainPanel.class).error("Rebels: the underground trains could not be shown",ex);
        }finally{GL11.glPopAttrib();}
    }
    private void draw(float alpha){
        var built=new ArrayList<TrainLine.Card>();
        for(Seen s:cards){
            if(books.level(s.facility)<1)continue;
            PositionAPI p=s.card.getPosition();
            built.add(new TrainLine.Card(s.facility,p.getX(),p.getY(),p.getWidth(),books.shutDays(s.facility)==0));
        }
        boolean twin=books.level(Facility.DEPOT)>1;
        if(line==null||twin!=lineTwin||!built.equals(lineCards)){line=new TrainLine(built,twin);lineCards=built;lineTwin=twin;}
        // A dark bed keeps the track clear of a bright world behind it.
        for(var p:line.shutTrack)strip(p,0,p.length,3.5f,3,Color.BLACK,.45f*alpha,.45f*alpha);
        for(var p:line.openTrack)strip(p,0,p.length,3.5f,3,Color.BLACK,.45f*alpha,.45f*alpha);
        for(var p:line.openTrack)strip(p,0,p.length,1,5,GLOW,.16f*alpha,.16f*alpha);
        for(var p:line.shutTrack)strip(p,0,p.length,1.6f,1,SHUT,alpha,alpha);
        for(var p:line.openTrack)strip(p,0,p.length,1.6f,1,TRACK,alpha,alpha);
        for(var train:line.trains(t)){
            var p=train.path();float head=train.head(),tail=head-TrainLine.LENGTH;
            // Light thrown ahead of the engine, and the warm trail the train leaves on the rail.
            strip(p,head,head+30,1.6f,4,LAMP,.75f*alpha,0);
            strip(p,tail-60,tail,1.6f,2,LAMP,0,.6f*alpha);
            strip(p,tail,head,4,6,LAMP,.2f*alpha,.2f*alpha);
            for(int i=0;i<4;i++){
                float front=head-i*TrainLine.PITCH;
                strip(p,front-TrainLine.CAR,front,4.6f,1,i==0?ENGINE:CAR,alpha,alpha);
            }
        }
    }
    /**
     * A band along the track between two places, {@code soft} wide at its fading edges and shading from one strength to
     * another. What lies past either end of the path is under a card and left out, so a train slides from beneath it.
     */
    private static void strip(TrainLine.Path p,float from,float to,float wide,float soft,Color c,float a0,float a1){
        float d0=Math.max(0,from),d1=Math.min(p.length,to);
        if(d1<=d0)return;
        var marks=p.marks(d0,d1);
        float in=Math.max(0,wide/2-soft/2),out=wide/2+soft/2;
        for(float[] side:new float[][]{{-out,-in,0,1},{-in,in,1,1},{in,out,1,0}}){
            GL11.glBegin(GL11.GL_QUAD_STRIP);
            for(float d:marks){
                float[] at=p.at(d);float a=a0+(a1-a0)*(d-from)/(to-from);
                point(at,side[0],c,a*side[2]);point(at,side[1],c,a*side[3]);
            }
            GL11.glEnd();
        }
    }
    private static void point(float[] at,float right,Color c,float alpha){
        GL11.glColor4f(c.getRed()/255f,c.getGreen()/255f,c.getBlue()/255f,alpha);
        GL11.glVertex2f(at[0]+at[2]*right,at[1]+at[3]*right);
    }
}
