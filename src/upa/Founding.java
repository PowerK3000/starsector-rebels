package upa;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.combat.EngagementResultAPI;
import com.fs.starfarer.api.ui.*;
import java.awt.Color;
import java.util.*;
import static upa.Rebels.*;

/** Movement identity chosen when the first cell is established. */
public final class Founding {
    private static final String[] CRESTS={"hegemony","tritachyon","independent","sindrian_diktat","persean","luddic_church"};
    static final String[] COLOUR_NAMES={"Red","Blue","Gold","Green","Violet","Silver"};
    static final Color[] COLOURS={new Color(220,60,52),new Color(76,150,211),new Color(213,165,65),
        new Color(111,177,112),new Color(163,110,205),new Color(190,190,190)};
    static int colourIndex(Integer rgb){
        if(rgb==null)return 0;
        for(int i=0;i<COLOURS.length;i++)if(COLOURS[i].getRGB()==rgb)return i;
        return 0;
    }
    static boolean pending(){return data()!=null&&data().foundingPending;}
    static boolean validName(String value){return value!=null&&value.trim().length()>=3&&value.trim().length()<=36&&!value.contains("%");}
    public static String crest(){
        String id=data()==null?null:data().foundingCrest;
        String sprite=crestFor(id);
        if(sprite==null)sprite=crestFor("independent");
        return sprite==null?"graphics/icons/intel/fleet_log.png":sprite;
    }
    static String flag(){
        String id=data()==null?null:data().foundingCrest;
        if(id==null||!Arrays.asList(CRESTS).contains(id))id="independent";
        try {
            FactionAPI f=sector().getFaction(id);
            if(f!=null&&f.getFactionSpec().getLogo()!=null)return f.getFactionSpec().getLogo();
        }catch(RuntimeException ex){ /* Use the crest when a faction is unavailable. */ }
        return crest();
    }
    private static String flagFor(String id,String fallback){
        FactionAPI f=sector().getFaction(id);
        return f==null||f.getFactionSpec().getLogo()==null?fallback:f.getFactionSpec().getLogo();
    }
    private static String crestFor(String id){
        if(id==null||!Arrays.asList(CRESTS).contains(id))return null;
        try { FactionAPI f=sector().getFaction(id);return f==null?null:f.getCrest(); }
        catch(RuntimeException ex){return null;}
    }
    public static Color colour(){
        Integer rgb=data()==null?null:data().foundingColour;
        return rgb==null?COLOURS[0]:new Color(rgb,true);
    }
    static void firstCell(){
        if(founded())return;
        State s=data();s.name="Local Movement";s.foundingPending=true;
        s.note("The first cell has formed.");
        queue();
    }
    static void restore(){
        showing=false;
        State s=data();
        if(!founded()){
            boolean existing=false;
            for(Politics v:s.worlds.values())if(v!=null&&v.network){existing=true;break;}
            if(existing){s.name="Local Movement";s.foundingPending=true;}
        }else if(s.objective==null)s.foundingPending=true;
        if(pending())queue();
    }
    /** Only one pending UI attempt per request. A cancelled window can be reopened from Intel. */
    static void queue(){
        if(pending())sector().addTransientScript(new Open());
    }
    private static boolean showing;
    private static class Open implements EveryFrameScript {
        boolean done;
        int ready,attempts;
        public boolean isDone(){return done;}
        public boolean runWhilePaused(){return true;}
        public void advance(float amount){
            if(!pending()||showing){done=true;return;}
            CampaignUIAPI ui=sector().getCampaignUI();
            if(ui==null||ui.isShowingDialog()||ui.isShowingMenu()||sector().isPaused()){
                ready=0;return;
            }
            // Let the campaign UI finish its load or core-tab close before opening another dialog.
            if(++ready<30)return;
            ready=0;
            Window window=new Window();showing=true;attempts++;
            try {
                if(ui.showInteractionDialog(window,sector().getPlayerFleet())&&!window.failed){
                    done=true;return;
                }
            }catch(RuntimeException ex){
                Global.getLogger(Founding.class).warn("Could not open movement setup",ex);
            }
            window.finish();
            if(attempts>=3)done=true; // Intel remains available for a manual retry.
        }
    }
    private static class Window implements InteractionDialogPlugin,CustomDialogDelegate,CustomUIPanelPlugin {
        boolean failed;
        InteractionDialogAPI dialog;
        TextFieldAPI name;
        String crestId=pending()&&data().foundingCrest!=null?data().foundingCrest:"independent";
        int colourIndex=colourIndex(data().foundingColour);
        String aim=data().objective==null?"Reform":data().objective;
        final Map<String,ButtonAPI> buttons=new HashMap<>();
        public void init(InteractionDialogAPI d){
            dialog=d;d.hideTextPanel();d.hideVisualPanel();
            d.showCustomDialog(496,390,this);
        }
        public void createCustomDialog(CustomPanelAPI panel,CustomDialogCallback callback){
            try{build(panel);}
            catch(RuntimeException ex){
                failed=true;
                Global.getLogger(Founding.class).warn("Could not render movement setup",ex);
                finish();
            }
        }
        void build(CustomPanelAPI panel){
            TooltipMakerAPI t=panel.createUIElement(476,370,false);
            t.addSectionHeading("Found a movement",Alignment.MID,4);
            t.addPara("Movement name",8);
            name=t.addTextField(460,6);
            name.setText(data().name==null?"":data().name);
            name.setMaxChars(36);
            t.addPara("Flag",8);
            for(int rowIndex=0;rowIndex<2;rowIndex++){
                CustomPanelAPI row=panel.createCustomPanel(460,40,this);
                for(int j=0;j<3;j++){
                    String id=CRESTS[rowIndex*3+j],sprite=crestFor(id);
                    if(sprite==null)continue;
                    CustomPanelAPI cell=row.createCustomPanel(150,38,this);
                    TooltipMakerAPI img=cell.createUIElement(32,36,false);
                    img.addImage(flagFor(id,sprite),30,30,0);cell.addUIElement(img).inTL(0,2);
                    TooltipMakerAPI label=cell.createUIElement(114,34,false);
                    ButtonAPI button=label.addButton(sector().getFaction(id).getDisplayName(),"crest:"+id,114,25,0);
                    buttons.put("crest:"+id,button);
                    label.setActionListenerDelegate((key,source)->select(String.valueOf(key)));
                    cell.addUIElement(label).inTL(34,4);
                    row.addComponent(cell).inTL(j*154,0);
                }
                t.addCustom(row,2);
            }
            t.addPara("Colour",8);
            CustomPanelAPI palette=panel.createCustomPanel(460,28,this);
            for(int i=0;i<COLOURS.length;i++){
                String key="colour:"+i;
                TooltipMakerAPI item=palette.createUIElement(70,26,false);
                buttons.put(key,item.addButton(COLOUR_NAMES[i],key,Color.WHITE,COLOURS[i].darker(),70,24,0));
                item.setActionListenerDelegate((id,source)->select(String.valueOf(id)));
                palette.addUIElement(item).inTL(i*76,0);
            }
            t.addCustom(palette,2);
            t.addPara("Aim",8);
            for(String a:new String[]{"Reform","Independence"}){
                buttons.put(a,t.addButton(a,a,180,22,2));
            }
            t.setActionListenerDelegate((id,source)->select(String.valueOf(id)));
            panel.addUIElement(t).inTL(0,0);
            highlight();
        }
        void select(String id){
            if(id.startsWith("crest:"))crestId=id.substring(6);
            else if(id.startsWith("colour:"))colourIndex=Integer.parseInt(id.substring(7));
            else if(id.equals("Reform")||id.equals("Independence"))aim=id;
            highlight();
        }
        void highlight(){
            for(var e:buttons.entrySet()){
                String id=e.getKey();
                boolean selected=id.equals("crest:"+crestId)||id.equals("colour:"+colourIndex)||id.equals(aim);
                if(selected)e.getValue().highlight();else e.getValue().unhighlight();
            }
        }
        public boolean hasCancelButton(){return true;}
        public String getConfirmText(){return "Found";}
        public String getCancelText(){return "Cancel";}
        public CustomUIPanelPlugin getCustomPanelPlugin(){return this;}
        public void buttonPressed(Object id){select(String.valueOf(id));}
        public void positionChanged(PositionAPI position){}
        public void renderBelow(float alpha){}
        public void render(float alpha){}
        public void advance(float amount){}
        public void processInput(java.util.List<com.fs.starfarer.api.input.InputEventAPI> events){}
        public void customDialogConfirm(){
            String value=name==null?null:name.getText();
            if(pending()&&validName(value)){
                State s=data();
                String previous=s.name;
                s.name=value.trim();s.objective=aim;s.foundingCrest=crestId;
                if(!s.name.equals(previous))for(Politics v:s.worlds.values())
                    if(v!=null&&previous.equals(v.cause))v.cause=s.name;
                s.foundingColour=COLOURS[colourIndex].getRGB();s.foundingPending=false;
                s.note(s.name+" established its movement.");
                for(var market:markets())Chair.sync(market);
            }else if(pending()){
                say("Movement name must be 3 to 36 characters without percent signs. Reopen setup from Intel.");
            }
            finish();
        }
        public void customDialogCancel(){finish();}
        void finish(){
            showing=false;
            InteractionDialogAPI current=dialog;dialog=null;
            if(current!=null)try{current.dismiss();}
            catch(RuntimeException ex){Global.getLogger(Founding.class).warn("Could not dismiss movement setup",ex);}
        }
        public void optionSelected(String text,Object id){finish();}
        public void optionMousedOver(String text,Object id){}
        public void backFromEngagement(EngagementResultAPI result){}
        public Object getContext(){return null;}
        public Map<String,MemoryAPI> getMemoryMap(){return Collections.emptyMap();}
    }
}
