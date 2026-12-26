package upa;

import java.util.*;

/**
 * Where the depot's track runs between the facility cards, and where its trains are on it. Plain geometry in the
 * screen's own units (y grows upward), so it can be tested without the game. TrainPanel draws it.
 *
 * Every card is reached from below. Cards in the depot's row share the track under that row; another row has its own,
 * joined to the first through the gap beside the leftmost card. Nothing ever crosses a card.
 */
final class TrainLine {
    /** A built facility's card: its lower left corner and width. {@code open} is false while a raid has it shut. */
    record Card(Facility facility,float x,float y,float w,boolean open){float middle(){return x+w/2;}}
    /** A train on its way: its front is {@code head} along the path, which can lie past either end. */
    record Train(Path path,float head,boolean back){}

    /** How far below a card the track runs, half the gap between cards, how sharply it bends, and each of two tracks' place off the middle. */
    static final float DROP=12, HALF_GAP=9, BEND=8, LANE=3.5f;
    /** The nearest two trains may come, a little under the distance between two tracks. */
    private static final float APART=6;
    /** Length of one car, from one car to the next, and of the train. */
    static final float CAR=11, PITCH=13, LENGTH=PITCH*4-2;
    private static final float SPEED=105, PULL=120, UNLOAD=1, REST=.8f;

    private final Card depot;
    private final List<Card> stops=new ArrayList<>();
    private final float trunk;
    /** One track and one train for the Underground Depot, two of each for the Hidden Arsenal. */
    private final boolean twin;
    final List<Path> openTrack=new ArrayList<>(), shutTrack=new ArrayList<>();
    /** Every turn of the timetable is as long as the longest trip. */
    private float turn;
    /** The second train's start, and how many calls it is ahead of the first. */
    private float shift;
    private int ahead;

    TrainLine(List<Card> cards,boolean twin){
        this.twin=twin;
        Card hub=null;
        float left=Float.MAX_VALUE,width=0;
        for(Card c:cards){if(c.facility==Facility.DEPOT)hub=c;if(c.x<left){left=c.x;width=c.w;}}
        depot=hub;trunk=left+width+HALF_GAP;
        if(hub==null||cards.size()<2)return;
        var open=new ArrayList<Path>();var shut=new ArrayList<Path>();
        for(Card c:cards){
            if(c==hub)continue;
            boolean running=hub.open&&c.open;
            if(running){stops.add(c);turn=Math.max(turn,2*drive(route(c).length)+UNLOAD+REST);}
            for(Path p:twin?List.of(route(c).beside(LANE),route(c).beside(-LANE)):List.of(route(c)))(running?open:shut).add(p);
        }
        merge(open,openTrack);merge(shut,shutTrack);
        if(twin&&!stops.isEmpty())timetable();
    }

    /**
     * A train turning off cuts across the other track, so the second one's start is picked: the two never touch, and
     * as often as can be one is on its way out while the other comes back.
     */
    private void timetable(){
        record Start(int calls,float shift,float worth){}
        var starts=new ArrayList<Start>();
        for(int calls=0;calls<stops.size();calls++)for(int i=0;i<16;i++){
            ahead=calls;shift=turn*i/16;
            starts.add(new Start(calls,shift,worth()));
        }
        // The liveliest first, so that only a few need the slow look at how close the trains come.
        starts.sort(Comparator.comparingDouble((Start s)->-s.worth));
        Start best=null;float most=-1;
        for(Start s:starts){
            ahead=s.calls;shift=s.shift;
            float room=room(most);
            if(room>most){most=room;best=s;}
            if(most>=APART)break;
        }
        ahead=best.calls;shift=best.shift;
    }
    /** How much of the time the trains pass each other, and how seldom the line is empty. */
    private float worth(){
        float busy=0;
        for(float t=0;t<turn*stops.size();t+=.1f){
            var out=trains(t);
            if(!out.isEmpty())busy++;
            if(out.size()==2&&out.get(0).back!=out.get(1).back)busy+=2;
        }
        return busy;
    }
    /** The closest two trains come to each other, or the first distance found that is no better than {@code least}. */
    private float room(float least){
        float room=60;
        for(float t=0;t<turn*stops.size();t+=.05f){
            var out=trains(t);
            if(out.size()<2)continue;
            Train one=out.get(0),two=out.get(1);
            float[] m=one.path.at(one.head-LENGTH/2),n=two.path.at(two.head-LENGTH/2);
            if(Math.hypot(m[0]-n[0],m[1]-n[1])>LENGTH+APART)continue;
            for(float a=0;a<=LENGTH;a+=4){
                float d=one.head-a;if(d<0||d>one.path.length)continue;
                float[] p=one.path.at(d);
                for(float b=0;b<=LENGTH;b+=4){
                    float e=two.head-b;if(e<0||e>two.path.length)continue;
                    float[] q=two.path.at(e);
                    room=Math.min(room,(float)Math.hypot(p[0]-q[0],p[1]-q[1]));
                }
            }
            if(room<=least)return room;
        }
        return room;
    }

