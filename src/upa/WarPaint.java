package upa;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Turns a faction's flag into its set of war icons, following the art the base game made for the Sindrian Diktat's civil
 * war: the same skull, split mark and damage, with this faction's emblem in place of the Diktat's. Every number here was
 * tuned by eye against that art. Engine-free: pictures in, pictures out.
 */
final class WarPaint{
    /** A square picture: red, green and blue planes of n*n values from 0 to 255, first row at the top. */
    static final class Pic{
        final int n;final double[][] c;
        Pic(int n){this.n=n;c=new double[3][n*n];}
        double lum(int i){return .3*c[0][i]+.59*c[1][i]+.11*c[2][i];}
        double max(int i){return Math.max(c[0][i],Math.max(c[1][i],c[2][i]));}
        double min(int i){return Math.min(c[0][i],Math.min(c[1][i],c[2][i]));}
    }
    /** The base game's pictures the icons are built from. */
    static final class Source{
        Pic flag,skull,early,late;
        /** The six damage pictures, from untouched to total ruin. */
        final Pic[] wounds=new Pic[6];
    }
    static final int SIZE=64;
    private static final int MARK=40,WORK=320;
    /** Damage pictures behind the bar's five marks. The heavier of the game's two severe stages stands at three quarters. */
    private static final int[] STAGES={0,1,2,4,5};
    /** Outline of the skull and of the two halves of the gash, traced from the game's pictures. */
    private static final double[][] SKULL={{103,17},{126,12},{150,10},{176,14},{199,26},{216,46},{226,74},{228,104},{233,126},{234,152},{229,170},{213,186},{209,214},{205,244},{192,262},{172,266},{146,283},{120,266},{98,262},{86,244},{82,214},{78,186},{66,172},{60,150},{61,126},{66,104},{68,74},{78,46}};
    private static final double[][] GASH_TOP={{158,-10},{238,-10},{300,130},{385,290},{462,425},{360,295},{268,160}};
    private static final double[][] GASH_LOW={{308,428},{390,520},{445,585},{500,670},{585,810},{500,810},{425,655},{365,540}};

    private final Source art;
    private final double[] skullMask,skullShade,red,gash;
    private final double[][][] layers=new double[5][][];

    WarPaint(Source art){
        this.art=art;
        skullMask=polygon(SIZE,290,SKULL);
        skullShade=blur(skullMask,SIZE,1.6);
        double[] a=polygon(MARK,800,GASH_TOP),b=polygon(MARK,800,GASH_LOW);
        gash=new double[MARK*MARK];
        for(int i=0;i<gash.length;i++)gash[i]=Math.max(a[i],b[i]);
        red=liftRed();
        Pic clean=fit(square(art.flag),0,0,0,SIZE);
        for(int k=1;k<5;k++)layers[k]=layer(art.wounds[k],clean);
    }

    // ---- The icons

    Pic skull(Pic crest){
        Pic flag=square(crest);double[][] tint=colours(flag);double[] main=tint[0],second=tint[1];
        boolean plain=plain(flag);Emblem e=new Emblem(flag,18,SIZE);Pic own=plain?fit(flag,0,0,0,SIZE):null,out=new Pic(SIZE);
        double[][] stops=new double[6][3];double[] at={0,.18,.42,.6,.78,1};
        for(int c=0;c<3;c++){
            stops[0][c]=main[c]*.03;stops[1][c]=main[c]*.22;stops[2][c]=main[c]*.82;
            stops[3][c]=clamp(main[c]*1.05+second[c]*.12);stops[4][c]=main[c]*.25+second[c]*.75;stops[5][c]=second[c]*.6+255*.4;
        }
        for(int y=0;y<SIZE;y++)for(int x=0;x<SIZE;x++){
            int i=y*SIZE+x;
            double v=unit(1.05-.95*Math.exp(-(sq((x-34)/22.)+sq(y/13.))))*(.55+.45*Math.exp(-sq((y-30)/24.))),low=.5*Math.exp(-sq((y-60)/11.));
            // The drawing stays the game's: its reds become the flag's main colour and its bright bone the second.
            double g=art.skull.c[1][i]/Math.max(art.skull.c[0][i],40),tone=unit(.72*(art.skull.lum(i)/215)+.28*unit(g/.85));
            int s=1;while(s<5&&tone>at[s])s++;
            double part=(tone-at[s-1])/(at[s]-at[s-1]);
            for(int c=0;c<3;c++){
                double a;
                // A plain grey flag is never recoloured behind the skull.
                if(plain)a=own.c[c][i];
                else{
                    a=clamp(main[c]*1.12+18)*v;a+=(main[c]*.6+second[c]*.4-a)*low;
                    a=mix(a,mix(main[c]*.15,clamp(main[c]*.6+20),e.inner[i]),e.shape[i]);
                }
                a*=1-skullShade[i]*.6;
                out.c[c][i]=clamp(mix(a,mix(stops[s-1][c],stops[s][c],part),skullMask[i]));
            }
        }
        return out;
    }

