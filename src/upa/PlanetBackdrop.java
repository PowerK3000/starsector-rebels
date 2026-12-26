package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import java.awt.Color;
import org.lwjgl.opengl.GL11;

/**
 * The colony-screen backdrop for the underground view: the system's starfield, then the world itself drawn as a lit
 * sphere from its own planet texture, large and to the right, as the vanilla colony screen shows it. A faint red wash
 * marks it as the hidden side of the same world. Purely visual; any missing art simply leaves that layer out.
 */
final class PlanetBackdrop extends BaseCustomUIPanelPlugin {
    private static final int LAT=24, LON=36;
    /** Light from the upper left, as in the vanilla colony screen. */
    private static final float LX=-.55f, LY=.35f, LZ=.76f;
    private final SpriteAPI stars, surface;
    private final Color tint;
    private PositionAPI p;

    PlanetBackdrop(MarketAPI m){
        stars=sprite(m==null||m.getContainingLocation()==null?null:m.getContainingLocation().getBackgroundTextureFilename());
        PlanetAPI planet=m==null?null:m.getPlanetEntity();
        surface=planet==null||planet.getSpec()==null?null:sprite(planet.getSpec().getTexture());
        Color c=planet==null||planet.getSpec()==null?null:planet.getSpec().getPlanetColor();
        tint=c==null?Color.WHITE:c;
    }
    /** Already-loaded art only: a texture the engine has not loaded is skipped rather than loaded from disk. */
    private static SpriteAPI sprite(String path){
        if(path==null||path.isEmpty())return null;
        try{
            SpriteAPI s=Global.getSettings().getSprite(path);
            return s==null||s.getTextureId()<=0?null:s;
        }catch(RuntimeException ex){
            Global.getLogger(PlanetBackdrop.class).warn("Rebels: no backdrop art for "+path,ex);
            return null;
        }
    }

    @Override public void positionChanged(PositionAPI position){p=position;}

    @Override public void renderBelow(float alpha){
        if(p==null)return;
        float x=p.getX(),y=p.getY(),w=p.getWidth(),h=p.getHeight();
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try{
            if(stars!=null){
                // Cover the screen while keeping the starfield's aspect ratio.
                float sw=stars.getWidth(),sh=stars.getHeight(),k=Math.max(w/Math.max(1,sw),h/Math.max(1,sh));
                stars.setSize(sw*k,sh*k);
                stars.setAlphaMult(alpha);
                stars.setColor(Color.WHITE);
                stars.renderAtCenter(x+w/2,y+h/2);
                stars.setSize(sw,sh);
            }else quad(x,y,w,h,new Color(4,6,10),alpha);
            if(surface!=null)sphere(x+w*.70f,y+h*.46f,h*.62f,alpha);
            // Darken toward the panels and add the underground's faint red wash.
            quad(x,y,w,h,new Color(0,0,0,110),alpha);
            quad(x,y,w,h,new Color(70,8,14,40),alpha);
        }finally{
            GL11.glPopAttrib();
        }
    }

    /** An orthographic, lit, textured hemisphere. The texture may be padded to a power of two, hence tw and th. */
    private void sphere(float cx,float cy,float r,float alpha){
        float tw=surface.getTextureWidth(),th=surface.getTextureHeight();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
        surface.bindTexture();
        for(int i=0;i<LAT;i++){
            double a0=Math.PI*(-.5+i/(double)LAT), a1=Math.PI*(-.5+(i+1)/(double)LAT);
            GL11.glBegin(GL11.GL_QUAD_STRIP);
            for(int j=0;j<=LON;j++){
                double lon=Math.PI*(-.5+j/(double)LON);
                vertex(cx,cy,r,a1,lon,tw,th,alpha);
                vertex(cx,cy,r,a0,lon,tw,th,alpha);
            }
            GL11.glEnd();
        }
    }
    private void vertex(float cx,float cy,float r,double lat,double lon,float tw,float th,float alpha){
        float nx=(float)(Math.cos(lat)*Math.sin(lon)), ny=(float)Math.sin(lat), nz=(float)(Math.cos(lat)*Math.cos(lon));
        float light=Math.max(.08f,nx*LX+ny*LY+nz*LZ);
        GL11.glColor4f(tint.getRed()/255f*light,tint.getGreen()/255f*light,tint.getBlue()/255f*light,alpha);
        // Front half of the map: longitude -90..90 degrees maps to u 0.25..0.75.
        GL11.glTexCoord2f((float)((lon/Math.PI+.5)*.5+.25)*tw,(float)(1-(lat/Math.PI+.5))*th);
        GL11.glVertex2f(cx+r*nx,cy+r*ny);
    }
    private static void quad(float x,float y,float w,float h,Color c,float alpha){
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(c.getRed()/255f,c.getGreen()/255f,c.getBlue()/255f,c.getAlpha()/255f*alpha);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(x,y);GL11.glVertex2f(x+w,y);GL11.glVertex2f(x+w,y+h);GL11.glVertex2f(x,y+h);
        GL11.glEnd();
    }
}