    /** From the depot's card to another's, bends rounded off. */
    Path route(Card to){
        var p=new ArrayList<float[]>();
        float y=depot.y-DROP;
        p.add(new float[]{depot.middle(),depot.y});p.add(new float[]{depot.middle(),y});
        if(Math.abs(to.y-depot.y)>=10){p.add(new float[]{trunk,y});y=to.y-DROP;p.add(new float[]{trunk,y});}
        p.add(new float[]{to.middle(),y});p.add(new float[]{to.middle(),to.y});
        return Path.through(p);
    }

    /** The trains out on the line {@code t} seconds in. One standing under a card is not among them. */
    List<Train> trains(float t){
        var out=new ArrayList<Train>();
        if(stops.isEmpty())return out;
        train(t,0,out);
        if(twin)train(t+shift,ahead,out);
        return out;
    }
    private void train(float t,int first,List<Train> out){
        int n=(int)(t/turn);t-=n*turn;
        Card c=stops.get((n+first)%stops.size());
        Path p=route(c);
        float one=drive(p.length);
        boolean back=t>=one+UNLOAD;
        if(back)t-=one+UNLOAD;
        if(t>=one)return;
        if(back)p=p.reversed();
        // With two tracks a train keeps to its right, so one coming back passes beside one going out.
        if(twin)p=p.beside(LANE);
        // Bends are a little shorter or longer on a side track; the timetable goes by the middle.
        out.add(new Train(p,driven(t,one)/reach(route(c).length)*reach(p.length),back));
    }
    /** From standing under one card to standing under the next, the whole train out of sight at both ends. */
    private static float reach(float length){return length+LENGTH;}
    private static float drive(float length){return reach(length)/SPEED+SPEED/PULL;}
    /** How far a train has come: it pulls away, runs level and brakes to a stand. */
    private static float driven(float t,float whole){
        float gain=SPEED/PULL,level=whole-gain;
        if(t<gain)return PULL*t*t/2;
        if(t<level)return SPEED*(t-gain/2);
        float rest=whole-t;
        return SPEED*(whole-gain)-PULL*rest*rest/2;
    }

    /** Routes share most of their track. Each stretch is kept once, so soft edges are not drawn over each other. */
    private static void merge(List<Path> routes,List<Path> out){
        var straight=new TreeMap<String,List<float[]>>();
        var bends=new HashSet<String>();
        for(Path p:routes)for(Leg l:p.legs){
            float[] a=l.at(0),b=l.at(l.length);
            if(l.radius!=0){
                boolean swap=a[0]>b[0]||a[0]==b[0]&&a[1]>b[1];
                String ends=Math.round((swap?b:a)[0]*4)+" "+Math.round((swap?b:a)[1]*4)+" "+Math.round((swap?a:b)[0]*4)+" "+Math.round((swap?a:b)[1]*4);
                if(bends.add(ends))out.add(new Path(List.of(l)));
                continue;
            }
            boolean upright=Math.abs(b[1]-a[1])>Math.abs(b[0]-a[0]);
            int along=upright?1:0;
            straight.computeIfAbsent((upright?"v":"h")+Math.round(a[1-along]*4),k->new ArrayList<>()).add(new float[]{Math.min(a[along],b[along]),Math.max(a[along],b[along]),a[1-along]});
        }
        for(var e:straight.entrySet()){
            var list=e.getValue();list.sort(Comparator.comparingDouble(s->s[0]));
            float[] now=null;
            for(float[] s:list){
                if(now!=null&&s[0]<=now[1]+.01f){now[1]=Math.max(now[1],s[1]);continue;}
                if(now!=null)out.add(piece(now,e.getKey().startsWith("v")));
                now=s.clone();
            }
            out.add(piece(now,e.getKey().startsWith("v")));
        }
    }
    private static Path piece(float[] s,boolean upright){
        return new Path(List.of(new Leg(upright?s[2]:s[0],upright?s[0]:s[2],upright?(float)(Math.PI/2):0,0,s[1]-s[0])));
    }