    /** The split mark. The one with the grey disc behind it stands before the middle of the bar, as in the game. */
    Pic split(Pic crest,boolean disc){
        Pic flag=square(crest);int n=WORK;
        // Every emblem fills about nine tenths of the icon, however much room its flag leaves around it.
        double[] wide=new Emblem(flag,-40,n).shape;int x0=n,x1=0,y0=n,y1=0;
        for(int y=0;y<n;y++)for(int x=0;x<n;x++)if(wide[y*n+x]>.5){x0=Math.min(x0,x);x1=Math.max(x1,x);y0=Math.min(y0,y);y1=Math.max(y1,y);}
        double extent=x1<x0?256:Math.max(x1-x0,y1-y0)*336./n;
        int margin=(int)Math.max(-100,Math.min(90,Math.rint((256-extent/.92)/2)));
        Emblem e=new Emblem(flag,margin,n);
        double[] halo=blur(e.shape,n,6),inside=blur(e.shape,n,3),smooth=blur(e.inner,n,1.2),body=new double[n*n],lit=new double[n*n];
        for(int y=0;y<n;y++)for(int x=0;x<n;x++){
            int i=y*n+x;halo[i]=unit((halo[i]-.03)*9);
            double in=step(inside[i],.6,.9),line=step(slope(smooth,n,x,y)*n,9,30)*in;
            body[i]=in*(1-.95*line)*(.6+.4*step(1-y/(double)n,.2,.8));lit[i]=e.inner[i]*in*(1-line*.3);
        }
        double[] solid=shrink(e.shape,n),h=shrink(halo,n),b=shrink(body,n),l=shrink(lit,n);
        Pic out=new Pic(MARK);
        double[][] grey={{14,14,15},{92,93,94},{222,222,223}},blood={{66,2,0},{255,26,12},{255,186,176}},deep={{60,3,0},{150,14,6},{240,128,118}};
        double[] wash={255,218,215},splash={255,150,142};
        for(int y=0;y<MARK;y++)for(int x=0;x<MARK;x++){
            int i=y*MARK+x;double u=x/(double)MARK,v=y/(double)MARK,m=red[i];
            double round=disc?step(.37-Math.hypot(u+.0125-.5,v+.0125-.56),-.012,.012):0,near=step(.93-(u+v),-.03,.03);
            double core=step(.17-Math.hypot(u+.0125-.505,v+.0125-.54),-.012,.012)*m;
            for(int c=0;c<3;c++){
                double a=mix(mix(mix(229,196,round),mix(splash[c],wash[c],near),m),255,h[i]);
                double p=mix(tone(grey,c,b[i],l[i]),tone(blood,c,b[i],l[i]),m);p=mix(p,tone(deep,c,b[i],l[i]),core);
                out.c[c][i]=clamp(mix(mix(a,p,solid[i]),3,gash[i]));
            }
        }
        return resize(out,SIZE);
    }

