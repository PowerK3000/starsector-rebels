package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.graphics.SpriteAPI;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.log4j.Logger;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * War icons for whichever faction is being fought, painted from its own flag the first time they are needed, so factions
 * from other mods get them too. The game can only show an icon that has a file, so the mod ships blank squares and paints
 * over their textures. Nothing is written to disk or saved.
 */
final class WarIcons{
    private WarIcons(){}
    private static final Logger LOG=Global.getLogger(WarIcons.class);
    /** The base game drew this flag's icons itself, so they are used as they are. */
    static final String DIKTAT="graphics/factions/crest_sindrian_diktat.png";
    private static final String BLANK="graphics/upa/war/";
    /** Every war in the Intel list shows a skull. Only the open war shows the rest. */
    static final int SKULLS=32,SETS=4,MARKS=7;
    private static final Slots skulls=new Slots(SKULLS),sets=new Slots(SETS);
    /** Texture each blank was painted on; the game may load a file again under a new one, blank. */
    private static final Map<String,Painted> painted=new HashMap<>();
    private static final Map<String,WarPaint.Pic> flags=new HashMap<>();
    private static WarPaint paint;
    private static boolean failed;
    private record Painted(String flag,int texture){}

    /** Which flag holds which numbered blank; the one unused for longest gives its place up. */
    static final class Slots{
        private final LinkedHashMap<String,Integer> held=new LinkedHashMap<>(16,.75f,true);private final int size;
        Slots(int size){this.size=size;}
        int of(String flag){
            Integer slot=held.get(flag);
            if(slot!=null)return slot;
            if(held.size()<size)slot=held.size();
            else{String oldest=held.keySet().iterator().next();slot=held.remove(oldest);}
            held.put(flag,slot);return slot;
        }
    }

    static String skull(String crest){return DIKTAT.equals(crest)?game("resolution"):show(crest,"skull_"+(crest==null?0:skulls.of(crest)),-1);}
    static String split(String crest,boolean early){
        return DIKTAT.equals(crest)?game("resolution_imminent_attack_"+(early?"hector":"achilles")):set(crest,early?0:1);
    }
    /** mark: 0 to 4, one for each quarter of the Damage bar. */
    static String damage(String crest,int mark){
        return DIKTAT.equals(crest)?game("devastation_"+new String[]{"START","LEVEL_1","LEVEL_2","LEVEL_4","FINAL"}[mark]):set(crest,2+mark);
    }
    private static String game(String id){return Global.getSettings().getSpriteName("events","sd_"+id);}
    private static String set(String crest,int kind){return show(crest,"set_"+(crest==null?0:sets.of(crest))+"_"+kind,kind);}

    /** The painted icon's path, or the plain flag if it cannot be painted. */
    private static String show(String crest,String blank,int kind){
        if(crest==null)return game("resolution");
        if(failed)return crest;
        String path=BLANK+blank+".png";
        try{
            SpriteAPI sprite=Global.getSettings().getSprite(path);
            Painted now=painted.get(path);
            if(now!=null&&now.flag.equals(crest)&&now.texture==sprite.getTextureId())return path;
            Global.getSettings().loadTexture(path);
            sprite=Global.getSettings().getSprite(path);
            if(paint==null)paint=new WarPaint(source());
            WarPaint.Pic flag=flags.get(crest);
            if(flag==null){flag=read(crest);flags.put(crest,flag);}
            upload(sprite,kind<0?paint.skull(flag):kind<2?paint.split(flag,kind==0):paint.damage(flag,kind-2));
            painted.put(path,new Painted(crest,sprite.getTextureId()));
            return path;
        }catch(Exception|LinkageError ex){
            // Once is enough: the page asks for its icons every time it is drawn.
            failed=true;LOG.warn("Rebels: could not paint war icons from "+crest+"; showing plain flags",ex);
            return crest;
        }
    }
    private static WarPaint.Source source()throws Exception{
        WarPaint.Source s=new WarPaint.Source();
        s.flag=read(DIKTAT);s.skull=read(game("resolution"));s.early=read(game("resolution_imminent_attack_hector"));s.late=read(game("resolution_imminent_attack_achilles"));
        String[] wounds={"START","LEVEL_1","LEVEL_2","LEVEL_3","LEVEL_4","FINAL"};
        for(int i=0;i<wounds.length;i++)s.wounds[i]=read(game("devastation_"+wounds[i]));
        return s;
    }
    /** Reads a picture as a square, over dark grey where it is see-through. */
    private static WarPaint.Pic read(String path)throws Exception{
        java.awt.image.BufferedImage im;
        try(InputStream in=Global.getSettings().openStream(path)){im=javax.imageio.ImageIO.read(in);}
        if(im==null)throw new java.io.IOException("Not a picture: "+path);
        int w=im.getWidth(),h=im.getHeight();int[] rgb=im.getRGB(0,0,w,h,null,0,w);
        double[][] planes=new double[3][w*h];double[] behind={24,28,34};
        for(int i=0;i<rgb.length;i++){
            double a=(rgb[i]>>>24)/255.;
            for(int c=0;c<3;c++)planes[c][i]=(rgb[i]>>(16-8*c)&255)*a+behind[c]*(1-a);
        }
        int n=w==h?w:256;WarPaint.Pic p=new WarPaint.Pic(n);
        for(int c=0;c<3;c++)p.c[c]=w==h?planes[c]:WarPaint.scale(planes[c],w,h,n);
        return p;
    }
    private static void upload(SpriteAPI sprite,WarPaint.Pic p){
        int n=p.n;ByteBuffer b=BufferUtils.createByteBuffer(n*n*4);
        // Textures are stored bottom row first.
        for(int y=n-1;y>=0;y--)for(int x=0;x<n;x++){for(int c=0;c<3;c++)b.put((byte)(int)Math.round(p.c[c][y*n+x]));b.put((byte)255);}
        b.flip();
        int bound=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        try{
            sprite.bindTexture();
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT,1);GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH,0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS,0);GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS,0);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_S,GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_WRAP_T,GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,0,n,n,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,b);
        }finally{GL11.glPopClientAttrib();GL11.glBindTexture(GL11.GL_TEXTURE_2D,bound);}
    }
}