    /** A straight stretch (radius 0) or a bend: to the left with a radius above zero, to the right with one below. */
    record Leg(float x,float y,float heading,float radius,float length){
        /** Place at {@code d} along it, then the direction to its right. */
        float[] at(float d){
            double h=heading,sx=Math.cos(h),sy=Math.sin(h);
            if(radius==0)return new float[]{(float)(x+sx*d),(float)(y+sy*d),(float)sy,(float)-sx};
            double cx=x-sy*radius,cy=y+sx*radius,n=h+d/radius;
            return new float[]{(float)(cx+Math.sin(n)*radius),(float)(cy-Math.cos(n)*radius),(float)Math.sin(n),(float)-Math.cos(n)};
        }
        Leg beside(float right){
            float r=radius==0?0:radius+right;
            return new Leg((float)(x+Math.sin(heading)*right),(float)(y-Math.cos(heading)*right),heading,r,radius==0?length:length*r/radius);
        }
        Leg reversed(){
            float[] end=at(length);
            return new Leg(end[0],end[1],(float)Math.atan2(end[2],-end[3])+(float)Math.PI,-radius,length);
        }
    }
    static final class Path {
        final List<Leg> legs;
        final float length;
        Path(List<Leg> legs){this.legs=legs;float n=0;for(Leg l:legs)n+=l.length;length=n;}

        static Path through(List<float[]> p){
            var out=new ArrayList<Leg>();
            for(int i=1;i<p.size();i++){
                float[] a=p.get(i-1),b=p.get(i);
                float dx=b[0]-a[0],dy=b[1]-a[1],len=Math.abs(dx)+Math.abs(dy),h=(float)Math.atan2(dy,dx);
                float ux=dx/len,uy=dy/len,from=i==1?0:BEND,to=i==p.size()-1?0:BEND;
                out.add(new Leg(a[0]+ux*from,a[1]+uy*from,h,0,len-from-to));
                if(to==0)continue;
                float[] c=p.get(i+1);
                boolean left=dx*(c[1]-b[1])-dy*(c[0]-b[0])>0;
                out.add(new Leg(b[0]-ux*BEND,b[1]-uy*BEND,h,left?BEND:-BEND,(float)(BEND*Math.PI/2)));
            }
            return new Path(out);
        }
        float[] at(float d){
            for(Leg l:legs){if(d<=l.length)return l.at(Math.max(0,d));d-=l.length;}
            Leg end=legs.get(legs.size()-1);
            return end.at(end.length);
        }
        /** Distances worth a point between two places: both ends, and close enough together that bends look round. */
        List<Float> marks(float from,float to){
            var out=new ArrayList<Float>();
            out.add(from);
            float d=0;
            for(Leg l:legs){
                int n=l.radius==0?1:8;
                for(int i=0;i<=n;i++){float m=d+l.length*i/n;if(m>from+.05f&&m<to-.05f&&m>out.get(out.size()-1)+.05f)out.add(m);}
                d+=l.length;
            }
            out.add(to);
            return out;
        }
        Path beside(float right){var out=new ArrayList<Leg>();for(Leg l:legs)out.add(l.beside(right));return new Path(out);}
        Path reversed(){var out=new ArrayList<Leg>();for(int i=legs.size()-1;i>=0;i--)out.add(legs.get(i).reversed());return new Path(out);}
    }
}