    /** The emblem at one of the Damage bar's five marks (0 to 4). */
    Pic damage(Pic crest,int mark){
        int k=STAGES[mark];Pic flag=square(crest),s=art.wounds[k],out=new Pic(SIZE);
        Pic c=k==0?fit(flag,0,0,0,SIZE):k<5?fit(flag,-6,0,0,SIZE):fit(flag,-14,0,-14,SIZE);
        double[] fire=null;
        if(k==4){
            fire=new double[SIZE*SIZE];
            for(int i=0;i<fire.length;i++){double r=s.c[0][i],g=s.c[1][i],b=s.c[2][i];fire[i]=step(r-b,55,100)*step(g-b*.8,10,30)*step(g,34,60);}
            double[] soft=blur(fire,SIZE,.6);for(int i=0;i<fire.length;i++)fire[i]=Math.max(fire[i],soft[i]);
        }
        double[] metal={1.06,.95,.88},dust={26,23,21},wear={20,18,17},ash={1.25,1.05,.95};
        for(int y=0;y<SIZE;y++)for(int x=0;x<SIZE;x++){
            int i=y*SIZE+x;
            if(k==0){
                double shine=.34*Math.exp(-(sq((x-25)/17.)+sq((y-20)/16.)));
                for(int q=0;q<3;q++)out.c[q][i]=clamp(c.c[q][i]+(255-c.c[q][i])*shine);
            }else if(k<5){
                // Torn plating and scorched holes keep their own colour instead of the emblem's.
                double dim=unit((150-c.lum(i))/150),m=layers[k][0][i],gone=step(.66+.16*dim-m,0,.2);
                for(int q=0;q<3;q++){
                    double a=clamp(c.c[q][i]*layers[k][q][i])+dim*step(1-m,.05,.3)*(1-gone)*wear[q];
                    a=mix(a,s.lum(i)*metal[q]+dim*dust[q]*step(m,.12,.4),gone);
                    out.c[q][i]=clamp(fire==null?a:mix(a,s.c[q][i],fire[i]));
                }
            }else{
                // Total ruin: the game's own scene with the Diktat's colour taken out and this emblem faint in the smoke.
                double r=s.c[0][i],g=s.c[1][i],b=s.c[2][i],theirs=y>24?step(r-g,14,34)*step(b-g,3,14):0;
                double hot=step(r-b,95,140)*step(g-b*.9,22,48),show=.42*step(y,24,31)*(1-step(y,44,54))*(1-hot);
                for(int q=0;q<3;q++)out.c[q][i]=clamp(mix(mix(s.c[q][i],s.lum(i)*ash[q],theirs),c.c[q][i]*.55,show));
            }
        }
        return out;
    }

    // ---- Reading the flag

    /** An emblem's shape apart from the flag's background, and the drawing inside it. */
    private static final class Emblem{
        final double[] shape,inner;
        Emblem(Pic flag,int margin,int n){
            Pic c=fit(flag,margin,0,0,n);double[] bg=background(flag);int size=n*n,count=0;
            shape=new double[size];inner=new double[size];double[] in=new double[size];
            for(int i=0;i<size;i++){
                shape[i]=step(Math.sqrt(sq(c.c[0][i]-bg[0])+sq(c.c[1][i]-bg[1])+sq(c.c[2][i]-bg[2])),28,95);
                if(shape[i]>.6)in[count++]=c.lum(i);
            }
            if(count==0)return;
            in=Arrays.copyOf(in,count);Arrays.sort(in);
            double lo=in[(int)(.04*(count-1))],hi=in[(int)(.96*(count-1))];
            if(hi-lo<=40)return;
            // The rarer shade is the drawing, whether it is the lighter one or the darker one.
            boolean flip=in[count/2]>(lo+hi)/2;
            for(int i=0;i<size;i++){double t=unit((c.lum(i)-lo)/(hi-lo));inner[i]=flip?1-t:t;}
        }
    }
    /** The colour an emblem lies on: the flag's corner, unless a border or a corner design hides a much commoner colour along the edge. */
    private static double[] background(Pic flag){
        int n=flag.n,ring=20;double[][] sum=new double[512][4];double[] corner=new double[3];
        for(int c=0;c<3;c++){for(int y=3;y<12;y++)for(int x=3;x<12;x++)corner[c]+=flag.c[c][y*n+x];corner[c]/=81;}
        int all=0,like=0;double[] most=null;
        for(int y=0;y<n;y++)for(int x=0;x<n;x++){
            if(x>=ring&&y>=ring&&x<n-ring&&y<n-ring)continue;
            int i=y*n+x,b=0;double far=0;
            for(int c=0;c<3;c++){double v=flag.c[c][i];b=b*8+(int)Math.min(7,Math.max(0,v)/32);far=Math.max(far,Math.abs(v-corner[c]));}
            for(int c=0;c<3;c++)sum[b][c]+=flag.c[c][i];
            sum[b][3]++;all++;if(far<40)like++;
        }
        for(double[] v:sum)if(most==null||v[3]>most[3])most=v;
        return most[3]>like*1.4&&most[3]>all*.3?new double[]{most[0]/most[3],most[1]/most[3],most[2]/most[3]}:corner;
    }
    private static double chroma(double[] c){return Math.max(c[0],Math.max(c[1],c[2]))-Math.min(c[0],Math.min(c[1],c[2]));}
    private static double top(double[] c){return Math.max(c[0],Math.max(c[1],c[2]));}
    private static double lum(double[] c){return .3*c[0]+.59*c[1]+.11*c[2];}
    private static boolean plain(Pic flag){double[] bg=background(flag);return chroma(bg)<=12&&top(bg)>40&&top(bg)<200;}
    /** The flag's main colour and its bright second colour. */
    static double[][] colours(Pic flag){
        if(plain(flag))return new double[][]{{140,143,148},{250,250,250}};
        Pic small=resize(flag,128);double[][] sum=new double[512][4];
        for(int i=0;i<128*128;i++){
            int b=0;for(int c=0;c<3;c++)b=b*8+(int)Math.min(7,Math.max(0,small.c[c][i])/32);
            for(int c=0;c<3;c++)sum[b][c]+=small.c[c][i];sum[b][3]++;
        }
        List<double[]> found=new ArrayList<>();
        for(double[] s:sum)if(s[3]>.012*128*128)found.add(new double[]{s[0]/s[3],s[1]/s[3],s[2]/s[3],s[3]/(128*128)});
        double[] main=background(flag);
        if(chroma(main)<=40){double best=-1;for(double[] f:found){double v=chroma(f)*Math.pow(f[3],.4);if(v>best){best=v;main=new double[]{f[0],f[1],f[2]};}}}
        if(chroma(main)<=40)main=new double[]{150,158,170};
        // A dark flag keeps a deep colour instead of being pushed to neon.
        double bright=Math.min(1,top(main)/200),scale=(138+80*bright)/Math.max(top(main),1);
        for(int c=0;c<3;c++)main[c]*=scale;
        double grey=lum(main);for(int c=0;c<3;c++)main[c]+=(grey-main[c])*.22*(1-bright);
        double[] second=null;double best=-1;
        for(double[] f:found){
            double far=0;for(int c=0;c<3;c++)far=Math.max(far,Math.abs(f[c]/Math.max(top(f),1)-main[c]/top(main)));
            double v=lum(f)+.5*chroma(f);if(far>.22&&lum(f)>85&&v>best){best=v;second=new double[]{f[0],f[1],f[2]};}
        }
        if(second==null)second=new double[]{main[0]*.35+165,main[1]*.35+165,main[2]*.35+165};
        double up=250/top(second);for(int c=0;c<3;c++)second[c]=clamp(second[c]*up);
        double pale=Math.max(0,Math.min(.6,(150-lum(second))/150));double[] bone={255,226,205};
        for(int c=0;c<3;c++)second[c]=mix(second[c],bone[c],pale);
        return new double[][]{main,second};
    }

    // ---- Reading the game's art

    /** What a damage picture does to the metal beneath it, as a multiplier per pixel with the Diktat's own lines averaged out. */
    private static double[][] layer(Pic s,Pic clean){
        int n=SIZE,size=n*n;double[] ratio=new double[size],weight=new double[size],edge=new double[size],ground=new double[size];
        for(int y=0;y<n;y++)for(int x=0;x<n;x++){
            int i=y*n+x;ratio[i]=Math.max(0,Math.min(2.2,s.c[0][i]/Math.max(clean.c[0][i],40)));
            edge[i]=slope(clean.c[0],n,x,y);weight[i]=Math.exp(-sq(edge[i]/14))+.004;ground[i]=clean.min(i)>205?1:0;
        }
        double[] rw=blur(times(ratio,weight),n,.8),w=blur(weight,n,.8),near=blur(ground,n,2.2),wide=blur(ground,n,7);
        double[][] out=new double[3][size];
        for(int c=0;c<3;c++){
            // The colour of the light is read only from the plain background.
            double[] cast=new double[size];for(int i=0;i<size;i++)cast[i]=s.c[c][i]/Math.max(s.c[0][i],1)*ground[i];
            double[] a=blur(cast,n,2.2),b=blur(cast,n,7);
            for(int i=0;i<size;i++){
                double have=step(near[i],.02,.12),tint=a[i]/Math.max(near[i],1e-3)*have+b[i]/Math.max(wide[i],1e-3)*(1-have);
                out[c][i]=(edge[i]<8?ratio[i]:rw[i]/w[i])*Math.max(0,Math.min(1.05,tint));
            }
        }
        return out;
    }
    /** Lifts the blood off the game's two split marks, pixel by pixel. */
    private double[] liftRed(){
        int n=MARK,size=n*n;double[] sum=new double[size],known=new double[size];
        for(Pic p:new Pic[]{art.early,art.late})for(int i=0;i<size;i++){
            double hi=p.max(i),sat=unit((p.c[0][i]-Math.max(p.c[1][i],p.c[2][i]*.97))/Math.max(hi,1));
            // Pure white and black hold no colour, so they say nothing about where the red is.
            double w=(1-step(-hi,-30,-8))*(hi>240&&sat<.05?.02:1)*(hi<30?.05:1);
            sum[i]+=step(sat,.05,.13)*w;known[i]+=w;
        }
        double[] a=blur(sum,n,.9),b=blur(known,n,.9),f=new double[size],out=new double[size];
        for(int i=0;i<size;i++){double c=unit(known[i]);f[i]=sum[i]/Math.max(known[i],1e-6)*c+a[i]/Math.max(b[i],1e-6)*(1-c);}
        for(int y=0;y<n;y++)for(int x=0;x<n;x++){
            // A speck that disagrees with most of its neighbours is left over from the Diktat's outline.
            double[] around=new double[9];int k=0;
            for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++)around[k++]=f[Math.max(0,Math.min(n-1,y+dy))*n+Math.max(0,Math.min(n-1,x+dx))];
            Arrays.sort(around);int i=y*n+x;
            boolean speck=f[i]>.03&&f[i]<.97||Math.abs(f[i]-around[4])>.9&&known[i]<.2;
            out[i]=x>=34?0:unit(speck?around[4]:f[i]);
        }
        return out;
    }

    // ---- Drawing tools

    private static double tone(double[][] shades,int c,double body,double lit){return mix(mix(shades[0][c],shades[1][c],body),shades[2][c],lit*.8);}
    private static double sq(double v){return v*v;}
    private static double unit(double v){return Math.max(0,Math.min(1,v));}
    private static double clamp(double v){return Math.max(0,Math.min(255,v));}
    private static double mix(double a,double b,double t){return a+(b-a)*t;}
    private static double step(double v,double lo,double hi){double t=unit((v-lo)/(hi-lo));return t*t*(3-2*t);}
    private static double[] times(double[] a,double[] b){double[] o=new double[a.length];for(int i=0;i<o.length;i++)o[i]=a[i]*b[i];return o;}
    private static double slope(double[] a,int n,int x,int y){
        int l=Math.max(0,x-1),r=Math.min(n-1,x+1),u=Math.max(0,y-1),d=Math.min(n-1,y+1);
        return Math.hypot((a[y*n+r]-a[y*n+l])/(r-l),(a[d*n+x]-a[u*n+x])/(d-u));
    }
    static double[] blur(double[] a,int n,double s){
        int r=(int)(3*s)+1;double[] k=new double[2*r+1],mid=new double[n*n],out=new double[n*n];double sum=0;
        for(int i=-r;i<=r;i++)sum+=k[i+r]=Math.exp(-sq(i/s)/2);
        for(int i=0;i<k.length;i++)k[i]/=sum;
        for(int y=0;y<n;y++)for(int x=0;x<n;x++){double v=0;for(int i=-r;i<=r;i++)v+=k[i+r]*a[y*n+Math.max(0,Math.min(n-1,x+i))];mid[y*n+x]=v;}
        for(int y=0;y<n;y++)for(int x=0;x<n;x++){double v=0;for(int i=-r;i<=r;i++)v+=k[i+r]*mid[Math.max(0,Math.min(n-1,y+i))*n+x];out[y*n+x]=v;}
        return out;
    }
    /** How much of each pixel lies inside an outline drawn on a square of the given size. */
    private static double[] polygon(int n,double size,double[][] p){
        double[] out=new double[n*n];int s=8;
        for(int y=0;y<n;y++)for(int x=0;x<n;x++){
            int hits=0;
            for(int j=0;j<s;j++)for(int i=0;i<s;i++){
                double px=(x+(i+.5)/s)*size/n,py=(y+(j+.5)/s)*size/n;boolean in=false;
                for(int a=0,b=p.length-1;a<p.length;b=a++)
                    if((p[a][1]>py)!=(p[b][1]>py)&&px<(p[b][0]-p[a][0])*(py-p[a][1])/(p[b][1]-p[a][1])+p[a][0])in=!in;
                if(in)hits++;
            }
            out[y*n+x]=hits/(double)(s*s);
        }
        return out;
    }
    private static Pic square(Pic p){return p.n==256?p:resize(p,256);}
    /** The flag with some pixels cut from each side (or room added, when negative), shifted, at icon size. */
    private static Pic fit(Pic flag,int cut,int dx,int dy,int n){
        int w=256-2*cut;Pic view=new Pic(w);double[] bg=background(flag);
        for(int y=0;y<w;y++)for(int x=0;x<w;x++){
            int u=x+cut+dx,v=y+cut+dy;boolean off=u<0||v<0||u>255||v>255;
            for(int c=0;c<3;c++)view.c[c][y*w+x]=off?bg[c]:flag.c[c][v*256+u];
        }
        return resize(view,n);
    }
    static Pic resize(Pic p,int n){
        if(p.n==n)return p;
        // Resampling overshoots at hard edges, and a byte past 255 would come out black.
        Pic out=new Pic(n);for(int c=0;c<3;c++){out.c[c]=scale(p.c[c],p.n,p.n,n);for(int i=0;i<n*n;i++)out.c[c][i]=clamp(out.c[c][i]);}
        return out;
    }
    private static double[] shrink(double[] a,int n){double[] o=scale(a,n,n,MARK);for(int i=0;i<o.length;i++)o[i]=unit(o[i]);return o;}
    /** Lanczos resampling, which keeps thin lines sharp at icon size. */
    static double[] scale(double[] a,int w,int h,int n){
        double[] mid=new double[n*h],out=new double[n*n];double[][] kx=kernel(w,n),ky=kernel(h,n);
        for(int x=0;x<n;x++){int from=(int)kx[x][0];for(int y=0;y<h;y++){double v=0;for(int i=1;i<kx[x].length;i++)v+=kx[x][i]*a[y*w+from+i-1];mid[y*n+x]=v;}}
        for(int y=0;y<n;y++){int from=(int)ky[y][0];for(int x=0;x<n;x++){double v=0;for(int i=1;i<ky[y].length;i++)v+=ky[y][i]*mid[(from+i-1)*n+x];out[y*n+x]=v;}}
        return out;
    }
    private static double[][] kernel(int from,int to){
        double ratio=from/(double)to,s=Math.max(1,ratio),reach=3*s;double[][] out=new double[to][];
        for(int i=0;i<to;i++){
            double mid=(i+.5)*ratio;int a=Math.max(0,(int)(mid-reach+.5)),b=Math.min(from,(int)(mid+reach+.5));
            double[] k=new double[b-a+1];k[0]=a;double sum=0;
            for(int j=a;j<b;j++){double t=(j+.5-mid)/s,v=Math.abs(t)<1e-9?1:Math.abs(t)>=3?0:3*Math.sin(Math.PI*t)*Math.sin(Math.PI*t/3)/(Math.PI*Math.PI*t*t);k[j-a+1]=v;sum+=v;}
            for(int j=1;j<k.length;j++)k[j]/=sum;
            out[i]=k;
        }
        return out;
    }
}
